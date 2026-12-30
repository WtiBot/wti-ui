package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.InputEvent
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

import static com.badlogic.gdx.Input.Keys.*

class WtiFlowTextInputHandlerSpec extends Specification {
    def "only Ctrl plus a mode digit changes an active editable section (#key, #modifiers, #active, #locked)"() {
        given:
        def previousInput = Gdx.input
        Gdx.input = Stub(Input) {
            isKeyPressed(_) >> { int code -> modifiers.contains(code) }
        }
        def session = new WtiLiveEditorSession(null)
        String original = 'intro ' + initial + '{body}'
        session.loadDocument('card', original, null)
        if (active) {
            def section = session.snapshot.rootBlock.slices.find { it.embed != null }.embed
            session.openAndEnterEmbed(section.embedId)
        }
        session.readOnly = locked
        assert (session.snapshot.activeEmbedId > 0) == active
        def handler = new WtiFlowTextInputHandler(null, session, null)

        when:
        def handled = handler.keyDown(new InputEvent(), key)

        then:
        handled == (expected != null)
        session.source == (expected == null ? original : 'intro ' + expected + '{body}')

        cleanup:
        Gdx.input = previousInput

        where:
        key   | modifiers                   | active | locked | initial | expected
        NUM_1 | [CONTROL_LEFT]              | true   | false  | '(x)<-' | '[x]->'
        NUM_2 | [CONTROL_RIGHT]             | true   | false  | '[x]->' | '[x]<-'
        NUM_3 | [CONTROL_LEFT]              | true   | false  | '[x]->' | '(x)->'
        NUM_4 | [CONTROL_RIGHT]             | true   | false  | '[x]->' | '(x)<-'
        NUM_1 | [ALT_LEFT]                  | true   | false  | '(x)<-' | null
        NUM_2 | [ALT_RIGHT]                 | true   | false  | '[x]->' | null
        NUM_3 | [ALT_LEFT]                  | true   | false  | '[x]->' | null
        NUM_4 | [ALT_RIGHT]                 | true   | false  | '[x]->' | null
        NUM_2 | []                          | true   | false  | '[x]->' | null
        NUM_2 | [SHIFT_LEFT]                | true   | false  | '[x]->' | null
        NUM_2 | [CONTROL_LEFT, SHIFT_RIGHT] | true   | false  | '[x]->' | null
        NUM_2 | [CONTROL_RIGHT, ALT_LEFT]   | true   | false  | '[x]->' | null
        NUM_2 | [SYM]                       | true   | false  | '[x]->' | null
        NUM_2 | [CONTROL_LEFT, SYM]         | true   | false  | '[x]->' | null
        NUM_5 | [CONTROL_LEFT]              | true   | false  | '[x]->' | null
        NUM_2 | [CONTROL_LEFT]              | false  | false  | '[x]->' | null
        NUM_2 | [CONTROL_LEFT]              | true   | true   | '[x]->' | null
    }
    def "Enter inside the section label still opens that section without editing the source"() {
        given:
        def previousInput = Gdx.input
        Gdx.input = Stub(Input)
        def session = new WtiLiveEditorSession(null)
        String source = "Start [topic]->{private words} Tail"
        session.loadDocument("keyboard", source, null)
        def embed = session.snapshot.rootBlock.slices.find { it.embed != null }.embed
        session.setCaret(source.indexOf("topic") + 2, false)
        def handler = new WtiFlowTextInputHandler(null, session, null)

        when:
        def handled = handler.keyDown(new InputEvent(), ENTER)

        then:
        handled
        session.snapshot.activeEmbedId == embed.embedId
        session.source == source
        session.snapshot.caretOffset == source.indexOf("}")

        cleanup:
        Gdx.input = previousInput
    }
}
