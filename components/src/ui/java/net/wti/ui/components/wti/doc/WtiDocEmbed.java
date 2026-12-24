package net.wti.ui.components.wti.doc;

import java.util.List;

/// An embed: a label that opens a body.
///
/// The four forms (WTI-UI-01.4): `[x]->{}` separate and large (opens a page), `[x]<-{}`
/// separate and small (opens a peek), `(x)->{}` inline and large (opens at the end of its
/// section), `(x)<-{}` inline and small (opens right under its row).
public final class WtiDocEmbed extends WtiDocInline {

    private final String label;
    private final boolean inline;
    private final boolean small;
    private final List<WtiDocSection> body;

    public WtiDocEmbed(String address, String label, boolean inline, boolean small, List<WtiDocSection> body) {
        super(address);
        this.label = label == null ? "" : label;
        this.inline = inline;
        this.small = small;
        this.body = WtiDocLists.freeze(body);
    }

    public String getLabel() {
        return label;
    }

    /// Styled text across the immediate rows in source order. Nested embeds are separate.
    public List<WtiDocPiece> pieces() {
        return WtiDocLists.pieces(body);
    }

    /// @return true for `(x)` embeds that open in the page, false for `[x]` that open apart
    public boolean isInline() {
        return inline;
    }

    /// @return true for `<-` embeds (small), false for `->` (large)
    public boolean isSmall() {
        return small;
    }

    /// @return the body's sections; empty for an empty embed
    public List<WtiDocSection> getBody() {
        return body;
    }
}
