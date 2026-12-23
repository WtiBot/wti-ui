package net.wti.ui.components.wti.doc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

/// One row of a section: inline items in source order, optionally a bullet.
public final class WtiDocRow extends WtiDocNode {

    private final List<WtiDocInline> items;
    private final int bulletLevel;

    /// @param bulletLevel 0 for a plain row, 1 or more for a bullet at that nesting level
    public WtiDocRow(String address, List<WtiDocInline> items, int bulletLevel) {
        super(address);
        this.items = WtiDocLists.freeze(items);
        this.bulletLevel = Math.max(0, bulletLevel);
    }

    /// @return the inline items, in source order; unmodifiable
    public List<WtiDocInline> getItems() {
        return items;
    }

    /// Styled text in this row, in source order. Links, code and nested bodies stay in
    /// {@link #getItems()}. Each returned piece is the original item, with the same address.
    public List<WtiDocPiece> pieces() {
        final List<WtiDocPiece> pieces = new ArrayList<>();
        collectPieces(pieces);
        return Collections.unmodifiableList(pieces);
    }

    void collectPieces(List<WtiDocPiece> pieces) {
        for (WtiDocInline item : items) {
            if (item instanceof WtiDocPiece) {
                pieces.add((WtiDocPiece) item);
            }
        }
    }

    /// @return 0 for a plain row, or the bullet's nesting level
    public int getBulletLevel() {
        return bulletLevel;
    }

    void collectAddresses(Set<String> seen) {
        WtiDocAddresses.claim(seen, getAddress());
        for (WtiDocInline item : items) {
            WtiDocAddresses.claim(seen, item.getAddress());
            if (item instanceof WtiDocEmbed) {
                for (WtiDocSection section : ((WtiDocEmbed) item).getBody()) {
                    section.collectAddresses(seen);
                }
            }
        }
    }
}
