package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore
import net.wti.ui.demo.wtilang.live.model.WtiSaveTarget
import spock.lang.Isolated
import spock.lang.Specification

import static net.wti.ui.demo.wtilang.editor.ui.ScopedWtiEditorUiSpec.headlessTheme

@Isolated
class WtiStructuredDocumentViewSaveIntentSpec extends Specification {
    private final oldApp = Gdx.app
    private final oldGraphics = Gdx.graphics
    private final WtiDocumentStore store = Mock()
    private WtiStructuredDocumentView view

    void setup() {
        Gdx.app = Stub(Application) { getType() >> Application.ApplicationType.HeadlessDesktop }
        Gdx.graphics = Stub(Graphics)
        view = new WtiStructuredDocumentView(null, store, headlessTheme(), null)
        view.loadHostDocument('binding', 'doc', 'Draft', 'Draft'.getBytes('UTF-8'), 'rev-1')
        view.session.setCaret(5, false)
        view.session.typeChar('!' as char)
    }

    void cleanup() {
        Gdx.graphics = oldGraphics
        Gdx.app = oldApp
    }

    def 'each save goes only to the current listener until clearing restores async submission'() {
        given:
        def requests = []
        def submissions = []
        view.setSaveTarget({ submissions << it } as WtiSaveTarget.Async)
        view.workspaceHost.setActiveView(view)

        when:
        view.setSaveIntentListener { requests << ['first', it] }
        view.saveDocument()
        view.setSaveIntentListener { requests << ['second', it] }
        view.workspaceHost.saveActive()

        then:
        requests == [['first', view], ['second', view]]
        submissions.empty
        view.session.dirty
        !view.session.hasPendingSave()
        0 * store.save(*_)

        when:
        view.setSaveIntentListener(null)
        view.saveDocument()

        then:
        requests.size() == 2
        submissions.size() == 1
        submissions.first().source == 'Draft!'
        submissions.first().expectedRevision == 'rev-1'
        view.session.hasPendingSave()
        0 * store.save(*_)
    }

    private Stage mount() {
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(800, 600)
                setScreenBounds(0, 0, 800, 600)
            }
        }
        def stage = new Stage(viewport, Stub(Batch))
        view.setSize(640, 480)
        stage.addActor(view)
        view.validate()
        view.focusCaretBlock()
        stage
    }

    private static void click(Actor actor) {
        def listener = actor.listeners.findAll { it instanceof ClickListener }.last()
        listener.clicked(new InputEvent(target: actor, listenerActor: actor), 0f, 0f)
    }

    private void choose(String label, boolean keyboard = false) {
        def menu = view.contextMenu
        menu.showAtStage(100f, 100f)
        def items = menu.@items
        int target = items.findIndexOf { it.enabled && it.label == label }
        assert target >= 0
        if (keyboard) {
            int remaining = items.size()
            while (menu.@selectedIndex != target && remaining-- > 0) menu.stage.keyDown(Input.Keys.DOWN)
            assert menu.@selectedIndex == target
            assert menu.stage.keyDown(Input.Keys.ENTER)
        } else {
            click(menu.@rowActors[target])
        }
    }

    def 'hosted #route save respects host focus and other menu actions still focus the editor'() {
        given:
        def stage = mount()
        def field = new Actor()
        stage.addActor(field)
        def requests = []
        view.setSaveIntentListener {
            requests << it
            stage.keyboardFocus = field
            view.setSaveIntentListener(null)
        }

        when:
        if (route == 'toolbar') click(view.@toolbarContent.@saveButton)
        else choose('Save', route == 'keyboard')

        then:
        requests == [view]
        stage.keyboardFocus.is(field)
        !view.contextMenu.visible
        0 * store.save(*_)

        when:
        view.setSaveIntentListener { requests << it }
        choose('Select All')

        then:
        stage.keyboardFocus instanceof WtiFlowTextBlock
        requests == [view]

        cleanup:
        stage?.dispose()

        where:
        route << ['menu', 'keyboard', 'toolbar']
    }

    def 'a hosted save that leaves focus untouched releases the hidden menu'() {
        given:
        def stage = mount()
        view.setSaveIntentListener { }

        when:
        choose('Save')

        then:
        !view.contextMenu.visible
        stage.keyboardFocus == null
        0 * store.save(*_)

        cleanup:
        stage?.dispose()
    }

    def 'hosted menu save can clear focus and standalone menu save restores editor focus'() {
        given:
        def stage = mount()
        view.setSaveIntentListener { stage.keyboardFocus = null }

        when:
        choose('Save')

        then:
        stage.keyboardFocus == null
        0 * store.save(*_)

        when:
        view.setSaveIntentListener(null)
        view.setSaveTarget({ } as WtiSaveTarget.Async)
        choose('Save')

        then:
        view.session.hasPendingSave()
        stage.keyboardFocus instanceof WtiFlowTextBlock

        cleanup:
        stage?.dispose()
    }

    def 'a blocked hosted save explains why without submitting while #guard'() {
        given:
        def requests = []
        view.setSaveIntentListener { requests << it }
        block(view)

        when:
        view.saveDocument()

        then:
        requests.empty
        def status = view.@toolbarContent.@statusLabel
        status.text.toString() == notice
        !view.session.hasPendingSave()
        view.session.lastSaveReceipt == null
        0 * store.save(*_)

        where:
        guard                         | block                              | notice
        'the host is read-only'       | { it.setHostReadOnly(true) }       | 'Read-only document'
        'the session is read-only'    | { it.session.setReadOnly(true) }   | 'Read-only document'
        'a new binding awaits a load' | { it.setHostBinding('next') }      | 'Load the document before saving'
    }

    def 'a listener failure never falls through to the document store'() {
        given:
        view.setSaveIntentListener { throw new IllegalStateException('Save declined') }

        when:
        view.saveDocument()

        then:
        thrown(IllegalStateException)
        view.session.dirty
        0 * store.save(*_)
    }
}
