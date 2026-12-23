package net.wti.ui.components.wti.doc;

/// Text with one set of format flags. A piece can be one word, several words or a lone comma.
/// Each piece retains its own address and exact whitespace, even next to an identical piece.
public class WtiDocPiece extends WtiDocInline {

    private final String text;
    private final int format;

    /// @param format {@link WtiDocFormat} flags
    public WtiDocPiece(String address, String text, int format) {
        super(address);
        this.text = text == null ? "" : text;
        this.format = format;
    }

    public final String getText() {
        return text;
    }

    /// @return {@link WtiDocFormat} flags
    public final int getFormat() {
        return format;
    }
}
