package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.scenes.scene2d.InputEvent
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

class WtiClosedParentFocusSpec extends Specification {
    private final session = new WtiLiveEditorSession(null)

    private List sections() {
        session.snapshot.rootBlock.slices*.embed.findAll()
    }

    private static long childOf(entry) {
        entry.bodyBlock.slices.find { it.embed }.embed.embedId
    }

    def 'Ctrl+4 after closing a parent cannot change a hidden child or an unrelated open sibling'() {
        given:
        def previousInput = Gdx.input
        Gdx.input = Stub(Input) {
            isKeyPressed(_) >> { int key -> key == Input.Keys.CONTROL_LEFT }
        }
        String original = '[Note]->{keep}\n[Note]->{outer [Note]->{secret}} tail'
        session.loadDocument('notes', original, null)
        long parent = sections().last().embedId
        session.openAndEnterEmbed(sections().first().embedId)
        session.openAndEnterEmbed(parent)
        long child = childOf(sections().last())
        session.openAndEnterEmbed(child)
        assert session.snapshot.activeEmbedId == child
        def handler = new WtiFlowTextInputHandler(null, session, null)

        when:
        session.collapseEmbed(parent)
        boolean handled = handler.keyDown(new InputEvent(), Input.Keys.NUM_4)

        then:
        !handled
        session.source == original
        !session.snapshot.canUndo()
        !session.snapshot.dirty
        sections()*.expanded == [true, false]
        session.snapshot.focusTrail.empty
        session.snapshot.activeEmbedId == 0
        session.snapshot.caretOffset == original.indexOf(' tail')

        when: 'queued section actions still refer to the old child ID'
        session.openAndEnterEmbed(child)
        session.changeEmbedVariant(child, WtiEmbedVariant.INLINE_SMALL)

        then:
        !session.renameEmbedLabel(child, 'changed')
        session.source == original
        session.snapshot.activeEmbedId == 0
        !session.snapshot.canUndo()

        when: 'a deliberate search jump makes the child editable again'
        int start = original.indexOf('secret')
        session.jumpToMatch(start, start + 6)

        then:
        session.snapshot.focusTrail*.embedId == [parent, child]
        handler.keyDown(new InputEvent(), Input.Keys.NUM_4)
        session.source == original.replace('[Note]->{secret}', '(Note)<-{secret}')

        cleanup:
        Gdx.input = previousInput
    }

    def 'Replace All before a closed parent cannot make its hidden text the keyboard target (#replacement)'() {
        given:
        String original = '[S]->{open} [P]->{[C]->{secret}} tail'
        session.loadDocument('notes', original, null)
        long parent = sections().last().embedId
        session.openAndEnterEmbed(sections().first().embedId)
        session.openAndEnterEmbed(parent)
        session.openAndEnterEmbed(childOf(sections().last()))
        session.collapseEmbed(parent)
        String updated = original.replace('open', replacement)

        when:
        assert session.replaceAllMatches('open', replacement, true) == 1

        then:
        session.snapshot.caretOffset == updated.indexOf(' tail')
        !sections().last().expanded
        session.snapshot.focusTrail.empty
        !session.changeActiveEmbedVariant(WtiEmbedVariant.INLINE_SMALL)
        session.source == updated
        session.undo()
        session.source == original
        session.snapshot.caretOffset == original.indexOf(' tail')
        !sections().last().expanded
        session.redo()
        session.snapshot.caretOffset == updated.indexOf(' tail')
        !sections().last().expanded

        where:
        replacement << ['open!', 'open!!!', 'x']
    }

    def 'closing a middle section retires child re-entry and keeps only its visible ancestor focused'() {
        given:
        String original = '[A]->{left [B]->{middle [C]->{bottom}} right}'
        session.loadDocument('nested', original, null)
        long outer = sections().first().embedId
        session.openAndEnterEmbed(outer)
        long middle = childOf(sections().first())
        session.openAndEnterEmbed(middle)
        long inner = childOf(sections().first().bodyBlock.slices.find { it.embed }.embed)
        session.openAndEnterEmbed(inner)
        assert session.escape()
        assert session.snapshot.justExitedEmbedId == inner

        when:
        session.collapseEmbed(middle)

        then:
        session.snapshot.justExitedEmbedId < 0
        session.snapshot.justExitedSide == null
        session.snapshot.focusTrail*.embedId == [outer]
        session.snapshot.activeEmbedId == outer
        session.snapshot.caretOffset == original.indexOf(' right')
        session.source == original
    }
}
