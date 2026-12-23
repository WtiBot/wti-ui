package net.wti.ui.components.wti.doc;

/// A link. The view never follows it itself: it tells its listener, and the host decides
/// whether to open another document or an outside address.
public final class WtiDocLink extends WtiDocInline {

    private final String target;
    private final String label;
    private final boolean external;

    /// @param target the link's identifier or address as written
    /// @param label  the words to show; the target when the source gives none
    /// @param external true when the target is an outside address
    public WtiDocLink(String address, String target, String label, boolean external) {
        super(address);
        this.target = target == null ? "" : target;
        this.label = label == null || label.isEmpty() ? this.target : label;
        this.external = external;
    }

    public String getTarget() {
        return target;
    }

    public String getLabel() {
        return label;
    }

    public boolean isExternal() {
        return external;
    }
}
