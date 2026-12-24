package net.wti.ui.components.wti.doc;

/// Why a document could not be projected. It never carries the source text, so a failure can
/// be logged or shown without leaking the note's content.
public final class WtiDocFailure {

    private final String message;
    private final int line;
    private final int column;

    /// @param line   1-based line of the problem, or 0 when unknown
    /// @param column 1-based column of the problem, or 0 when unknown
    public WtiDocFailure(String message, int line, int column) {
        this.message = message == null ? "" : message;
        this.line = line;
        this.column = column;
    }

    public String getMessage() {
        return message;
    }

    public int getLine() {
        return line;
    }

    public int getColumn() {
        return column;
    }
}
