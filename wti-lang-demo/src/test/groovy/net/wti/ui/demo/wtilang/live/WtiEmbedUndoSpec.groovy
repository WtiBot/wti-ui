package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

class WtiEmbedUndoSpec extends Specification {
    private final session = new WtiLiveEditorSession(null)

    private List sections() {
        session.snapshot.rootBlock.slices*.embed.findAll()
    }

    def "undo and redo keep nested focus after deleting an earlier sibling with the same label"() {
        given:
        String first = "[Note]->{first}\n"
        String survivor = "[Note]->{outer [Note]->{keep}}"
        session.loadDocument('notes', first + survivor, null)
        long outer = sections().last().embedId
        session.selectRange(0, first.length())
        session.deleteForward()
        assert session.source == survivor
        assert sections().first().embedId == outer
        session.openAndEnterEmbed(outer)
        long inner = sections().first().bodyBlock.slices.find { it.embed }.embed.embedId
        session.openAndEnterEmbed(inner)
        int caret = session.snapshot.caretOffset
        session.typeChar('!' as char)

        when:
        assert session.undo()

        then:
        session.source == survivor
        session.snapshot.caretOffset == caret
        session.snapshot.focusTrail*.embedId == [outer, inner]
        session.snapshot.activeEmbedId == inner
        sections().first().expanded
        sections().first().bodyBlock.slices.find { it.embed }.embed.focused

        when: 'cross the deletion itself and return to the nested editor'
        assert session.undo()
        assert session.source == first + survivor
        assert session.redo()

        then:
        session.source == survivor
        session.snapshot.focusTrail*.embedId == [outer, inner]
        session.snapshot.activeEmbedId == inner
        session.redo()
        session.source == survivor.replace('keep', 'keep!')
        session.snapshot.focusTrail*.embedId == [outer, inner]
    }

    def "reverting a draft and undoing the revert never recycles IDs from the draft"() {
        given:
        session.loadDocument('notes', '[Note]->{keep}', null)
        session.pasteRaw("[Note]->{new}\n")
        def draftIds = sections()*.embedId
        session.openAndEnterEmbed(draftIds.first())

        when:
        assert session.revertToSaved()
        assert session.undo()

        then:
        sections()*.embedId == draftIds
        session.snapshot.activeEmbedId == draftIds.first()

        when:
        session.setCaret(0, false)
        session.pasteRaw("[Note]->{other}\n")

        then:
        sections()*.embedId.toSet().size() == 3
        sections()*.embedId.drop(1) == draftIds
    }

    def "a new first sibling cannot steal the surviving section's open or just-exited state"() {
        given:
        session.loadDocument('notes', '[Note]->{keep}', null)
        long original = sections().first().embedId
        session.pasteRaw("[Note]->{new}\n")
        long inserted = sections().first().embedId
        assert sections()*.embedId == [inserted, original]
        session.openAndEnterEmbed(original)
        session.typeChar('}' as char)
        assert session.snapshot.justExitedEmbedId == original

        when:
        assert session.undo()
        assert session.redo()

        then:
        sections()*.embedId == [inserted, original]
        sections()*.expanded == [false, true]
        sections()*.justExited == [false, true]
        session.snapshot.justExitedEmbedId == original

        when:
        session.moveCaret(WtiLiveEditorSession.Direction.LEFT, false)

        then:
        session.snapshot.activeEmbedId == original
        session.snapshot.caretOffset == sections().last().bodyEnd

        when: 'fork history after undoing the insertion'
        assert session.undo() // Leave the just-exited state.
        assert session.undo() // Remove the inserted sibling.
        assert session.source == '[Note]->{keep}'
        session.pasteRaw("[Note]->{other}\n")

        then:
        sections().first().embedId > inserted
        sections().last().embedId == original
        !session.snapshot.canRedo()
    }
}
