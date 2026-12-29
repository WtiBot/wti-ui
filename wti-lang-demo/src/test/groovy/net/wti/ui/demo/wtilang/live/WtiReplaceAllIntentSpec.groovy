package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

class WtiReplaceAllIntentSpec extends Specification {
    private static final String ORIGINAL = 'Ask [review notes](old-target), then keep writing.\r\n'
    private final proposal = WtiLinkSuggestion.forDocument('new', 'Current review', 'new-target', null)

    private WtiLiveEditorSession openLink(WtiLinkTargetProvider provider, String text) {
        def session = new WtiLiveEditorSession(provider)
        session.loadDocument('notes', text, null)
        session.setCaret(text.indexOf('review') + 2, false)
        assert session.engageLinkPopover(false)
        assert session.snapshot.linkIntent.queryText == 'old-target'
        session
    }

    def 'successful Replace All invalidates the old suggestion even when changing #query'() {
        given:
        def provider = Stub(WtiLinkTargetProvider)
        provider.query(_, _, _, _, _) >> { long revision, String label, String search, String doc,
                                            WtiLinkTargetProvider.Callback callback ->
            callback.onResults(revision, [proposal])
        }
        def session = openLink(provider, ORIGINAL)
        def saved = session.snapshot.linkIntent.suggestions.first()
        String updated = ORIGINAL.replace(query, replacement)

        when:
        assert session.replaceAllMatches(query, replacement, true) == 1
        session.applyLinkSuggestion(saved)

        then:
        session.source == updated
        session.snapshot.linkIntent == null
        !session.commitInlineSuggestion()
        session.undo()
        session.source == ORIGINAL
        !session.snapshot.canUndo()
        session.redo()
        session.source == updated

        where:
        query    | replacement
        'Ask'    | 'An entirely different introduction to'
        'review' | 'author'
    }

    def 'late results cannot restore an obsolete link after reopening with provider present = #connected'() {
        given:
        List replies = []
        def provider = Stub(WtiLinkTargetProvider)
        provider.query(_, _, _, _, _) >> { long revision, String label, String search, String doc,
                                            WtiLinkTargetProvider.Callback callback ->
            replies << { item -> callback.onResults(revision, [item]) }
        }
        def session = openLink(provider, ORIGINAL)
        def prior = replies.first()
        def fresh = WtiLinkSuggestion.forDocument('fresh', 'Ready', 'fresh-target', null)

        when:
        assert session.replaceAllMatches('Ask', 'Please ask', true) == 1
        prior(proposal)

        then:
        session.snapshot.linkIntent == null
        session.source == ORIGINAL.replace('Ask', 'Please ask')

        when:
        if (!connected) {
            session.setTargetProvider(null)
        }
        session.setCaret(session.source.indexOf('review') + 2, false)
        assert session.engageLinkPopover(false)
        if (connected) {
            replies.last().call(fresh)
        }
        def displayed = session.snapshot.linkIntent.suggestions
        prior(proposal)

        then:
        displayed*.targetText == (connected ? [fresh.targetText] : [])
        session.snapshot.linkIntent.suggestions == displayed

        when:
        if (connected) {
            session.applyLinkSuggestion(displayed.first())
        }

        then:
        session.source == ORIGINAL.replace('Ask', 'Please ask').replace('old-target', connected ? 'fresh-target' : 'old-target')

        where:
        connected << [true, false]
    }

    def 'Replace All retires inline completion before Enter can insert at the old position'() {
        given:
        def provider = Stub(WtiLinkTargetProvider)
        provider.query(_, _, _, _, _) >> { long revision, String label, String search, String doc,
                                            WtiLinkTargetProvider.Callback callback ->
            callback.onResults(revision, [proposal])
        }
        def session = new WtiLiveEditorSession(provider)
        String prefix = 'Ask [review'
        session.loadDocument('notes', prefix, null)
        session.setCaret(prefix.length(), false)
        session.typeChar(']' as char)
        session.typeChar('(' as char)
        assert session.inlineTargetMode
        assert session.snapshot.linkIntent.suggestions*.targetText == [proposal.targetText]

        when:
        assert session.replaceAllMatches('Ask', 'Please ask', true) == 1

        then:
        !session.commitInlineSuggestion()
        session.snapshot.linkIntent == null
        session.source == 'Please ask [review]('
    }

    def 'Replace All also invalidates a pending citation at its old offset'() {
        given:
        def session = new WtiLiveEditorSession(null)
        session.loadDocument('notes', 'Ask ', null)
        session.setCaret(4, false)
        session.typeChar('@' as char)
        assert session.citationPickerActive

        when:
        assert session.replaceAllMatches('Ask', 'Please ask', true) == 1

        then:
        session.snapshot.citationIntent == null
        !session.commitCitationSelection()
        session.source == 'Please ask @'
    }

    def 'Replace All maps the caret at #before across two replacements with #replacement'() {
        given:
        def session = new WtiLiveEditorSession(null)
        String original = 'abc abc tail'
        session.loadDocument('notes', original, null)
        session.setCaret(before, false)

        when:
        int count = session.replaceAllMatches('abc', replacement, true)

        then:
        count == 2
        session.source == original.replace('abc', replacement)
        session.snapshot.caretOffset == after
        session.snapshot.selectionAnchor == after

        where:
        before | replacement | after
        0      | 'words'     | 0
        3      | 'words'     | 5
        4      | 'words'     | 6
        8      | 'words'     | 12
        2      | 'x'         | 1
        7      | ''          | 1
        1      | '😀z'       | 0
    }

    def 'no match or hidden match leaves the live link usable (#query)'() {
        given:
        String original = ORIGINAL + '[Closed]->{secret}'
        def session = openLink(null, original)

        when:
        int count = session.replaceAllMatches(query, 'new text', true)

        then:
        count == 0
        session.source == original
        !session.snapshot.canUndo()
        session.snapshot.linkIntent.queryText == 'old-target'

        when:
        session.applyLinkSuggestion(proposal)

        then:
        session.source == original.replace('old-target', 'new-target')

        where:
        query << ['absent', 'secret']
    }
}
