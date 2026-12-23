package net.wti.ui.components.wti

import net.wti.ui.components.wti.doc.WtiDocPath
import spock.lang.Specification

/// WTI-UI-02 doc-path: label paths, option A from history #41, with the option-D slot reserved.
class WtiDocPathSpec extends Specification {

    static class Item {
        String label
        List<Item> children = []
        Item(String label, Item... children) { this.label = label; this.children = children as List }
        String toString() { label }
    }

    static final WtiDocPath.Tree<Item> TREE = new WtiDocPath.Tree<Item>() {
        String label(Item node) { node.label }
        List<Item> children(Item node) { node.children }
    }

    def friday = new Item("Friday")
    def firstOpen = new Item("Open")
    def secondOpen = new Item("Open")
    def blank = new Item("")
    def slashed = new Item("50% / half")
    def root = new Item("doc1",
        new Item("Packing list", friday, new Item("Monday")),
        new Item("Objections", firstOpen, secondOpen),
        blank,
        slashed)

    def "the examples from #41 are written as James chose"() {
        expect:
        WtiDocPath.of("doc1", root, friday, TREE).toString() == "doc1/Packing%20list/Friday"
        WtiDocPath.of("doc1", root, firstOpen, TREE).toString() == "doc1/Objections/Open~1"
        WtiDocPath.of("doc1", root, secondOpen, TREE).toString() == "doc1/Objections/Open~2"
        WtiDocPath.of("doc1", root, root, TREE).toString() == "doc1"
    }

    def "an empty label always gets a number"() {
        expect:
        WtiDocPath.of("doc1", root, blank, TREE).toString() == "doc1/~1"
        WtiDocPath.parse("doc1/~1").resolve("doc1", root, TREE).is(blank)
    }

    def "slash, percent and tilde inside a label are encoded and come back"() {
        given:
        def path = WtiDocPath.of("doc1", root, slashed, TREE)

        expect:
        path.toString() == "doc1/50%25%20%2F%20half"
        WtiDocPath.parse(path.toString()).resolve("doc1", root, TREE).is(slashed)
        WtiDocPath.encode("Open~2") == "Open%7E2"
        WtiDocPath.decode(WtiDocPath.encode("café — “ok”")) == "café — “ok”"
    }

    def "every written path reads back to the same item"() {
        expect:
        [friday, firstOpen, secondOpen, blank, slashed].every { item ->
            WtiDocPath.parse(WtiDocPath.of("doc1", root, item, TREE).toString()).resolve("doc1", root, TREE).is(item)
        }
    }

    def "a lookup that matches two items fails instead of guessing"() {
        when:
        WtiDocPath.parse("doc1/Objections/Open").resolve("doc1", root, TREE)

        then:
        def e = thrown(IllegalArgumentException)
        e.message.contains("2 items share the label")
    }

    def "a missing item or a number past the last twin fails"() {
        when:
        WtiDocPath.parse(text).resolve("doc1", root, TREE)

        then:
        thrown(IllegalArgumentException)

        where:
        text << ["doc1/Packing%20list/Sunday", "doc1/Objections/Open~3", "doc1/Nope"]
    }

    def "a unique label also accepts ~1, but is written without it"() {
        expect:
        WtiDocPath.parse("doc1/Packing%20list/Friday~1").resolve("doc1", root, TREE).is(friday)
        WtiDocPath.of("doc1", root, friday, TREE).toString() == "doc1/Packing%20list/Friday"
    }

    def "malformed text is rejected"() {
        when:
        WtiDocPath.parse(text)

        then:
        thrown(IllegalArgumentException)

        where:
        text << ["", "/a", "doc1//a", "doc1/a~", "doc1/a~0", "doc1/a~x", "doc1/a%2", "doc1/a%zz", "doc1/%FF"]
    }

    def "siblings get numbers only when their labels repeat"() {
        expect:
        WtiDocPath.stepsFor(["A", "B", "A", "", ""])*.toString() == ["A~1", "B", "A~2", "~1", "~2"]
    }

    def "the option-D id is reserved but never written"() {
        given:
        def path = WtiDocPath.parse("doc1/Objections/Open~2").withCitedId("c7")

        expect:
        path.citedId == "c7"
        path.toString() == "doc1/Objections/Open~2"
        path == WtiDocPath.parse("doc1/Objections/Open~2")
    }

    def "a path for another document is refused before any lookup"() {
        given:
        def otherFriday = new Item("Friday")
        def rootB = new Item("B", otherFriday)

        when:
        WtiDocPath.parse(text).resolve("B", rootB, TREE)

        then:
        def e = thrown(IllegalArgumentException)
        e.message.contains("not B")

        where:
        text << ["A", "A/Friday"]
    }

    def "the largest step number round-trips and the next one is refused everywhere"() {
        given:
        def step = new WtiDocPath.Step("Open", WtiDocPath.MAX_ORDINAL)
        def path = new WtiDocPath("doc1", [step])

        expect:
        WtiDocPath.parse(path.toString()) == path

        when:
        new WtiDocPath.Step("Open", WtiDocPath.MAX_ORDINAL + 1)
        then:
        thrown(IllegalArgumentException)

        when:
        WtiDocPath.parse("doc1/Open~1000000000")
        then:
        thrown(IllegalArgumentException)
    }

    def "an unpaired surrogate is refused, and real supplementary characters round-trip"() {
        when:
        WtiDocPath.encode("a\uD83D")
        then:
        thrown(IllegalArgumentException)

        when:
        new WtiDocPath.Step("\uDE00b", 0)
        then:
        thrown(IllegalArgumentException)

        when:
        new WtiDocPath("\uD83Dkey", [])
        then:
        thrown(IllegalArgumentException)

        expect:
        WtiDocPath.decode(WtiDocPath.encode("tomb \uD83E\uDEA6 ?")) == "tomb \uD83E\uDEA6 ?"
        WtiDocPath.encode("\uD83E\uDEA6") != WtiDocPath.encode("?")
    }
}
