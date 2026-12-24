package net.wti.ui.components.wti.doc;

/// Something that sits inside a row: a text piece, code, a link, an embed, or an unsupported
/// node. Pieces from different parser nodes are never merged, so each keeps its own origin.
public abstract class WtiDocInline extends WtiDocNode {

    protected WtiDocInline(String address) {
        super(address);
    }
}
