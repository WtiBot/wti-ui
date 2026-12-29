package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.api.WtiExampleEntry
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus
import net.wti.ui.demo.wtilang.live.model.InMemoryWtiLinkTargetProvider
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentMode
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant
import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

class WtiLiveLinkStorySpec extends Specification {
    def "the same catalog entry in two popovers applies only from the current row"() {
        given:
        def entry = new WtiExampleEntry('guide', 'Guide', '', '', WtiFeatureStatus.WORKS, '', '', '', 'Notes')
        def session = new WtiLiveEditorSession(new InMemoryWtiLinkTargetProvider([entry]))
        String original = 'See [one] and [two].'
        session.loadDocument('notes', original, null)
        session.setCaret(original.indexOf('one'), false)
        assert session.engageLinkPopover(false)
        def prior = session.snapshot.linkIntent.suggestions.find { it.id == 'doc:guide' }
        assert prior != null
        session.dismissLinkPopover()
        session.setCaret(original.indexOf('two'), false)
        assert session.engageLinkPopover(false)
        def current = session.snapshot.linkIntent.suggestions.find { it.id == prior.id }
        assert current.binding.idValue == 'guide'

        when:
        session.applyLinkSuggestion(prior)

        then:
        session.source == original
        !session.snapshot.canUndo()
        session.popoverEngaged

        when:
        session.applyLinkSuggestion(current)

        then:
        session.source == 'See [one] and [two](guide).'
        session.undo()
        session.source == original
        !session.snapshot.canUndo()
    }

    private static WtiLinkTargetProvider deferredProvider(List replies) {
        { long rev, String label, String query, String doc, WtiLinkTargetProvider.Callback reply ->
            replies << { row -> reply.onResults(rev, [row]) }
        } as WtiLinkTargetProvider
    }

    def "a second batch for the same query replaces the first row even when its id is reused"() {
        given:
        def replies = []
        def session = new WtiLiveEditorSession(deferredProvider(replies))
        String original = 'See [notes](old).'
        session.loadDocument('notes', original, null)
        session.setCaret(original.indexOf('notes'), false)
        assert session.engageLinkPopover(false)
        def reply = replies.first()
        reply.call(WtiLinkSuggestion.forDocument('guide', 'Guide', 'first', null))
        def prior = session.snapshot.linkIntent.suggestions.first()
        reply.call(WtiLinkSuggestion.forDocument('guide', 'Guide', 'second', null))
        def current = session.snapshot.linkIntent.suggestions.first()

        when:
        session.applyLinkSuggestion(prior)

        then:
        session.source == original
        !session.snapshot.canUndo()
        session.snapshot.linkIntent.suggestions == [current]

        when:
        session.applyLinkSuggestion(current)

        then:
        session.source == 'See [notes](second).'
        session.undo()
        session.source == original
        !session.snapshot.canUndo()
    }

    def "filtering retires the displayed row immediately and only the latest reply can supply a choice"() {
        given:
        def replies = []
        def guide = WtiLinkSuggestion.forDocument('guide', 'Guide', 'guide', null)
        def session = new WtiLiveEditorSession(deferredProvider(replies))
        String original = 'See [notes](old).'
        session.loadDocument('notes', original, null)
        session.setCaret(original.indexOf('notes'), false)
        assert session.engageLinkPopover(false)
        replies[0].call(guide)
        def prior = session.snapshot.linkIntent.suggestions.first()

        when:
        session.updatePopoverQuery('g')
        session.applyLinkSuggestion(prior)

        then:
        session.source == original
        !session.snapshot.canUndo()
        session.snapshot.linkIntent.suggestions.empty

        when:
        session.updatePopoverQuery('gu')
        replies[2].call(guide)
        def current = session.snapshot.linkIntent.suggestions.first()
        replies[1].call(WtiLinkSuggestion.forDocument('glossary', 'Glossary', 'glossary', null))
        session.applyLinkSuggestion(prior)

        then:
        session.source == original
        !session.snapshot.canUndo()
        session.snapshot.linkIntent.suggestions == [current]

        when:
        session.applyLinkSuggestion(current)

        then:
        session.source == 'See [notes](guide).'
        session.undo()
        session.source == original
        !session.snapshot.canUndo()
    }

    def "inline typing publishes no old choices while the next query is pending"() {
        given:
        def replies = []
        def session = new WtiLiveEditorSession(deferredProvider(replies))
        '[notes]('.each { session.typeChar(it as char) }
        def guide = WtiLinkSuggestion.forDocument('guide', 'Guide', 'guide', null)
        replies.last().call(guide)
        assert session.snapshot.linkIntent.suggestions*.id == ['guide']
        def snapshots = []
        session.addListener({ snapshots << it } as WtiLiveEditorSession.Listener)

        when:
        session.typeChar('g' as char)

        then:
        snapshots && snapshots.every { it.linkIntent.suggestions.empty }
        !session.commitInlineSuggestion()
        session.source == '[notes](g'

        when:
        replies.last().call(guide)

        then:
        session.commitInlineSuggestion()
        session.source == '[notes](guide)'
        session.undo()
        session.source == '[notes](g'
    }

    def "disconnecting a provider retires its rows while a deliberate direct target still works"() {
        given:
        def session = new WtiLiveEditorSession(new InMemoryWtiLinkTargetProvider([]))
        session.loadDocument('notes', 'See [guide].', null)
        session.setCaret(6, false)
        assert session.engageLinkPopover(false)
        session.updatePopoverQuery('https://example.org/guide')
        def prior = session.snapshot.linkIntent.suggestions.first()

        when:
        session.setTargetProvider(null)
        session.applyLinkSuggestion(prior)

        then:
        session.source == 'See [guide].'
        session.snapshot.linkIntent.suggestions.empty
        !session.snapshot.canUndo()

        when:
        session.applyLinkSuggestion(WtiLinkSuggestion.forExternalUrl(prior.targetText))

        then:
        session.source == 'See [guide](https://example.org/guide).'
        session.undo()
        session.source == 'See [guide].'
        !session.snapshot.canUndo()
    }

    def "#key removes the closing bracket without letting the old choice consume adjacent prose"() {
        given:
        def session = new WtiLiveEditorSession(new InMemoryWtiLinkTargetProvider([]))
        String original = 'See [guide\nNext paragraph.'
        int bracket = original.indexOf('\n')
        session.loadDocument('notes', original, null)
        session.setCaret(bracket, false)
        session.typeChar(']' as char)
        def prior = session.snapshot.linkIntent.suggestions.first()
        if (key == 'Delete') {
            session.setCaret(bracket, false)
        }

        when:
        remove(session)
        session.applyLinkSuggestion(prior)

        then:
        session.source == original
        session.snapshot.caretOffset == bracket
        session.snapshot.linkIntent == null
        session.undo()
        session.source == 'See [guide]\nNext paragraph.'
        session.undo()
        session.source == original
        !session.snapshot.canUndo()

        where:
        key         | remove
        'Backspace' | { it.backspace() }
        'Delete'    | { it.deleteForward() }
    }

    def "Delete after the closing bracket keeps the choice only if the link still ends there (#suffix)"() {
        given:
        def replies = []
        def session = new WtiLiveEditorSession(deferredProvider(replies))
        session.loadDocument('notes', '[guide] ' + suffix, null)
        session.setCaret('[guide]'.length(), false)
        assert session.engageLinkPopover(false)
        replies.first().call(WtiLinkSuggestion.forDocument('new', 'New', 'new', null))
        def row = session.snapshot.linkIntent.suggestions.first()

        when:
        session.deleteForward()
        session.applyLinkSuggestion(row)

        then:
        session.source == expected
        session.snapshot.linkIntent == null
        session.undo()
        session.source == afterUndo

        where:
        suffix  | expected             | afterUndo
        '(old)' | '[guide](old)'       | '[guide] (old)'
        'text'  | '[guide](new)text'   | '[guide]text'
    }

    private static WtiLiveEditorSession ambientBefore(String suffix, List replies) {
        def session = new WtiLiveEditorSession(deferredProvider(replies))
        // Close the label at a line end, then join the lines with the picker still active.
        session.loadDocument('notes', '[guide\n' + suffix, null)
        session.setCaret('[guide'.length(), false)
        session.typeChar(']' as char)
        session.deleteForward()
        assert session.source == '[guide]' + suffix
        assert session.snapshot.linkIntent.mode == LinkIntentMode.AMBIENT
        return session
    }

    def "Delete inside #suffix extends the parsed link and retires the ambient Tab range"() {
        given:
        def replies = []
        def session = ambientBefore(suffix, replies)
        session.setCaret(session.source.lastIndexOf('('), false)

        when:
        session.deleteForward()
        boolean engaged = session.engageLinkPopover(true)
        if (engaged) {
            replies.last().call(WtiLinkSuggestion.forDocument('new', 'New', 'new', null))
            session.applyLinkSuggestion(session.snapshot.linkIntent.suggestions.first())
        }

        then:
        session.source == '[guide](' + target + ')'
        session.linkTargetAtCaret == target
        !engaged
        session.snapshot.linkIntent == null

        when: 'a deliberate reopen uses the entire current link'
        assert session.engageLinkPopover(false)
        replies.last().call(WtiLinkSuggestion.forDocument('new', 'New', 'new', null))
        session.applyLinkSuggestion(session.snapshot.linkIntent.suggestions.first())

        then:
        session.source == '[guide](new)'
        session.undo()
        session.source == '[guide](' + target + ')'

        where:
        suffix      | target
        '((old)'    | 'old'
        '(pre(old)' | 'preold'
    }

    def "inline commit refuses a target already closed by the existing suffix"() {
        given:
        def replies = []
        def session = ambientBefore('old)', replies)
        session.typeChar('(' as char)
        replies.last().call(WtiLinkSuggestion.forDocument('new', 'New', 'new', null))
        assert session.snapshot.linkIntent.suggestions*.id == ['new']

        expect:
        !session.commitInlineSuggestion()
        session.source == '[guide](old)'
        session.snapshot.linkIntent == null
        session.undo()
        session.source == '[guide]old)'
    }

    def "a fresh #choice row after Tab requires the same parsed link before '#suffix'"() {
        given:
        def replies = []
        def session = ambientBefore(suffix, replies)
        session.typeChar('(' as char)
        assert session.engageLinkPopover(true)
        session.updatePopoverQuery('new')
        replies.last().call(row)
        def current = session.snapshot.linkIntent.suggestions.first()

        when:
        session.applyLinkSuggestion(current)

        then:
        session.source == expected
        session.snapshot.linkIntent == null
        session.undo()
        session.source == afterUndo

        where:
        choice     | suffix | expected           | afterUndo
        'document' | 'old)' | '[guide](old)'     | '[guide]old)'
        'section'  | 'old)' | '[guide](old)'     | '[guide]old)'
        'document' | 'tail' | '[guide](new)tail' | '[guide](tail'
        row = choice == 'section'
                ? WtiLinkSuggestion.forEmbedVariant(WtiEmbedVariant.SEPARATE_SMALL, 'guide')
                : WtiLinkSuggestion.forDocument('new', 'New', 'new', null)
    }

    def "backspacing a target character refreshes inline completion and preserves the suffix"() {
        given:
        def session = new WtiLiveEditorSession(new InMemoryWtiLinkTargetProvider([]))
        session.loadDocument('notes', '\nNext paragraph.', null)
        String draft = '[guide](https://example.org'
        (draft + 'x').each { session.typeChar(it as char) }
        def prior = session.snapshot.linkIntent.suggestions.first()

        when:
        session.backspace()
        session.applyLinkSuggestion(prior)

        then:
        session.source == draft + '\nNext paragraph.'
        session.inlineTargetMode
        session.commitInlineSuggestion()
        session.source == draft + ')\nNext paragraph.'
        session.undo()
        session.source == draft + '\nNext paragraph.'
    }

    def "a section rename retires the previous link offsets while a fresh popover can still commit"() {
        given:
        String original = '[A]->{notes} See [guide](old) today.'
        def session = new WtiLiveEditorSession(new InMemoryWtiLinkTargetProvider([]))
        session.loadDocument('notes', original, null)
        long id = session.snapshot.rootBlock.slices.find { it.embed }.embed.embedId
        session.setCaret(original.indexOf('guide'), false)
        session.insertNewline()
        assert session.popoverEngaged
        session.updatePopoverQuery('https://example.org/old')
        def prior = session.snapshot.linkIntent.suggestions.first()
        long epoch = session.snapshot.structureEpoch

        when:
        assert session.renameEmbedLabel(id, 'Agenda')
        def renamed = session.snapshot
        session.applyLinkSuggestion(prior)

        then:
        renamed.structureEpoch > epoch
        session.source == original.replace('[A]', '[Agenda]')
        session.snapshot.caretOffset == renamed.caretOffset
        session.snapshot.structureEpoch == renamed.structureEpoch
        !session.popoverEngaged

        when:
        assert session.engageLinkPopover(false)
        session.updatePopoverQuery('https://example.org/current')
        def current = session.snapshot.linkIntent.suggestions.first()
        session.refreshPinHealth()
        session.applyLinkSuggestion(prior)

        then:
        session.source == renamed.source
        session.popoverEngaged
        session.snapshot.linkIntent.suggestions == [current]

        when:
        session.applyLinkSuggestion(current)

        then:
        session.source == renamed.source.replace('(old)', '(https://example.org/current)')
        session.undo()
        session.source == renamed.source
        session.undo()
        session.source == original
        !session.snapshot.canUndo()
    }

    def "inline completion stays current as the user types a target"() {
        given:
        def session = new WtiLiveEditorSession(new InMemoryWtiLinkTargetProvider([]))
        String draft = '[guide](https://example.org'
        draft.each { session.typeChar(it as char) }
        assert session.inlineTargetMode

        expect:
        session.commitInlineSuggestion()
        session.source == draft + ')'
        session.snapshot.caretOffset == session.source.length()
        !session.inlineTargetMode
        session.undo()
        session.source == draft
    }

    def "a previous variant choice expires when another section changes"() {
        given:
        def session = new WtiLiveEditorSession(null)
        String original = '[A]->{notes} [B]->{tasks}'
        session.loadDocument('notes', original, null)
        long id = session.snapshot.rootBlock.slices*.embed.findAll().last().embedId
        session.setCaret(1, false)
        assert session.engageLinkPopover(false)
        def prior = WtiLinkSuggestion.forEmbedVariant(WtiEmbedVariant.SEPARATE_SMALL, 'A')

        when:
        assert session.renameEmbedLabel(id, 'Backlog')
        session.applyLinkSuggestion(prior)

        then:
        session.source == original.replace('[B]', '[Backlog]')
        session.undo()
        session.source == original
        !session.snapshot.canUndo()
    }

    def "cancel a link retarget without rewriting prose, then undo a committed target in one step"() {
        given:
        String original = "Ask [review notes](old-target), then keep writing.\r\n"
        int caret = original.indexOf("review") + 2
        def provider = Mock(WtiLinkTargetProvider)
        def replacement = WtiLinkSuggestion.forDocument("new", "Current review", "new-target", null)
        provider.query(_, _, _, _, _) >> { long revision, String label, String query, String doc,
                                            WtiLinkTargetProvider.Callback callback ->
            callback.onResults(revision, [replacement])
        }
        def session = new WtiLiveEditorSession(provider)
        session.loadDocument("rehearsal", original, null)
        session.setCaret(caret, false)

        when:
        assert session.engageLinkPopover(false)
        assert session.snapshot.linkIntent.queryText == "old-target"
        session.updatePopoverQuery("new")
        assert session.escape()

        then:
        session.source == original
        session.snapshot.caretOffset == caret
        !session.snapshot.dirty

        when:
        assert session.engageLinkPopover(false)
        session.updatePopoverQuery("new")
        session.applyLinkSuggestion(session.snapshot.linkIntent.suggestions.first())

        then:
        session.source == original.replace("old-target", "new-target")

        when:
        assert session.undo()

        then:
        session.source == original
        session.snapshot.caretOffset == caret
    }
}
