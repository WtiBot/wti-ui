package net.wti.ui.components.wti.doc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Package-private helper: defensive, unmodifiable copies for the immutable document types.
final class WtiDocLists {

    private WtiDocLists() {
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
