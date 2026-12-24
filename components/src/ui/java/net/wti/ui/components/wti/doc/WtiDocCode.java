package net.wti.ui.components.wti.doc;

/// Inline code, drawn in the code style, text unchanged.
public final class WtiDocCode extends WtiDocInline {

    private final String code;

    public WtiDocCode(String address, String code) {
        super(address);
        this.code = code == null ? "" : code;
    }

    public String getCode() {
        return code;
    }
}
