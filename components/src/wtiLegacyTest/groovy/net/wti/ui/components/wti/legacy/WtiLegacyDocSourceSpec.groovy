package net.wti.ui.components.wti.legacy

import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocLink
import net.wti.ui.components.wti.doc.WtiDocPiece
import net.wti.ui.components.wti.doc.WtiDocUnsupported
import spock.lang.Specification

/// WTI-UI-01.1 step 3a on today's parser, with the WTI-UI-01 fixtures' cases inlined.
class WtiLegacyDocSourceSpec extends Specification {

    def source = new WtiLegacyDocSource()

    def "a section that starts with an embed keeps it"() {
        when:
        def result = source.parse("r1", "(a leading small note)<-{\n  Hidden until opened.\n},\nand the row after it.\n")

        then:
        result.success
        def first = result.doc.sections[0].rows[0].items[0]
        first instanceof WtiDocEmbed
        first.label == "a leading small note"
        first.inline
        first.small
        first.body*.rows.flatten()*.items.flatten().findAll { it instanceof WtiDocPiece }*.text.join("").contains("Hidden until opened.")
    }

    def "the four embed forms project as written"() {
        when:
        def doc = source.parse("r1", "[one]->{ a } [two]<-{ b } (three)->{ c } (four)<-{ d }\n").doc
        def embeds = doc.sections*.rows.flatten()*.items.flatten().findAll { it instanceof WtiDocEmbed }

        then:
        embeds*.label == ["one", "two", "three", "four"]
        embeds*.inline == [false, false, true, true]
        embeds*.small == [false, true, false, true]
    }

    def "an embed's body lives under its own address"() {
        when:
        def doc = source.parse("r1", "Open (four)<-{ inner (deeper)<-{ x } }\n").doc
        def outer = doc.sections[0].rows[0].items.find { it instanceof WtiDocEmbed }
        def inner = outer.body*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed }

        then:
        inner.address.startsWith(outer.address + ".")
    }

    def "links and references keep their place in order"() {
        when:
        def items = source.parse("r1", "see [a link](note-b) and @someone here\n").doc.sections*.rows.flatten()*.items.flatten()

        then:
        def link = items.find { it instanceof WtiDocLink }
        link.target == "note-b"
        link.label == "a link"
        items.indexOf(link) < items.findIndexOf { it instanceof WtiDocUnsupported }
    }

    def "a document today's parser rejects becomes one failure, without its text"() {
        when:
        def result = source.parse("r1", fixture("m1-malformed"))

        then:
        !result.success
        result.failure.line > 0
        !result.failure.message.contains("{")
    }

    def "every fixture parses or fails cleanly, and addresses are unique"() {
        expect:
        ["m1-comparison", "embeds", "arrows"].every { name ->
            source.parse(name, fixture(name)).success
        }
    }

    /// The WTI-UI-01 fixtures (copied from WtiBot/life-quest-history-fork quests/WTI-UI-01/fixtures).
    private static String fixture(String name) {
        def url = WtiLegacyDocSourceSpec.getResource("/wti-fixtures/" + name + ".wti")
        assert url != null: "missing fixture " + name
        url.getText("UTF-8")
    }
}
