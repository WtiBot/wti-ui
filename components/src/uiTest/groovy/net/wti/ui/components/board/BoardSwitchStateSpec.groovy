package net.wti.ui.components.board

import spock.lang.Specification
import spock.lang.Unroll

class BoardSwitchStateSpec extends Specification {

    def "item validates required fields and normalizes optional blank fields"() {
        given:
        def item = BoardSwitchItem.builder("harbor", "North Harbor")
                .iconKey("   ")
                .iconGlyph("")
                .subtitle("  ")
                .actionLabel("   ")
                .configured(true)
                .build()

        expect:
        item.id == "harbor"
        item.name == "North Harbor"
        item.iconKey == null
        item.iconGlyph == null
        item.subtitle == null
        item.actionLabel == null
        item.configured
        item.resolvedIconBadge() == "N"
    }

    def "item uses explicit glyph when provided and uppercases first non-whitespace char otherwise"() {
        expect:
        BoardSwitchItem.builder("orchard", "  west orchard")
                .build()
                .resolvedIconBadge() == "W"

        BoardSwitchItem.builder("studio", "East Studio")
                .iconGlyph("ES")
                .build()
                .resolvedIconBadge() == "ES"
    }

    @Unroll
    def "item rejects invalid id=#id or name=#name"() {
        when:
        BoardSwitchItem.configured(id, name, null)

        then:
        thrown(IllegalArgumentException)

        where:
        id       | name
        null     | "North Harbor"
        ""       | "North Harbor"
        "   "    | "North Harbor"
        "harbor" | null
        "harbor" | ""
        "harbor" | "   "
    }

    def "snapshot preserves caller order, rejects duplicates and nulls, and tolerates unknown current id"() {
        given:
        def first = BoardSwitchItem.configured("harbor", "North Harbor", "icon-harbor")
        def second = BoardSwitchItem.configured("orchard", "West Orchard", "icon-orchard")
        def third = BoardSwitchItem.unconfigured("studio", "East Studio", "icon-studio", "Set up")

        when:
        def snapshot = BoardSwitchSnapshot.of([first, second, third], "orchard")

        then:
        snapshot.size() == 3
        !snapshot.empty
        snapshot.items*.id == ["harbor", "orchard", "studio"]
        snapshot.currentBoardId == "orchard"
        snapshot.currentItem == second
        snapshot.findById("studio") == third
        snapshot.findById("missing") == null
        snapshot.containsId("harbor")
        !snapshot.containsId("missing")

        when:
        snapshot.items.add(first)

        then:
        thrown(UnsupportedOperationException)

        when:
        def unknownCurrent = BoardSwitchSnapshot.of([first], "unknown")

        then:
        unknownCurrent.currentBoardId == "unknown"
        unknownCurrent.currentItem == null

        when:
        BoardSwitchSnapshot.of([first, BoardSwitchItem.configured("harbor", "Duplicate", null)], null)

        then:
        thrown(IllegalArgumentException)

        when:
        BoardSwitchSnapshot.of([first, null], null)

        then:
        thrown(IllegalArgumentException)

        when:
        BoardSwitchSnapshot.of(null, null)

        then:
        thrown(IllegalArgumentException)
    }

    def "state opens on current item, wraps highlight, and reconciles live snapshot changes"() {
        given:
        def state = new BoardSwitchState()
        state.setSnapshot(sampleSnapshot("orchard"))

        expect:
        !state.chooserOpen
        state.highlightedBoardId == null

        when:
        assert state.openChooser()

        then:
        state.chooserOpen
        state.highlightedBoardId == "orchard"
        !state.openChooser()

        when:
        state.moveHighlight(1)

        then:
        state.highlightedBoardId == "studio"

        when:
        state.moveHighlight(1)

        then:
        state.highlightedBoardId == "harbor"

        when:
        state.moveHighlight(-1)

        then:
        state.highlightedBoardId == "studio"

        when:
        state.highlightFirst()

        then:
        state.highlightedBoardId == "harbor"

        when:
        state.highlightLast()

        then:
        state.highlightedBoardId == "studio"

        when: "current highlight remains in new snapshot"
        state.setSnapshot(sampleSnapshot("harbor"))

        then:
        state.highlightedBoardId == "studio"

        when: "current highlight is removed from new snapshot"
        state.setSnapshot(BoardSwitchSnapshot.of([
                BoardSwitchItem.configured("meadow", "South Meadow", null),
                BoardSwitchItem.configured("observatory", "High Observatory", null)
        ], "observatory"))

        then:
        state.highlightedBoardId == "observatory"

        when: "snapshot becomes empty while open"
        state.setSnapshot(BoardSwitchSnapshot.empty())

        then:
        state.highlightedBoardId == null
        state.moveHighlight(1) == null
        state.closeChooser()
        !state.closeChooser()
    }

    def "disabling closes an open chooser and blocks reopening until re-enabled"() {
        given:
        def state = new BoardSwitchState()
        state.setSnapshot(sampleSnapshot("harbor"))
        state.openChooser()

        when:
        boolean closed = state.setDisabled(true)

        then:
        closed
        state.disabled
        !state.chooserOpen
        state.highlightedBoardId == null
        !state.openChooser()
        !state.toggleChooser()
        state.activateItem("orchard").kind == BoardSwitchActivation.Kind.NONE

        when:
        boolean closedAgain = state.setDisabled(false)

        then:
        !closedAgain
        !state.disabled
        state.toggleChooser()
        state.chooserOpen
    }

    def "activating items returns exact intent outcome without mutating current board id"() {
        given:
        def state = new BoardSwitchState()
        state.setSnapshot(sampleSnapshot("harbor"))

        expect: "activating while closed is a no-op"
        state.activateItem("orchard").kind == BoardSwitchActivation.Kind.NONE

        when: "choosing a different configured item"
        state.openChooser()
        def switchResult = state.activateItem("orchard")

        then:
        switchResult.kind == BoardSwitchActivation.Kind.SELECT_BOARD
        switchResult.boardId == "orchard"
        switchResult.shouldCloseChooser()
        !state.chooserOpen
        state.currentBoardId == "harbor"

        when: "choosing the already-current configured item"
        state.openChooser()
        def sameResult = state.activateItem("harbor")

        then:
        sameResult.kind == BoardSwitchActivation.Kind.DISMISS_ONLY
        sameResult.boardId == null
        sameResult.shouldCloseChooser()
        !state.chooserOpen
        state.currentBoardId == "harbor"

        when: "choosing an unconfigured item"
        state.openChooser()
        def setupResult = state.activateItem("studio")

        then:
        setupResult.kind == BoardSwitchActivation.Kind.UNCONFIGURED_ACTION
        setupResult.boardId == "studio"
        setupResult.shouldCloseChooser()
        !state.chooserOpen
        state.currentBoardId == "harbor"

        when: "activating an unknown id while open"
        state.openChooser()
        def missingResult = state.activateItem("missing")

        then:
        missingResult.kind == BoardSwitchActivation.Kind.DISMISS_ONLY
        !state.chooserOpen
    }

    private static BoardSwitchSnapshot sampleSnapshot(String currentId) {
        BoardSwitchSnapshot.of([
                BoardSwitchItem.configured("harbor", "North Harbor", "icon-harbor"),
                BoardSwitchItem.configured("orchard", "West Orchard", "icon-orchard"),
                BoardSwitchItem.unconfigured("studio", "East Studio", "icon-studio", "Set up")
        ], currentId)
    }
}
