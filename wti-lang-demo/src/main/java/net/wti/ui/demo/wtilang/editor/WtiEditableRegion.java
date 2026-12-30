package net.wti.ui.demo.wtilang.editor;

import net.wti.ui.components.wti.doc.WtiDocPath;

import java.util.Objects;

/// Immutable descriptor for one editable embed body bound to an exact document revision.
///
/// Combines the AST dotted `address` with its revision-scoped {@link WtiDocPath} and verified
/// UTF-16 `outerSpan` / `bodySpan` offsets so edits never rely on text search or stale paths.
public final class WtiEditableRegion {

    private final String documentId;
    private final String revision;
    private final String address;
    private final WtiDocPath docPath;
    private final String label;
    private final boolean inline;
    private final boolean small;
    private final WtiSourceSpan outerSpan;
    private final WtiSourceSpan bodySpan;
    private final String bodyText;

    /// Constructs a verified editable region descriptor.
    public WtiEditableRegion(
            String documentId,
            String revision,
            String address,
            WtiDocPath docPath,
            String label,
            boolean inline,
            boolean small,
            WtiSourceSpan outerSpan,
            WtiSourceSpan bodySpan,
            String bodyText) {
        this.documentId = requireNonNull(documentId, "documentId");
        this.revision = requireNonNull(revision, "revision");
        this.address = requireNonNull(address, "address");
        this.docPath = requireNonNull(docPath, "docPath");
        this.label = label == null ? "" : label;
        this.inline = inline;
        this.small = small;
        this.outerSpan = requireNonNull(outerSpan, "outerSpan");
        this.bodySpan = requireNonNull(bodySpan, "bodySpan");
        this.bodyText = bodyText == null ? "" : bodyText;
        if (bodySpan.getStart() < outerSpan.getStart() || bodySpan.getEnd() > outerSpan.getEnd()) {
            throw new IllegalArgumentException(
                    "bodySpan " + bodySpan + " must lie within outerSpan " + outerSpan);
        }
    }

    public String getDocumentId() {
        return documentId;
    }

    public String getRevision() {
        return revision;
    }

    public String getAddress() {
        return address;
    }

    public WtiDocPath getDocPath() {
        return docPath;
    }

    public String getLabel() {
        return label;
    }

    public boolean isInline() {
        return inline;
    }

    public boolean isSmall() {
        return small;
    }

    public WtiSourceSpan getOuterSpan() {
        return outerSpan;
    }

    public WtiSourceSpan getBodySpan() {
        return bodySpan;
    }

    public String getBodyText() {
        return bodyText;
    }

    /// Checks whether `other` represents the exact same embed slot (`address`, flags, label,
    /// and {@link WtiDocPath}) across a revision transition.
    public boolean isSameTarget(WtiEditableRegion other) {
        if (other == null) {
            return false;
        }
        return inline == other.inline
                && small == other.small
                && address.equals(other.address)
                && label.equals(other.label)
                && docPath.equals(other.docPath);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof WtiEditableRegion)) {
            return false;
        }
        final WtiEditableRegion other = (WtiEditableRegion) o;
        return inline == other.inline
                && small == other.small
                && documentId.equals(other.documentId)
                && revision.equals(other.revision)
                && address.equals(other.address)
                && docPath.equals(other.docPath)
                && label.equals(other.label)
                && outerSpan.equals(other.outerSpan)
                && bodySpan.equals(other.bodySpan)
                && bodyText.equals(other.bodyText);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                documentId,
                revision,
                address,
                docPath,
                label,
                Boolean.valueOf(inline),
                Boolean.valueOf(small),
                outerSpan,
                bodySpan,
                bodyText);
    }

    @Override
    public String toString() {
        return "WtiEditableRegion{address=" + address
                + ", docPath=" + docPath
                + ", bodySpan=" + bodySpan + "}";
    }

    private static <T> T requireNonNull(T value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        return value;
    }
}
