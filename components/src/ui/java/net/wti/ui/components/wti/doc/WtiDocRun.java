package net.wti.ui.components.wti.doc;

/// A run of text with one set of format flags. Whitespace is kept exactly as the parser gave
/// it; it is never collapsed across runs.
public final class WtiDocRun extends WtiDocInline {

    private final String text;
    private final int format;

    /// @param format {@link WtiDocFormat} flags
    public WtiDocRun(String address, String text, int format) {
        super(address);
        this.text = text == null ? "" : text;
        this.format = format;
    }

    public String getText() {
        return text;
    }

    /// @return {@link WtiDocFormat} flags
    public int getFormat() {
        return format;
    }
}
