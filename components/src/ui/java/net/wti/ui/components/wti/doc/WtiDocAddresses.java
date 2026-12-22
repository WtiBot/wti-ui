package net.wti.ui.components.wti.doc;

import java.util.Set;

/// Package-private helper that enforces one unique address per node in a document.
final class WtiDocAddresses {

    private WtiDocAddresses() {
    }

    static void claim(Set<String> seen, String address) {
        if (!seen.add(address)) {
            throw new IllegalArgumentException("Two document nodes share the address " + address);
        }
    }
}
