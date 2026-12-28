package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

import static java.nio.charset.StandardCharsets.UTF_8

class WtiLiveReadOnlyCardSpec extends Specification {
    private final session = new WtiLiveEditorSession(null)
    private final String original = "one 😀 [notes](old-target)\r\none\r\n"

    def setup() {
        session.loadDocument('card', original, original.getBytes(UTF_8))
    }

    def "locked #action preserves the draft and both sides of its history"() {
        given:
        session.pasteRaw('a ')
        session.pasteRaw('b ')
        session.pasteRaw('c ')
        assert session.undo()
        assert session.source == 'a b ' + original
        session.readOnly = true
        def before = session.snapshot

        when:
        def changed = edit(session)

        then:
        !changed
        session.source.getBytes(UTF_8) == before.source.getBytes(UTF_8)
        session.snapshot.caretOffset == before.caretOffset
        session.snapshot.dirty
        session.snapshot.canUndo()
        session.snapshot.canRedo()
        session.snapshot.statusMessage.startsWith('Read-only card')

        when:
        session.readOnly = false

        then:
        edit(session)
        session.source == prefix + original
        reverse(session)
        session.source == before.source

        where:
        action   | edit                   | prefix   | reverse
        'Undo'   | { it.undo() }          | 'a '     | { it.redo() }
        'Redo'   | { it.redo() }          | 'a b c ' | { it.undo() }
        'Revert' | { it.revertToSaved() } | ''       | { it.undo() }
    }

    def "locked #action leaves the selected occurrence and clean history intact"() {
        given:
        session.readOnly = true
        int start = original.lastIndexOf('one')
        session.jumpToMatch(start, start + 3)

        when:
        def result = replace(session)

        then:
        result == refused
        session.source.getBytes(UTF_8) == original.getBytes(UTF_8)
        [session.snapshot.selectionStart, session.snapshot.selectionEnd] == [start, start + 3]
        !session.snapshot.dirty
        !session.snapshot.canUndo()
        !session.snapshot.canRedo()
        session.snapshot.statusMessage.startsWith('Read-only card')

        when:
        session.readOnly = false

        then:
        replace(session) == applied
        session.source == expected
        session.undo()
        session.source == original
        !session.snapshot.canUndo()

        where:
        action        | replace                                             | refused | applied | expected
        'Replace'     | { it.replaceSelectionIfMatches('one', 'two', true) } | false   | true    | "one 😀 [notes](old-target)\r\ntwo\r\n"
        'Replace All' | { it.replaceAllMatches('one', 'two', true) }         | 0       | 2       | "two 😀 [notes](old-target)\r\ntwo\r\n"
    }

    def "a locked card can inspect a link without committing or consuming a suggestion"() {
        given:
        def suggestion = WtiLinkSuggestion.forDocument('new', 'New notes', 'new-target', null)
        session.readOnly = true
        session.setCaret(original.indexOf('notes') + 1, false)
        assert session.engageLinkPopover(false)

        when:
        session.applyLinkSuggestion(suggestion)

        then:
        session.source.getBytes(UTF_8) == original.getBytes(UTF_8)
        session.snapshot.linkIntent.queryText == 'old-target'
        !session.snapshot.dirty
        !session.snapshot.canUndo()
        !session.snapshot.canRedo()
        session.snapshot.statusMessage.startsWith('Read-only card')

        when:
        session.readOnly = false
        session.applyLinkSuggestion(suggestion)

        then:
        session.source == original.replace('old-target', 'new-target')
        session.undo()
        session.source == original
        !session.snapshot.canUndo()
    }
}
