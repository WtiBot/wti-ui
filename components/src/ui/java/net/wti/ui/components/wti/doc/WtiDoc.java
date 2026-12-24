package net.wti.ui.components.wti.doc;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/// One projected wti-lang document: an ordered list of sections, in source order.
///
/// Immutable. The revision names the exact text it was projected from, so a view state
/// saved against another revision can be recognized as stale and dropped.
public final class WtiDoc {

    private final String revision;
    private final List<WtiDocSection> sections;

    /// @param revision an id for the exact source text (a hash or version), never null
    /// @param sections the document's sections in source order
    public WtiDoc(String revision, List<WtiDocSection> sections) {
        this.revision = revision == null ? "" : revision;
        this.sections = WtiDocLists.freeze(sections);
        // Addresses must be unique: view state keys on them.
        final Set<String> seen = new HashSet<>();
        for (WtiDocSection section : this.sections) {
            section.collectAddresses(seen);
        }
    }

    /// Styled text across the immediate rows in source order. Nested embeds are separate.
    public List<WtiDocPiece> pieces() {
        return WtiDocLists.pieces(sections);
    }

    /// @return the id of the source text this document came from
    public String getRevision() {
        return revision;
    }

    /// @return the sections, in source order; unmodifiable
    public List<WtiDocSection> getSections() {
        return sections;
    }

    /// @return an empty document for the given revision
    public static WtiDoc empty(String revision) {
        return new WtiDoc(revision, Collections.<WtiDocSection>emptyList());
    }
}
