package net.wti.ui.components.wti

import net.wti.ui.components.wti.doc.WtiDoc
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocRow
import net.wti.ui.components.wti.doc.WtiDocPiece
import net.wti.ui.components.wti.doc.WtiDocSection
import net.wti.ui.components.wti.state.WtiDocViewState
import spock.lang.Specification

/// WTI-UI-01.1 steps 2 and 4: the document contract's rules and the view state's rules,
/// headless, with documents built by hand.
class WtiDocViewStateSpec extends Specification {

    def "closing an embed closes everything opened inside it, and nothing else"() {
        given:
        def state = new WtiDocViewState("r1")
        state.open("0.1.2")
        state.open("0.1.2.body.0.0.1")
        state.open("0.1.20")

        when:
        state.close("0.1.2")

        then:
        !state.isOpen("0.1.2")
        !state.isOpen("0.1.2.body.0.0.1")
        state.isOpen("0.1.20") // a sibling whose address only starts with the same digits stays open
    }

    def "a label toggles its embed"() {
        given:
        def state = new WtiDocViewState("r1")

        expect:
        state.toggle("0.0.1")
        state.isOpen("0.0.1")
        !state.toggle("0.0.1")
        !state.isOpen("0.0.1")
    }

    def "an embed holding an open expansion knows it"() {
        given:
        def state = new WtiDocViewState("r1")
        state.open("0.0.1")

        expect:
        !state.hasOpenInside("0.0.1")

        when:
        state.open("0.0.1.body.0.0.0")

        then:
        state.hasOpenInside("0.0.1")
    }

    def "a snapshot restores on the same revision and is dropped on another"() {
        given:
        def state = new WtiDocViewState("r1")
        state.open("0.0.1")
        state.open("0.2.0")
        def saved = state.snapshot()

        when:
        def again = new WtiDocViewState("r1")

        then:
        again.restore("r1", saved)
        again.snapshot() == ["0.0.1", "0.2.0"]

        and: "a changed document opens at the top (WTI-UI-01.4 X.2)"
        !new WtiDocViewState("r2").restore("r1", saved)
    }

    def "moving to a new revision clears what was open"() {
        given:
        def state = new WtiDocViewState("r1")
        state.open("0.0.1")

        expect:
        !state.resetFor("r1")
        state.isOpen("0.0.1")
        state.resetFor("r2")
        !state.isOpen("0.0.1")
    }

    def "two equal embeds stay separate because their addresses differ (X.1)"() {
        given:
        def body = { String a -> [new WtiDocSection(a, [new WtiDocRow(a + ".0", [new WtiDocPiece(a + ".0.0", "Same body.", 0)], 0)])] }
        def doc = new WtiDoc("r1", [new WtiDocSection("0.0", [new WtiDocRow("0.0.0", [
            new WtiDocEmbed("0.0.0.1", "same", true, true, body("0.0.0.1.body.0")),
            new WtiDocEmbed("0.0.0.3", "same", true, true, body("0.0.0.3.body.0")),
        ], 0)])])
        def state = new WtiDocViewState(doc.revision)

        when:
        state.toggle("0.0.0.1")

        then:
        state.isOpen("0.0.0.1")
        !state.isOpen("0.0.0.3")
    }

    def "a document refuses two nodes with one address"() {
        when:
        new WtiDoc("r1", [new WtiDocSection("0.0", [new WtiDocRow("0.0.0", [new WtiDocPiece("0.0.0", "clash", 0)], 0)])])

        then:
        thrown(IllegalArgumentException)
    }

    def "document lists are read-only and keep source order"() {
        given:
        def rows = [new WtiDocRow("0.0.0", [new WtiDocPiece("0.0.0.0", "first", 0)], 0),
                    new WtiDocRow("0.0.1", [new WtiDocPiece("0.0.1.0", "second", 0)], 1)]
        def section = new WtiDocSection("0.0", rows)

        when:
        section.rows.add(rows[0])

        then:
        thrown(UnsupportedOperationException)
        section.rows*.address == ["0.0.0", "0.0.1"]
        section.rows[1].bulletLevel == 1
    }
}
