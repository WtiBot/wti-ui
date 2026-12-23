package net.wti.ui.components.wti

import net.wti.ui.components.wti.doc.WtiDocPath
import net.wti.ui.components.wti.doc.WtiDocPin
import net.wti.ui.components.wti.doc.WtiDocPinGate
import spock.lang.Specification

import static net.wti.ui.components.wti.doc.WtiDocPin.State.*

/// WTI-UI-02 pin-state: decision 1B from history #41. Warn, and block only promotion.
/// Missing data is broken; missing access asks for access instead.
class WtiDocPinGateSpec extends Specification {

    static WtiDocPin pin(String path, WtiDocPin.State state, boolean required = false, boolean changed = false) {
        new WtiDocPin(WtiDocPath.parse(path), "r1", state, required, changed)
    }

    def "a draft always saves, with a warning for every pin that didn't open"() {
        given:
        def broken = pin("doc1/Friday", BROKEN, true, true)
        def hidden = pin("doc2/Plan", NO_ACCESS)
        def verdict = WtiDocPinGate.check([pin("doc1/Monday", OPEN), broken, hidden], null)

        expect:
        verdict.canSave()
        verdict.warnings == [broken, hidden]
    }

    def "a new or changed required pin that is broken blocks promotion"() {
        given:
        def broken = pin("doc1/Objections/Open~2", BROKEN, true, true)
        def verdict = WtiDocPinGate.check([broken], null)

        expect:
        !verdict.canPromote()
        verdict.promotionBlockers == [broken]
    }

    def "broken ordinary links and already-broken old evidence don't block promotion"() {
        expect:
        WtiDocPinGate.check([pin("doc1/a", BROKEN, false, true), pin("doc1/b", BROKEN, true, false)], null).canPromote()
    }

    def "a pin we can't reach asks for access and never counts as broken"() {
        given:
        def hidden = pin("doc2/Plan", NO_ACCESS, true, true)
        def verdict = WtiDocPinGate.check([hidden], null)

        expect:
        verdict.accessRequests == [hidden]
        verdict.promotionBlockers.isEmpty()
        verdict.canPromote()
    }

    def "an override lets promotion through and keeps the blockers on record"() {
        given:
        def broken = pin("doc1/Friday", BROKEN, true, true)
        def verdict = WtiDocPinGate.check([broken], new WtiDocPinGate.Override("James", "evidence was retracted"))

        expect:
        verdict.canPromote()
        verdict.promotionBlockers == [broken]
        verdict.override.who == "James"
    }

    def "an override with nothing to override is not recorded"() {
        expect:
        WtiDocPinGate.check([pin("doc1/a", OPEN)], new WtiDocPinGate.Override("James", "just in case")).override == null
    }

    def "a blank override can't let a broken required pin through"() {
        when:
        WtiDocPinGate.check([pin("doc1/Friday", BROKEN, true, true)], new WtiDocPinGate.Override(" ", "\t"))

        then:
        thrown(IllegalArgumentException)
    }

    def "an override must say who and why"() {
        when:
        new WtiDocPinGate.Override(who, why)

        then:
        thrown(IllegalArgumentException)

        where:
        who     | why
        null    | "x"
        "James" | ""
        " "     | "x"
        "James" | "\t"
        "James" | null
        "\u00A0" | "x"
        "\u2003" | "x"
        "James" | "\u00A0"
        "James" | "\u2003 \t"
    }
}
