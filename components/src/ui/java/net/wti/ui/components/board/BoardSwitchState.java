package net.wti.ui.components.board;

import java.util.List;

/// Pure deterministic UI state for the board switcher.
///
/// Tracks only the host-provided snapshot, open/closed chooser visibility,
/// disabled status, and keyboard highlight. Never mutates {@code currentBoardId}
/// in response to user actions.
final class BoardSwitchState {

    private BoardSwitchSnapshot snapshot = BoardSwitchSnapshot.empty();
    private boolean chooserOpen;
    private boolean disabled;
    private String highlightedBoardId;

    /// Replaces the host-authoritative snapshot and reconciles any active highlight.
    void setSnapshot(final BoardSwitchSnapshot snapshot) {
        if (snapshot == null) {
            throw new IllegalArgumentException("snapshot must not be null");
        }
        this.snapshot = snapshot;
        if (chooserOpen) {
            reconcileHighlight();
        }
    }

    BoardSwitchSnapshot getSnapshot() {
        return snapshot;
    }

    List<BoardSwitchItem> getItems() {
        return snapshot.getItems();
    }

    String getCurrentBoardId() {
        return snapshot.getCurrentBoardId();
    }

    BoardSwitchItem getCurrentItem() {
        return snapshot.getCurrentItem();
    }

    /// Updates disabled status. Returns {@code true} if disabling closed an open chooser.
    boolean setDisabled(final boolean disabled) {
        this.disabled = disabled;
        if (disabled && chooserOpen) {
            chooserOpen = false;
            highlightedBoardId = null;
            return true;
        }
        return false;
    }

    boolean isDisabled() {
        return disabled;
    }

    /// Opens the chooser and initializes highlight to the current entry (or first entry).
    boolean openChooser() {
        if (disabled || chooserOpen) {
            return false;
        }
        chooserOpen = true;
        highlightedBoardId = initialHighlightId();
        return true;
    }

    /// Closes the chooser and clears keyboard highlight.
    boolean closeChooser() {
        if (!chooserOpen) {
            return false;
        }
        chooserOpen = false;
        highlightedBoardId = null;
        return true;
    }

    /// Toggles the chooser open or closed.
    boolean toggleChooser() {
        if (chooserOpen) {
            return closeChooser();
        }
        return openChooser();
    }

    boolean isChooserOpen() {
        return chooserOpen;
    }

    String getHighlightedBoardId() {
        return highlightedBoardId;
    }

    /// Updates keyboard highlight to an existing entry while the chooser is open.
    boolean setHighlightedBoardId(final String boardId) {
        if (!chooserOpen || boardId == null || !snapshot.containsId(boardId)) {
            return false;
        }
        highlightedBoardId = boardId;
        return true;
    }

    /// Moves highlight by {@code delta} with wrap-around across all snapshot items.
    String moveHighlight(final int delta) {
        final List<BoardSwitchItem> items = snapshot.getItems();
        if (!chooserOpen || items.isEmpty()) {
            return null;
        }
        final int currentIndex = indexOf(items, highlightedBoardId);
        final int nextIndex;
        if (currentIndex < 0) {
            nextIndex = delta >= 0 ? 0 : items.size() - 1;
        } else {
            nextIndex = Math.floorMod(currentIndex + delta, items.size());
        }
        highlightedBoardId = items.get(nextIndex).getId();
        return highlightedBoardId;
    }

    /// Moves highlight to the first entry when open and non-empty.
    String highlightFirst() {
        final List<BoardSwitchItem> items = snapshot.getItems();
        if (!chooserOpen || items.isEmpty()) {
            return null;
        }
        highlightedBoardId = items.get(0).getId();
        return highlightedBoardId;
    }

    /// Moves highlight to the last entry when open and non-empty.
    String highlightLast() {
        final List<BoardSwitchItem> items = snapshot.getItems();
        if (!chooserOpen || items.isEmpty()) {
            return null;
        }
        highlightedBoardId = items.get(items.size() - 1).getId();
        return highlightedBoardId;
    }

    /// Resolves activating an entry by stable ID and closes the chooser when open.
    BoardSwitchActivation activateItem(final String boardId) {
        if (disabled || !chooserOpen || boardId == null) {
            return BoardSwitchActivation.none();
        }
        final BoardSwitchItem item = snapshot.findById(boardId);
        chooserOpen = false;
        highlightedBoardId = null;
        if (item == null) {
            return BoardSwitchActivation.dismissOnly();
        }
        if (!item.isConfigured()) {
            return BoardSwitchActivation.unconfiguredAction(item.getId());
        }
        if (item.getId().equals(snapshot.getCurrentBoardId())) {
            return BoardSwitchActivation.dismissOnly();
        }
        return BoardSwitchActivation.selectBoard(item.getId());
    }

    /// Retains the current highlight if still present; otherwise selects current or first.
    private void reconcileHighlight() {
        if (highlightedBoardId != null && snapshot.containsId(highlightedBoardId)) {
            return;
        }
        highlightedBoardId = initialHighlightId();
    }

    private String initialHighlightId() {
        final BoardSwitchItem current = snapshot.getCurrentItem();
        if (current != null) {
            return current.getId();
        }
        final List<BoardSwitchItem> items = snapshot.getItems();
        if (!items.isEmpty()) {
            return items.get(0).getId();
        }
        return null;
    }

    private static int indexOf(final List<BoardSwitchItem> items, final String boardId) {
        if (boardId == null) {
            return -1;
        }
        for (int i = 0; i < items.size(); i++) {
            if (boardId.equals(items.get(i).getId())) {
                return i;
            }
        }
        return -1;
    }
}
