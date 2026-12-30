package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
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

    def 'a hosted save does nothing while #guard'() {
        given:
        def requests = []
        view.setSaveIntentListener { requests << it }
        block(view)

        when:
        view.saveDocument()

        then:
        requests.empty
        !view.session.hasPendingSave()
        view.session.lastSaveReceipt == null
        0 * store.save(*_)

        where:
        guard                         | block
        'the host is read-only'       | { it.setHostReadOnly(true) }
        'the session is read-only'    | { it.session.setReadOnly(true) }
        'a new binding awaits a load' | { it.setHostBinding('next') }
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
