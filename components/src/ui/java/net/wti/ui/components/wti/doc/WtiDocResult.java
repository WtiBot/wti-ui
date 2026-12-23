package net.wti.ui.components.wti.doc;

/// The outcome of {@link WtiDocSource#parse}: a document, or a failure. Never both.
public final class WtiDocResult {

    private final WtiDoc doc;
    private final WtiDocFailure failure;

    private WtiDocResult(WtiDoc doc, WtiDocFailure failure) {
        this.doc = doc;
        this.failure = failure;
    }

    public static WtiDocResult of(WtiDoc doc) {
        if (doc == null) {
            throw new IllegalArgumentException("doc");
        }
        return new WtiDocResult(doc, null);
    }

    public static WtiDocResult failed(WtiDocFailure failure) {
        if (failure == null) {
            throw new IllegalArgumentException("failure");
        }
        return new WtiDocResult(null, failure);
    }

    public boolean isSuccess() {
        return doc != null;
    }

    /// @return the document, or null when parsing failed
    public WtiDoc getDoc() {
        return doc;
    }

    /// @return the failure, or null when parsing succeeded
    public WtiDocFailure getFailure() {
        return failure;
    }
}
