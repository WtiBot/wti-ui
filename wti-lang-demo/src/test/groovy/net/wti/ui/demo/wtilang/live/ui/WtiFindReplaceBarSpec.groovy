package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.Clipboard
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

import static java.nio.charset.StandardCharsets.UTF_8
import static net.wti.ui.demo.wtilang.editor.ui.ScopedWtiEditorUiSpec.headlessTheme

/// Exercise the actual Replace listeners with a headless Scene2D theme.
class WtiFindReplaceBarSpec extends Specification {
    private final Application oldApp = Gdx.app
    private final Graphics oldGraphics = Gdx.graphics
    private final Input oldInput = Gdx.input
    private final session = new WtiLiveEditorSession(null)
    private WtiFindReplaceBar bar

    void setup() {
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
            getClipboard() >> Stub(Clipboard)
        }
        Gdx.graphics = Stub(Graphics) {
            getWidth() >> 800
            getHeight() >> 600
        }
        Gdx.input = Stub(Input)
        bar = new WtiFindReplaceBar(session, new WtiLiveEditorTheme(headlessTheme()), null)
    }

    void cleanup() {
        Gdx.input = oldInput
        Gdx.graphics = oldGraphics
        Gdx.app = oldApp
    }

    def "refused Replace via #via leaves the hidden match closed on retry"() {
        given:
        String text = 'x[n]->{x text}'
        session.loadDocument('refusal', text, text.getBytes(UTF_8))
        session.selectRange(0, 1)
        bar.open(true)
        bar.@replaceField.setText('\\')
        assert bar.@replaceField.text == '\\'
        def original = session.snapshot

        when:
        activate(via)
        def first = session.snapshot
        activate(via)
        def second = session.snapshot

        then:
        [first, second].each { snapshot ->
            assert snapshot.statusMessage.contains('nearby edit')
            assert snapshot.source == text
            assert snapshot.selectionStart == 0
            assert snapshot.selectionEnd == 1
            assert snapshot.activeEmbedId == original.activeEmbedId
            assert snapshot.rootBlock.slices*.embed.findAll()*.expanded == [false]
            assert !snapshot.canUndo()
        }

        where:
        via << ['button', 'Enter']
    }

    def "Replace advances from an unmatched selection and again after a successful edit"() {
        given:
        String text = 'z x x'
        session.loadDocument('allowed', text, text.getBytes(UTF_8))
        session.selectRange(0, 1)
        bar.open(true)
        bar.@findField.setText('x')
        bar.@replaceField.setText('y')

        when:
        activate('button')

        then:
        session.snapshot.selectionStart == 2
        session.source == text

        when:
        activate('button')

        then:
        session.source == 'z y x'
        session.snapshot.selectionStart == 4
        session.undo()
        session.source == text
    }

    private void activate(String via) {
        if (via == 'Enter') {
            assert bar.@replaceField.listeners.toArray().findAll { it instanceof InputListener }.any {
                it.keyDown(new InputEvent(), Input.Keys.ENTER)
            }
        } else {
            def button = bar.@replaceRow.children.find { it instanceof TextButton && it.text.toString() == 'Replace' }
            assert button != null
            def click = button.listeners.findAll { it instanceof ClickListener }.last()
            click.clicked(new InputEvent(target: button, listenerActor: button), 0f, 0f)
        }
    }
}
