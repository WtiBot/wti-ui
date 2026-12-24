package net.wti.ui.components.wti.doc;

/// A node the parser recognized but this milestone doesn't draw. It keeps its place in
/// order and shows as a faint marker with its text, so nothing silently disappears.
public final class WtiDocUnsupported extends WtiDocInline {

    private final String kind;
    private final String text;

    /// @param kind a short name for the node kind, such as `command` or `reference`
    /// @param text the node's own text, as best the adapter can give it
    public WtiDocUnsupported(String address, String kind, String text) {
        super(address);
        this.kind = kind == null ? "unknown" : kind;
        this.text = text == null ? "" : text;
    }

    public String getKind() {
        return kind;
    }

    public String getText() {
        return text;
    }
}
