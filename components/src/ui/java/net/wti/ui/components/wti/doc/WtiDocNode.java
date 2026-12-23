package net.wti.ui.components.wti.doc;

/// The base of every node in a projected wti-lang document (WTI-UI-01.1 step 2).
///
/// Each node carries exactly one origin: its address in this document revision, a dotted
/// path of child positions in the parser's tree (for example `0.2.1`, or `0.2.1.body` for an
/// embed's body). The address is unique within one {@link WtiDoc} and is what view state keys
/// on, so two embeds with the same text stay separate.
///
/// The types in this package are plain Java 8 with no toolkit or parser imports, so any
/// parser can fill them through a {@link WtiDocSource} and any view can draw them.
public abstract class WtiDocNode {

    private final String address;

    /// @param address this node's unique address in its document revision; never null
    protected WtiDocNode(String address) {
        if (address == null || address.isEmpty()) {
            throw new IllegalArgumentException("Every document node needs an address");
        }
        this.address = address;
    }

    /// @return this node's unique address in its document revision
    public final String getAddress() {
        return address;
    }
}
