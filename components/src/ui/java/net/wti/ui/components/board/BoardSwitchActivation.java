package net.wti.ui.components.board;

/// Outcome of attempting to activate one entry in {@link BoardSwitchState}.
final class BoardSwitchActivation {

    enum Kind {
        NONE,
        DISMISS_ONLY,
        SELECT_BOARD,
        UNCONFIGURED_ACTION
    }

    private static final BoardSwitchActivation NONE =
            new BoardSwitchActivation(Kind.NONE, null);
    private static final BoardSwitchActivation DISMISS_ONLY =
            new BoardSwitchActivation(Kind.DISMISS_ONLY, null);

    private final Kind kind;
    private final String boardId;

    private BoardSwitchActivation(final Kind kind, final String boardId) {
        this.kind = kind;
        this.boardId = boardId;
    }

    static BoardSwitchActivation none() {
        return NONE;
    }

    static BoardSwitchActivation dismissOnly() {
        return DISMISS_ONLY;
    }

    static BoardSwitchActivation selectBoard(final String boardId) {
        return new BoardSwitchActivation(Kind.SELECT_BOARD, boardId);
    }

    static BoardSwitchActivation unconfiguredAction(final String boardId) {
        return new BoardSwitchActivation(Kind.UNCONFIGURED_ACTION, boardId);
    }

    Kind getKind() {
        return kind;
    }

    String getBoardId() {
        return boardId;
    }

    boolean shouldCloseChooser() {
        return kind != Kind.NONE;
    }
}
