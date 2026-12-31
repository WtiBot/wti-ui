package net.wti.ui.components.board;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/// Immutable ordered snapshot of available boards and the active board ID.
///
/// Hosts push complete snapshots into the switcher. Item order always matches
/// caller iteration order, and duplicate stable IDs are rejected explicitly.
public final class BoardSwitchSnapshot {

    private static final BoardSwitchSnapshot EMPTY =
            new BoardSwitchSnapshot(Collections.<BoardSwitchItem>emptyList(), null);

    private final List<BoardSwitchItem> items;
    private final Map<String, BoardSwitchItem> itemsById;
    private final String currentBoardId;

    private BoardSwitchSnapshot(
            final List<BoardSwitchItem> orderedItems,
            final String currentBoardId
    ) {
        final Map<String, BoardSwitchItem> map = new LinkedHashMap<String, BoardSwitchItem>();
        final List<BoardSwitchItem> copy = new ArrayList<BoardSwitchItem>(orderedItems.size());
        for (final BoardSwitchItem item : orderedItems) {
            if (item == null) {
                throw new IllegalArgumentException("items must not contain null");
            }
            if (map.containsKey(item.getId())) {
                throw new IllegalArgumentException("Duplicate board id: " + item.getId());
            }
            map.put(item.getId(), item);
            copy.add(item);
        }
        this.items = Collections.unmodifiableList(copy);
        this.itemsById = Collections.unmodifiableMap(map);
        this.currentBoardId = normalizeOptional(currentBoardId);
    }

    /// Returns an empty snapshot with no active board.
    public static BoardSwitchSnapshot empty() {
        return EMPTY;
    }

    /// Creates a validated immutable snapshot preserving caller iteration order.
    public static BoardSwitchSnapshot of(
            final Iterable<BoardSwitchItem> items,
            final String currentBoardId
    ) {
        if (items == null) {
            throw new IllegalArgumentException("items must not be null");
        }
        final List<BoardSwitchItem> collected = new ArrayList<BoardSwitchItem>();
        for (final BoardSwitchItem item : items) {
            collected.add(item);
        }
        return new BoardSwitchSnapshot(collected, currentBoardId);
    }

    /// Returns an unmodifiable list of entries in caller order.
    public List<BoardSwitchItem> getItems() {
        return items;
    }

    /// Returns the host-authoritative active board ID, or {@code null}.
    public String getCurrentBoardId() {
        return currentBoardId;
    }

    /// Returns the active entry matching {@link #getCurrentBoardId()}, or {@code null}
    /// if no current ID is set or the ID is not present in this snapshot.
    public BoardSwitchItem getCurrentItem() {
        if (currentBoardId == null) {
            return null;
        }
        return itemsById.get(currentBoardId);
    }

    /// Looks up an entry by stable ID, returning {@code null} if absent.
    public BoardSwitchItem findById(final String boardId) {
        if (boardId == null) {
            return null;
        }
        return itemsById.get(boardId);
    }

    /// Returns {@code true} if an entry with the given stable ID exists.
    public boolean containsId(final String boardId) {
        return boardId != null && itemsById.containsKey(boardId);
    }

    /// Returns {@code true} when this snapshot contains no entries.
    public boolean isEmpty() {
        return items.isEmpty();
    }

    /// Returns the number of entries in this snapshot.
    public int size() {
        return items.size();
    }

    private static String normalizeOptional(final String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value;
    }

    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof BoardSwitchSnapshot)) {
            return false;
        }
        final BoardSwitchSnapshot that = (BoardSwitchSnapshot) other;
        return Objects.equals(currentBoardId, that.currentBoardId)
                && items.equals(that.items);
    }

    @Override
    public int hashCode() {
        return Objects.hash(items, currentBoardId);
    }

    @Override
    public String toString() {
        return "BoardSwitchSnapshot{currentBoardId='" + currentBoardId
                + "', size=" + items.size() + "}";
    }
}
