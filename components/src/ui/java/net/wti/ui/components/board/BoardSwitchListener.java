package net.wti.ui.components.board;

/// Intent-level callbacks emitted by a board switcher component.
///
/// The switcher never mutates its active board optimistically; hosts should
/// apply an updated {@link BoardSwitchSnapshot} after accepting a selection.
public interface BoardSwitchListener {

    /// Emitted once when the user chooses a configured entry whose stable ID
    /// differs from the current active board ID.
    void onBoardSelected(String boardId);

    /// Emitted once when the user activates an unconfigured entry.
    void onUnconfiguredAction(String boardId);

    /// Optional notification emitted whenever the chooser opens or closes.
    default void onChooserOpenChanged(final boolean open) {
        // Optional callback for hosts that coordinate layout or focus.
    }

    /// No-op listener used when a caller supplies {@code null}.
    BoardSwitchListener NONE = new BoardSwitchListener() {
        @Override
        public void onBoardSelected(final String boardId) {
            // No-op.
        }

        @Override
        public void onUnconfiguredAction(final String boardId) {
            // No-op.
        }
    };
}
