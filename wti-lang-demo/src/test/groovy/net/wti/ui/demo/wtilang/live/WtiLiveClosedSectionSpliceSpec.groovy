package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

import static java.nio.charset.StandardCharsets.UTF_8
import static net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession.ReplaceResult.REFUSED

class WtiLiveClosedSectionSpliceSpec extends Specification {
    private final session = new WtiLiveEditorSession(null)
    private final String embed = '[note]->{Café 😀 hidden}'
    private final String original = "İ hidden before\r\n${embed}\r\nafter 😀\r\n"

    def setup() {
        session.loadDocument('section', original, original.getBytes(UTF_8))
    }

    def "#action refuses a partial closed section without altering the selection or undo and redo"() {
        given:
        session.pasteRaw('draft ')
        session.pasteRaw('second ')
        assert session.undo()
        int inside = session.source.lastIndexOf('hidden') + 2
        session.selectRange(inside, session.source.length())
        def before = session.snapshot
        String selected = before.source.substring(before.selectionStart, before.selectionEnd)

        when:
        def result = attempt(session, selected)

        then:
        result == refused
        Arrays.equals(session.source.getBytes(UTF_8), before.source.getBytes(UTF_8))
        session.snapshot.selectionStart == before.selectionStart
        session.snapshot.selectionEnd == before.selectionEnd
        session.snapshot.canUndo()
        session.snapshot.canRedo()
        session.snapshot.dirty
        session.snapshot.statusMessage.startsWith('Closed section:')

        when:
        session.redo()

        then:
        session.source == 'draft second ' + original

        where:
        action        | attempt                                                                     | refused
        'Typing'      | { s, text -> s.typeChar('x' as char); null }                                  | null
        'Enter'       | { s, text -> s.insertNewline(); null }                                       | null
        'Paste'       | { s, text -> s.paste('new text'); null }                                      | null
        'Braced paste'| { s, text -> s.pasteEscapingBraces('{new}'); null }                           | null
        'Wrap'        | { s, text -> s.wrapSelection('**', '**'); null }                              | null
        'Link wrap'   | { s, text -> s.wrapSelectionAsLink(); null }                                 | null
        'Extract'     | { s, text -> s.extractSelectionToSection(WtiEmbedVariant.SEPARATE_LARGE, 'copy') } | -1L
        'Replace'     | { s, text -> s.replaceSelectionIfMatches(text, 'replacement', true) }         | false
    }

    def "Replace All refuses the entire mixed visible and hidden batch without claiming a count"() {
        expect:
        session.replaceAllMatches('HIDDEN', 'edited', false) == 0
        Arrays.equals(session.source.getBytes(UTF_8), original.getBytes(UTF_8))
        session.snapshot.statusMessage.contains('No changes made')
        !session.snapshot.dirty
        !session.snapshot.canUndo()

        when:
        session.setCaret(original.indexOf('note') + 1, false)
        session.insertNewline() // opens the section label without editing it

        then:
        session.replaceAllMatches(']->{', ']<-{', true) == 0
        session.source == original
        session.replaceAllMatches('HIDDEN', 'edited', false) == 2
        session.source == original.replace('hidden', 'edited')
        session.undo()
        session.source == original
    }

    def "visible-only Replace All works across a closed section without touching it"() {
        expect:
        session.replaceAllMatches('AFTER', 'later', false) == 1
        session.source == original.replace('after', 'later')
        session.source.contains(embed)
        session.undo()
        session.source == original
    }

    def "#action preserves the whole closed section selection and its popover"() {
        given:
        session.pasteRaw('draft ')
        session.pasteRaw('second ')
        assert session.undo()
        int start = session.source.indexOf(embed)
        session.selectRange(start + embed.length(), start)
        assert session.engageLinkPopover(false)
        session.updatePopoverQuery('peek')
        def before = session.snapshot

        when:
        def result = transform(session, embed)

        then:
        result == refused
        session.source == before.source
        session.snapshot.selectionAnchor == before.selectionAnchor
        session.snapshot.caretOffset == before.caretOffset
        session.snapshot.structureEpoch == before.structureEpoch
        session.snapshot.statusMessage.startsWith('Closed section:')
        session.popoverEngaged
        session.snapshot.linkIntent.queryText == 'peek'
        session.snapshot.canUndo() && session.snapshot.canRedo()
        session.redo()
        session.source == 'draft second ' + original

        where:
        action      | transform                                                                          | refused
        'Replace'   | { s, text -> s.replaceCurrent(text, '', true) }                                    | REFUSED
        'Wrap'      | { s, text -> s.wrapSelection('**', '**') }                                         | null
        'Link wrap' | { s, text -> s.wrapSelectionAsLink() }                                             | null
        'URL paste' | { s, text -> s.paste('https://example.org') }                                      | null
        'Extract'   | { s, text -> s.extractSelectionToSection(WtiEmbedVariant.SEPARATE_LARGE, 'copy') } | -1L
    }

    def "Replace keeps a match selected when it spans prose on both sides of a closed section"() {
        given:
        String query = "before\r\n${embed}\r\nafter"
        def match = session.findMatches(query, true).first()
        session.jumpToMatch(match.start, match.end)

        expect:
        session.replaceCurrent(query, 'updated', true) == REFUSED
        session.source == original
        session.selectedText == query
        !session.snapshot.dirty
        !session.snapshot.canUndo()
    }

    def "#action removes a whole section selected with Shift and Right in one undo step"() {
        given:
        int start = original.indexOf(embed)
        session.setCaret(start, false)
        session.moveCaret(WtiLiveEditorSession.Direction.RIGHT, true)
        assert session.selectedText == embed

        when:
        def clipboard = delete(session)

        then:
        clipboard == (action == 'Cut' ? embed : null)
        session.source == original.replace(embed, '')
        session.snapshot.caretOffset == start
        session.undo()
        session.source == original
        session.selectedText == embed
        !session.snapshot.canUndo()

        where:
        action      | delete
        'Delete'    | { it.deleteForward() }
        'Backspace' | { it.backspace() }
        'Cut'       | { it.cutSelection() }
    }

    def "an explicitly selected whole closed section can still be replaced"() {
        given:
        int start = original.indexOf(embed)
        session.selectRange(start, start + embed.length())

        when:
        session.pasteRaw('replacement')

        then:
        session.source == original.replace(embed, 'replacement')
        session.undo()
        Arrays.equals(session.source.getBytes(UTF_8), original.getBytes(UTF_8))
    }

    def "an insertion into an open body works but an insertion into a closed body does not"() {
        given:
        int at = original.lastIndexOf('hidden')
        session.setCaret(at, false)

        when:
        session.pasteRaw('x ')

        then:
        session.source == original
        !session.snapshot.canUndo()

        when:
        session.setCaret(original.indexOf('note') + 1, false)
        session.insertNewline()
        session.setCaret(at, false)
        session.pasteRaw('x ')

        then:
        session.source == original.substring(0, at) + 'x ' + original.substring(at)
        session.undo()
        session.source == original
    }

    def "Replace All cannot make an existing escape consume a closed opener from outside its span"() {
        given:
        String raw = "\\ [note]->{Café😀}\r\n"
        session.loadDocument('escape', raw, raw.getBytes(UTF_8))
        assert session.collectSectionLabels() == ['note']

        expect:
        session.replaceAllMatches(' ', '', true) == 0
        Arrays.equals(session.source.getBytes(UTF_8), raw.getBytes(UTF_8))
        session.collectSectionLabels() == ['note']
        session.snapshot.statusMessage.contains('nearby edits')
        !session.snapshot.canUndo()
    }

    def "typing an escape at the opener is refused but adjoining ordinary text is safe"() {
        given:
        String raw = '[note]->{Café😀}' + '\r\n'
        session.loadDocument('escape', raw, raw.getBytes(UTF_8))
        assert session.collectSectionLabels() == ['note']

        when:
        session.typeChar('\\' as char)

        then:
        Arrays.equals(session.source.getBytes(UTF_8), raw.getBytes(UTF_8))
        session.collectSectionLabels() == ['note']
        session.snapshot.statusMessage.contains('nearby edit')
        !session.snapshot.canUndo()

        when:
        session.typeChar('x' as char)

        then:
        session.source == 'x' + raw
        session.collectSectionLabels() == ['note']
        session.undo()
        session.source == raw
    }
}
