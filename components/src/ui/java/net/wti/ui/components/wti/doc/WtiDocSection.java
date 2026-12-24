package net.wti.ui.components.wti.doc;

import java.util.Collections;
import java.util.List;
import java.util.Set;

/// A section of a document or of an embed's body: rows in source order.
///
/// A section that starts with an embed before any text gets a row holding just that embed,
/// so the embed is never dropped (the legacy builder dropped it).
public final class WtiDocSection extends WtiDocNode {

    private final List<WtiDocRow> rows;

    public WtiDocSection(String address, List<WtiDocRow> rows) {
        super(address);
        this.rows = WtiDocLists.freeze(rows);
    }

    /// @return the rows, in source order; unmodifiable
    public List<WtiDocRow> getRows() {
        return rows;
    }

    /// Styled text across the immediate rows. Nested embeds have their own pieces.
    public List<WtiDocPiece> pieces() {
        return WtiDocLists.pieces(Collections.singletonList(this));
    }

    void collectAddresses(Set<String> seen) {
        WtiDocAddresses.claim(seen, getAddress());
        for (WtiDocRow row : rows) {
            row.collectAddresses(seen);
        }
    }
}
