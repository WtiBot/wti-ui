package net.wti.ui.demo.wtilang.editor;

import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocPath;

/// Mutable draft state for a single scoped embed body anchored to one exact document revision.
///
/// Tracks the in-progress text, caret offset, scroll position, bounded undo history, and the
/// latest scratch-validation error without touching persisted document bytes until saved.
public final class WtiRegionDraft {

    private String revision;
    private final String address;
    private final WtiDocPath docPath;
    private final String label;
    private final boolean inline;
    private final boolean small;
    private String originalBody;
    private String draftText;
    private int caretPosition;
    private float scrollY;
    private final WtiUndoStack undoStack;
    private WtiDocFailure lastFailure;
    private String lastErrorMessage;

    /// Creates a clean draft initialized from a resolved {@link WtiEditableRegion}.
    public WtiRegionDraft(WtiEditableRegion region) {
        this(
                requireNonNull(region, "region").getRevision(),
                region.getAddress(),
                region.getDocPath(),
                region.getLabel(),
                region.isInline(),
                region.isSmall(),
                region.getBodyText());
    }

    /// Creates a clean draft anchored to `(revision, address)` with an empty-metadata fallback.
    public WtiRegionDraft(String revision, String address, WtiDocPath docPath, String originalBody) {
        this(revision, address, docPath, "", false, false, originalBody);
    }

    /// Creates a clean draft anchored to `(revision, address)` with full embed-target metadata.
    public WtiRegionDraft(
            String revision,
            String address,
            WtiDocPath docPath,
            String label,
            boolean inline,
            boolean small,
            String originalBody) {
        this.revision = requireNonEmpty(revision, "revision");
        this.address = requireNonEmpty(address, "address");
        this.docPath = requireNonNull(docPath, "docPath");
        this.label = label == null ? "" : label;
        this.inline = inline;
        this.small = small;
        this.originalBody = originalBody == null ? "" : originalBody;
        this.draftText = this.originalBody;
        this.caretPosition = 0;
        this.scrollY = 0.0f;
        this.undoStack = new WtiUndoStack(this.originalBody, 0);
        this.lastFailure = null;
        this.lastErrorMessage = "";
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

    public String getOriginalBody() {
        return originalBody;
    }

    public String getDraftText() {
        return draftText;
    }

    public void setDraftText(String draftText) {
        this.draftText = draftText == null ? "" : draftText;
    }

    public int getCaretPosition() {
        return caretPosition;
    }

    public void setCaretPosition(int caretPosition) {
        this.caretPosition = caretPosition < 0 ? 0 : caretPosition;
    }

    public float getScrollY() {
        return scrollY;
    }

    public void setScrollY(float scrollY) {
        this.scrollY = scrollY < 0.0f ? 0.0f : scrollY;
    }

    public WtiUndoStack getUndoStack() {
        return undoStack;
    }

    public WtiDocFailure getLastFailure() {
        return lastFailure;
    }

    public void setLastFailure(WtiDocFailure lastFailure) {
        this.lastFailure = lastFailure;
    }

    public String getLastErrorMessage() {
        return lastErrorMessage;
    }

    public void setLastErrorMessage(String lastErrorMessage) {
        this.lastErrorMessage = lastErrorMessage == null ? "" : lastErrorMessage;
    }

    /// Returns true when the draft text differs verbatim from the revision's original body.
    public boolean isDirty() {
        return !draftText.equals(originalBody);
    }

    /// Checks whether `region` has the exact same structural target identity (`address`,
    /// `inline`, `small`, `label`, and `docPath`) as this draft.
    public boolean matchesTarget(WtiEditableRegion region) {
        if (region == null) {
            return false;
        }
        return inline == region.isInline()
                && small == region.isSmall()
                && address.equals(region.getAddress())
                && label.equals(region.getLabel())
                && docPath.equals(region.getDocPath());
    }

    /// Rebinds this draft to a newly saved revision while preserving draft text, caret,
    /// scroll position, and undo history.
    void rebindToRevision(String newRevision, String newOriginalBody) {
        this.revision = requireNonEmpty(newRevision, "newRevision");
        this.originalBody = newOriginalBody == null ? "" : newOriginalBody;
    }

    private static <T> T requireNonNull(T value, String name) {
        if (value == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
        return value;
    }

    private static String requireNonEmpty(String value, String name) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be null or empty");
        }
        return value;
    }
}
