package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.editor.InMemoryWtiDocumentStore
import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt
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

    def "store save reports the same read-only status as the snapshot and keeps the draft for later"() {
        given:
        def store = new InMemoryWtiDocumentStore()
        store.save('card', 'initial', original.getBytes(UTF_8))
        session.pasteRaw('draft ')
        session.readOnly = true
        def before = session.snapshot

        when:
        def result = session.save(store)

        then:
        result.readOnly
        result.status == WtiSaveReceipt.Status.READ_ONLY
        result.status == session.snapshot.lastSaveReceipt.status
        result.message == session.snapshot.statusMessage
        !result.saved && !result.conflict && !result.invalidSyntax
        store.getRevision('card') == 'initial'
        session.source == before.source
        session.snapshot.caretOffset == before.caretOffset
        session.snapshot.dirty && session.snapshot.canUndo()

        when:
        session.readOnly = false
        def saved = session.save(store)

        then:
        saved.saved && !saved.readOnly
        store.load('card') == before.source.getBytes(UTF_8)
        !session.snapshot.dirty
    }

    def "a dirty locked card cannot save through its target or the legacy store"() {
        given:
        def writes = []
        def target = { id, rev, bytes, expected ->
            writes << bytes
            net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt.saved(rev, bytes.length)
        } as net.wti.ui.demo.wtilang.live.model.WtiSaveTarget
        def store = [
            save: { id, rev, bytes -> writes << bytes },
            load: { id -> original.getBytes(UTF_8) },
            exists: { id -> true }
        ] as net.wti.ui.demo.wtilang.editor.WtiDocumentStore
        session.pasteRaw('draft ')
        session.readOnly = true
        def before = session.snapshot

        expect:
        !session.save(target).success
        !session.save(store).saved
        !session.materializeCleanSeed(target).success
        session.snapshot.statusMessage.startsWith('Read-only card')
        writes.empty
        session.snapshot.source == before.source
        session.snapshot.dirty
        session.snapshot.canUndo()
        !session.snapshot.canRedo()

        when:
        session.readOnly = false

        then:
        session.save(target).success
        writes.size() == 1
        Arrays.equals(writes[0], before.source.getBytes(UTF_8))
        !session.snapshot.dirty
    }

    def "Escape can leave an open section without consuming locked history"() {
        given:
        String section = '[note]->{Café 😀 text}\r\n'
        session.loadDocument('section', section, section.getBytes(UTF_8))
        session.pasteRaw('first ')
        session.pasteRaw('second ')
        assert session.undo()
        session.readOnly = true
        session.setCaret(session.source.indexOf('note') + 1, false)
        session.insertNewline() // Enter on the link label is still navigation.
        def before = session.snapshot

        expect:
        before.canUndo()
        before.canRedo()
        session.escape()
        session.snapshot.source == before.source
        session.snapshot.canUndo()
        session.snapshot.canRedo()
        !session.escape()

        when:
        session.readOnly = false

        then:
        session.redo()
        session.source == 'first second ' + section
    }

    def "locked insert and escaped paste leave the selected bytes and refusal intact"() {
        given:
        session.readOnly = true
        session.selectRange(0, original.indexOf(' [notes]'))
        def before = session.snapshot

        when:
        session.insertSectionAtCaret(net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant.SEPARATE_LARGE, 'new')

        then:
        session.snapshot.selectionStart == before.selectionStart
        session.snapshot.selectionEnd == before.selectionEnd
        session.snapshot.statusMessage.startsWith('Read-only card')

        when:
        session.pasteEscapingBraces('{x}')

        then:
        session.snapshot.statusMessage.startsWith('Read-only card')
        session.snapshot.source == before.source
        !session.snapshot.dirty
        !session.snapshot.canUndo()

        when:
        session.readOnly = false
        session.pasteEscapingBraces('{x}')

        then:
        session.source.startsWith('\\{x\\}')
        session.undo()
        session.source == original
    }
}
