package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

import static java.nio.charset.StandardCharsets.UTF_8
import static net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession.Direction.*
import static net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession.ReplaceResult.*

class WtiLiveRefusalSpec extends Specification {
    private final session = new WtiLiveEditorSession(null)

    def 'a refused matching Replace preserves a #section section on repeat'() {
        given:
        load('x[n]->{x text}')
        if (section == 'just-exited') {
            openFirst()
            session.typeChar('{' as char)
            assert session.snapshot.justExitedEmbedId > 0
        }
        session.selectRange(0, 1)
        def before = state()

        expect:
        session.replaceCurrent('x', '\\', true) == REFUSED
        state() == before
        session.replaceCurrent('x', '\\', true) == REFUSED
        state() == before

        when: 'the user explicitly requests the next match'
        int next = session.source.lastIndexOf('x text')
        session.jumpToMatch(next, next + 1)

        then:
        session.snapshot.selectionStart == next
        session.snapshot.activeEmbedId > 0

        where:
        section << ['closed', 'just-exited']
    }

    def 'Replace distinguishes an unmatched selection, a committed edit and a locked card'() {
        given:
        load('x X')

        expect:
        session.replaceCurrent('x', 'y', true) == NO_MATCH

        when:
        session.selectRange(2, 3)

        then:
        session.replaceCurrent('x', 'y', true) == NO_MATCH
        session.replaceCurrent('x', 'y', false) == REPLACED
        session.source == 'x y'
        session.undo()

        when:
        session.readOnly = true
        def before = state()

        then:
        session.replaceCurrent('X', 'z', true) == REFUSED
        state() == before
    }

    def 'refusing #action after #exit preserves the expanded section and #direction re-entry'() {
        given:
        String raw = '[n]->{body}[next]->{x}'
        load(raw)
        openFirst()
        long id = session.snapshot.activeEmbedId
        session.typeChar(exit as char)
        assert session.snapshot.justExitedEmbedId == id
        assert session.snapshot.rootBlock.slices*.embed.findAll()*.expanded == [true, false]
        def before = state()

        when:
        if (action == 'paste') {
            session.paste('\\')
        } else {
            session.typeChar('\\' as char)
        }

        then:
        session.snapshot.statusMessage.contains('nearby edit')
        state() == before

        when:
        session.moveCaret(direction, false)

        then:
        session.snapshot.activeEmbedId == id
        session.snapshot.caretOffset == (exit == '{' ? raw.indexOf('body') : raw.indexOf('}'))

        where:
        action   | exit | direction
        'typing' | '{'  | RIGHT
        'paste'  | '{'  | DOWN
        'typing' | '}'  | LEFT
        'paste'  | '}'  | UP
    }

    def 'valid #action after top exit collapses the box and commits once'() {
        given:
        String raw = '[n]->{body}'
        load(raw)
        openFirst()
        session.typeChar('{' as char)

        when:
        edit(session)

        then:
        session.source == prefix + raw
        session.snapshot.justExitedEmbedId < 0
        session.snapshot.rootBlock.slices*.embed.findAll()*.expanded == [false]
        session.undo()
        session.source == raw

        where:
        action    | edit                         | prefix
        'typing'  | { it.typeChar('a' as char) } | 'a'
        'paste'   | { it.paste('word ') }        | 'word '
        'newline' | { it.insertNewline() }       | '\n'
    }

    def 'Replace All cannot move a closed child under a new sibling named #label'() {
        given:
        load('[a]->{X[c]->{secret}}')
        openFirst()
        session.setCaret(session.source.indexOf('X'), false)
        session.pasteRaw('draft ')
        session.pasteRaw('extra ')
        assert session.undo()
        assert session.snapshot.canUndo() && session.snapshot.canRedo()
        def before = state()

        expect:
        session.replaceAllMatches('X', "}[${label}]->{", true) == 0
        state() == before
        session.redo()
        session.source == '[a]->{draft extra X[c]->{secret}}'

        where:
        label << ['b', 'a']
    }

    def 'Replace All accepts offset shifts outside and inside the same open parent'() {
        given:
        String raw = 'X [X]->{X[c]->{secret} X}'
        load(raw)
        openFirst()

        expect:
        session.replaceAllMatches('X', 'longer', true) == 4
        session.source == raw.replace('X', 'longer')
        session.undo()
        session.source == raw
    }

    private void load(String raw) {
        session.loadDocument('doc', raw, raw.getBytes(UTF_8))
    }

    private void openFirst() {
        session.setCaret(session.source.indexOf('[') + 1, false)
        session.insertNewline()
        assert session.snapshot.activeEmbedId > 0
    }

    private List state() {
        def s = session.snapshot
        [s.source, s.selectionAnchor, s.caretOffset, s.structureEpoch, s.activeEmbedId,
         s.justExitedEmbedId, s.justExitedSide, s.rootBlock.slices*.embed.findAll()*.expanded,
         s.focusTrail*.embedId, s.dirty, s.canUndo(), s.canRedo()]
    }
}
