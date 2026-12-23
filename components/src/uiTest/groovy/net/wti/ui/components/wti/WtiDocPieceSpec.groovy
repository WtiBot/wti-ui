package net.wti.ui.components.wti

import net.wti.ui.components.wti.doc.*
import spock.lang.Specification

class WtiDocPieceSpec extends Specification {
    def "pieces preserve identity, punctuation and whitespace without crossing into another note"() {
        given:
        def first = new WtiDocPiece("0.0.0", "  Friday", WtiDocFormat.BOLD)
        def comma = new WtiDocPiece("0.0.1", ",", WtiDocFormat.BOLD)
        def link = new WtiDocLink("0.0.2", "C7", "Friday", false)
        def nested = new WtiDocPiece("0.0.3.0.0.0", "  Friday", WtiDocFormat.PLAIN)
        def body = new WtiDocRow("0.0.3.0.0", [nested], 0)
        def note = new WtiDocEmbed("0.0.3", "More", true, true, [new WtiDocSection("0.0.3.0", [body])])
        def code = new WtiDocCode("0.0.4", "Friday")
        def row = new WtiDocRow("0.0", [first, comma, link, note, code], 0)
        def last = new WtiDocPiece("1.0.0", " bring tea\t", 0)
        def doc = new WtiDoc("r1", [new WtiDocSection("0", [row]),
            new WtiDocSection("1", [new WtiDocRow("1.0", [last], 1)])])

        expect:
        doc.pieces() == [first, comma, last]
        doc.pieces()*.text.join() == "  Friday, bring tea\t"
        doc.sections.first().pieces() == [first, comma]
        row.pieces() == [first, comma]
        row.pieces().first().is(row.items.first())
        row.items == [first, comma, link, note, code]
        note.pieces() == [nested]
        WtiDoc.empty("r2").pieces().empty

        when:
        doc.pieces().clear()

        then:
        thrown(UnsupportedOperationException)
    }
}
