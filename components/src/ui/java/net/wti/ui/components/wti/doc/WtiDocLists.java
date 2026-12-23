package net.wti.ui.components.wti.doc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Package-private helper: defensive, unmodifiable copies for the immutable document types.
final class WtiDocLists {

    private WtiDocLists() {
    }

    /// Only the immediate body. A child note has its own pieces and may still be closed.
    static List<WtiDocPiece> pieces(List<WtiDocSection> sections) {
        final List<WtiDocPiece> pieces = new ArrayList<>();
        for (WtiDocSection section : sections) {
            for (WtiDocRow row : section.getRows()) {
                row.collectPieces(pieces);
            }
        }
        return Collections.unmodifiableList(pieces);
    }

    static <T> List<T> freeze(List<T> items) {
        if (items == null || items.isEmpty()) {
            return Collections.emptyList();
        }
        for (T item : items) {
            if (item == null) {
                throw new IllegalArgumentException("Document lists may not hold null");
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(items));
    }
}
