package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

class WtiLiveLinkStorySpec extends Specification {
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
        session.applyLinkSuggestion(replacement)

        then:
        session.source == original.replace("old-target", "new-target")

        when:
        assert session.undo()

        then:
        session.source == original
        session.snapshot.caretOffset == caret
    }
}
