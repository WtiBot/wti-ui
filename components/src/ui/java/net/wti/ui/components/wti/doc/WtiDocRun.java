package net.wti.ui.components.wti.doc;

/// @deprecated Use {@link WtiDocPiece}. This constructor keeps separately built document
/// sources loadable while they move to the new name.
@Deprecated
public final class WtiDocRun extends WtiDocPiece {

    public WtiDocRun(String address, String text, int format) {
        super(address, text, format);
    }
}
