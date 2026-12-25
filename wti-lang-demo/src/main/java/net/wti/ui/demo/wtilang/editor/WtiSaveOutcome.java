package net.wti.ui.demo.wtilang.editor;

import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocResult;

/// Typed outcome of attempting to validate and save a scoped embed-body draft.
public final class WtiSaveOutcome {

    /// Classification of a save attempt.
    public enum Status {
        SAVED,
        NO_CHANGES,
        REJECTED_PARSE_FAILURE,
        REJECTED_STRUCTURAL_MISMATCH,
        REJECTED_STALE_REVISION,
        REJECTED_AMBIGUOUS_REGION,
        REJECTED_IO_ERROR
    }

    private final Status status;
    private final String newSource;
    private final String newRevision;
    private final WtiDocResult parsedResult;
    private final WtiDocFailure failure;
    private final String message;

    private WtiSaveOutcome(
            Status status,
            String newSource,
            String newRevision,
            WtiDocResult parsedResult,
            WtiDocFailure failure,
            String message) {
        this.status = status;
        this.newSource = newSource;
        this.newRevision = newRevision;
        this.parsedResult = parsedResult;
        this.failure = failure;
        this.message = message == null ? "" : message;
    }

    public static WtiSaveOutcome saved(
            String newSource,
            String newRevision,
            WtiDocResult parsedResult,
            String message) {
        return new WtiSaveOutcome(Status.SAVED, newSource, newRevision, parsedResult, null, message);
    }

    public static WtiSaveOutcome noChanges(String message) {
        return new WtiSaveOutcome(Status.NO_CHANGES, null, null, null, null, message);
    }

    public static WtiSaveOutcome parseFailure(WtiDocResult parsedResult, WtiDocFailure failure, String message) {
        return new WtiSaveOutcome(Status.REJECTED_PARSE_FAILURE, null, null, parsedResult, failure, message);
    }

    public static WtiSaveOutcome structuralMismatch(String message) {
        return new WtiSaveOutcome(Status.REJECTED_STRUCTURAL_MISMATCH, null, null, null, null, message);
    }

    public static WtiSaveOutcome staleRevision(String message) {
        return new WtiSaveOutcome(Status.REJECTED_STALE_REVISION, null, null, null, null, message);
    }

    public static WtiSaveOutcome ambiguousRegion(String message) {
        return new WtiSaveOutcome(Status.REJECTED_AMBIGUOUS_REGION, null, null, null, null, message);
    }

    public static WtiSaveOutcome ioError(String message) {
        return new WtiSaveOutcome(Status.REJECTED_IO_ERROR, null, null, null, null, message);
    }

    public Status getStatus() {
        return status;
    }

    public boolean isSaved() {
        return status == Status.SAVED;
    }

    public String getNewSource() {
        return newSource;
    }

    public String getNewRevision() {
        return newRevision;
    }

    public WtiDocResult getParsedResult() {
        return parsedResult;
    }

    public WtiDocFailure getFailure() {
        return failure;
    }

    public String getMessage() {
        return message;
    }
}
