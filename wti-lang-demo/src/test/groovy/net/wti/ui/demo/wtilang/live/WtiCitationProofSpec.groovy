package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.live.model.WtiCitationProvider
import net.wti.ui.demo.wtilang.live.model.WtiCitationRangeMath
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

class WtiCitationProofSpec extends Specification {
    private static final String TEXT = "same\r\n😀 same"
    private static final String PIN = WtiCitationStatement.shortSha256Hex(TEXT)
    private static final String TARGET = "cite:panel:note@${PIN}#c9-13"

    private static WtiCitationStatement statement(String digest) {
        new WtiCitationStatement('panel:note', 'alex', 'Alex', 'Note', 'cite:panel:note',
                TEXT, 'note', '', digest, 0, 'live-card-label')
    }

    def "pinned slices require evidence even when the quote matches (#status)"() {
        when:
        def slice = WtiCitationRangeMath.resolveInitialSlice(statement(digest), TARGET, 'same')

        then:
        slice.status.name() == status
        slice.verified == (status == 'VERIFIED')
        slice.sourceChanged == (status == 'SOURCE_CHANGED')
        [slice.start, slice.end] == bounds
        !slice.rematchedAfterEdit
        slice.pinnedDigest == PIN
        slice.currentDigest == (digest ?: '')

        where:
        digest         | status           | bounds
        null           | 'MISSING_PROOF'  | [0, 0]
        ''             | 'MISSING_PROOF'  | [0, 0]
        '0123456789ab' | 'SOURCE_CHANGED' | [0, 0]
        PIN            | 'VERIFIED'       | [9, 13]
    }

    def "an unproven pin is flagged and cannot be rewritten by the resizer (#digest)"() {
        given:
        def session = new WtiLiveEditorSession(null)
        def original = "@alex: [Note](${TARGET}) \"same\""
        def current = statement(digest)
        session.citationProvider = Stub(WtiCitationProvider) {
            resolveByTarget(TARGET) >> current
        }
        session.loadDocument('review', original, null)
        session.setCaret(3, false)

        expect:
        session.snapshot.pinIssues*.target == [TARGET]
        session.snapshot.pinIssues.first().sourceChanged == changed
        session.engageCitationAtCaret()
        session.snapshot.citationIntent.statement == null
        session.snapshot.citationIntent.unavailableReason
        !session.resizeActiveCitation(0, 4, true)
        session.source == original
        !session.snapshot.canUndo()

        where:
        digest         | changed
        ''             | false
        '0123456789ab' | true
    }

    def "a missing pinned target cannot be replaced by a search hit with identical text"() {
        given:
        def session = new WtiLiveEditorSession(null)
        def other = new WtiCitationStatement('other', 'alex', 'Alex', 'Other', 'cite:other',
                TEXT, 'other', '', PIN, 0, 'live-card-label')
        session.citationProvider = Stub(WtiCitationProvider) {
            resolveByTarget(TARGET) >> null
            searchStatements('alex', 'same') >> [new WtiCitationProvider.StatementMatch(other, 0, 4, 1)]
        }
        session.loadDocument('review', "@alex: [Note](${TARGET}) \"same\"", null)
        session.setCaret(3, false)

        expect:
        session.engageCitationAtCaret()
        session.snapshot.citationIntent.statement == null
        session.snapshot.citationIntent.unavailableReason
        !session.snapshot.canUndo()
    }

    def "unpinned legacy quotes still rematch after edits"() {
        when:
        def slice = WtiCitationRangeMath.resolveInitialSlice(statement(''), 'cite:note#c1-5', 'same')

        then:
        slice.rematchedAfterEdit
        [slice.start, slice.end] == [0, 4]
    }
}
