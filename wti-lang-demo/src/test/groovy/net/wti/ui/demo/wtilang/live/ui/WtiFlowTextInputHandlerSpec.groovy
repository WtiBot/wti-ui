package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.InputEvent
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree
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

    def "plain Escape immediately after opening the R2 note collapses it at the visible comma (readOnly=#locked)"() {
        given:
        def previousInput = Gdx.input
        Gdx.input = Stub(Input)
        def session = new WtiLiveEditorSession(null)
        String source = getClass().getResource('/wti-lang-demo/examples/14-r2-fenced-code-blocks.wti').getText('UTF-8')
        session.loadDocument('14-r2-fenced-code-blocks', source, null)
        session.readOnly = locked
        def note = { session.snapshot.rootBlock.slices*.embed.find { it?.rawLabel == 'before comma' } }
        int commaOffset = source.indexOf(', trailing text')
        session.openAndEnterEmbed(note().embedId)
        assert note().expanded
        assert session.snapshot.activeEmbedId == note().embedId
        assert !session.snapshot.linkIntent && !session.snapshot.citationIntent
        assert !session.snapshot.canUndo()
        def handler = new WtiFlowTextInputHandler(null, session, null)

        when:
        def handled = handler.keyDown(new InputEvent(), ESCAPE)

        then:
        handled
        !note().expanded
        note().bodyBlock == null
        session.snapshot.activeEmbedId == 0L
        session.snapshot.focusTrail.empty
        session.snapshot.justExitedEmbedId < 0
        session.snapshot.justExitedSide == null
        session.snapshot.caretOffset == commaOffset
        session.snapshot.selectionAnchor == commaOffset
        session.snapshot.rootBlock.slices.any {
            it.kind == WtiEditorBlockTree.SliceItem.Kind.EDITABLE_TEXT &&
                    it.startOffset == commaOffset &&
                    commaOffset <= it.endOffset &&
                    source.substring(it.startOffset, it.endOffset).startsWith(', trailing text')
        }
        session.source == source
        session.snapshot.source == source
        !session.snapshot.dirty
        !session.snapshot.canUndo()
        !session.snapshot.canRedo()
        session.readOnly == locked
        session.snapshot.readOnly == locked

        cleanup:
        Gdx.input = previousInput

        where:
        locked << [false, true]
    }

    def "modified Escape and explicit exit-bottom leave the R2 note expanded with lingering exit state (#modifiers, readOnly=#locked)"() {
        given:
        def previousInput = Gdx.input
        Gdx.input = Stub(Input) {
            isKeyPressed(_) >> { int code -> modifiers != null && modifiers.contains(code) }
        }
        def session = new WtiLiveEditorSession(null)
        String source = getClass().getResource('/wti-lang-demo/examples/14-r2-fenced-code-blocks.wti').getText('UTF-8')
        session.loadDocument('14-r2-fenced-code-blocks', source, null)
        session.readOnly = locked
        def note = { session.snapshot.rootBlock.slices*.embed.find { it?.rawLabel == 'before comma' } }
        int commaOffset = source.indexOf(', trailing text')
        long embedId = note().embedId
        session.openAndEnterEmbed(embedId)
        assert note().expanded
        assert !session.snapshot.canUndo()
        def handler = new WtiFlowTextInputHandler(null, session, null)

        when:
        def handled = modifiers == null ? session.escape() : handler.keyDown(new InputEvent(), ESCAPE)

        then:
        handled
        note().expanded
        note().justExited
        session.snapshot.activeEmbedId == 0L
        session.snapshot.focusTrail.empty
        session.snapshot.justExitedEmbedId == embedId
        session.snapshot.justExitedSide == WtiEditorBlockTree.JustExitedSide.AFTER_BOTTOM
        session.snapshot.caretOffset == commaOffset
        session.snapshot.selectionAnchor == commaOffset
        session.source == source
        !session.snapshot.dirty
        session.snapshot.canUndo() == !locked
        session.readOnly == locked
        session.snapshot.readOnly == locked

        cleanup:
        Gdx.input = previousInput

        where:
        modifiers      | locked
        [SHIFT_LEFT]   | false
        [SHIFT_LEFT]   | true
        [ALT_LEFT]     | false
        [CONTROL_LEFT] | false
        null           | false
        null           | true
    }

    def "plain Escape dismisses an active link popover before collapsing the enclosing section (readOnly=#locked)"() {
        given:
        def previousInput = Gdx.input
        Gdx.input = Stub(Input)
        def session = new WtiLiveEditorSession(null)
        String source = 'Intro [section]->{See [target] here} Tail'
        session.loadDocument('modal-precedence', source, null)
        session.readOnly = locked
        def section = { session.snapshot.rootBlock.slices*.embed.find { it?.rawLabel == 'section' } }
        session.openAndEnterEmbed(section().embedId)
        int linkCaret = source.indexOf('target') + 1
        session.setCaret(linkCaret, false)
        assert session.engageLinkPopover(false)
        assert section().expanded
        assert session.snapshot.activeEmbedId == section().embedId
        assert session.snapshot.linkIntent != null
        assert !session.snapshot.canUndo()
        def handler = new WtiFlowTextInputHandler(null, session, null)

        when:
        def firstHandled = handler.keyDown(new InputEvent(), ESCAPE)

        then:
        firstHandled
        session.snapshot.linkIntent == null
        !session.popoverEngaged
        section().expanded
        session.snapshot.activeEmbedId == section().embedId
        session.snapshot.justExitedEmbedId < 0
        session.snapshot.caretOffset == linkCaret
        session.source == source
        !session.snapshot.dirty
        !session.snapshot.canUndo()
        session.readOnly == locked

        when:
        def secondHandled = handler.keyDown(new InputEvent(), ESCAPE)

        then:
        secondHandled
        !section().expanded
        session.snapshot.activeEmbedId == 0L
        session.snapshot.focusTrail.empty
        session.snapshot.justExitedEmbedId < 0
        session.snapshot.caretOffset == source.indexOf(' Tail')
        session.snapshot.selectionAnchor == session.snapshot.caretOffset
        session.source == source
        !session.snapshot.dirty
        !session.snapshot.canUndo()
        session.readOnly == locked

        cleanup:
        Gdx.input = previousInput

        where:
        locked << [false, true]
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
