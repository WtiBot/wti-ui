package net.wti.ui.components.wti.state;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/// What is open in one document view (WTI-UI-01.1 step 4, first part): the inline embeds
/// that are expanded, keyed by their node address, for one document revision.
///
/// Plain data with no toolkit types, so a host can save it and restore it. Addresses are
/// hierarchical: everything inside an embed's body has an address that starts with the
/// embed's own address and a dot, so closing an embed closes everything opened inside it.
public final class WtiDocViewState {

    private final Set<String> open = new LinkedHashSet<>();
    private String revision;

    /// @param revision the document revision this state belongs to
    public WtiDocViewState(String revision) {
        this.revision = revision == null ? "" : revision;
    }

    /// @return the revision this state belongs to
    public String getRevision() {
        return revision;
    }

    /// Moves this state to another revision. A state saved for one revision says nothing
    /// reliable about another (the addresses may point elsewhere), so it starts empty.
    ///
    /// @return true when the revision changed and the state was cleared
    public boolean resetFor(String newRevision) {
        final String next = newRevision == null ? "" : newRevision;
        if (next.equals(revision)) {
            return false;
        }
        revision = next;
        open.clear();
        return true;
    }

    /// @return true when the embed at this address is expanded
    public boolean isOpen(String address) {
        return open.contains(address);
    }

    /// Opens the embed if closed, or closes it (and everything inside it) if open.
    ///
    /// @return true when the embed is open afterwards
    public boolean toggle(String address) {
        if (open.contains(address)) {
            close(address);
            return false;
        }
        open.add(address);
        return true;
    }

    /// Opens the embed at this address.
    public void open(String address) {
        open.add(address);
    }

    /// Closes the embed at this address and every embed opened inside its body.
    public void close(String address) {
        open.remove(address);
        final String prefix = address + ".";
        final List<String> inside = new ArrayList<>();
        for (String a : open) {
            if (a.startsWith(prefix)) {
                inside.add(a);
            }
        }
        open.removeAll(inside);
    }

    /// @return true when any embed inside the body of the embed at this address is open
    public boolean hasOpenInside(String address) {
        final String prefix = address + ".";
        for (String a : open) {
            if (a.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /// @return the open addresses, in the order they were opened; unmodifiable copy
    public List<String> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(open));
    }

    /// Restores a snapshot taken by {@link #snapshot()}, only if it was taken for this
    /// state's revision (WTI-UI-01.4 X.2: a changed document opens at the top).
    ///
    /// @return true when the snapshot was applied
    public boolean restore(String snapshotRevision, List<String> addresses) {
        if (snapshotRevision == null || !snapshotRevision.equals(revision) || addresses == null) {
            return false;
        }
        open.clear();
        open.addAll(addresses);
        return true;
    }
}
