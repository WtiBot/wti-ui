package net.wti.ui.demo.wtilang.live.model;

/// Pluggable persistence seam for live structured WTI-lang documents.
///
/// Backed by {@link LocalStoreWtiSaveTarget} today; LifeQuest's Git V1 server draft
/// endpoint can plug directly into this interface synchronously via {@link #save} or
/// asynchronously via {@link Async} without rewriting the editor.
///
/// For asynchronous host targets, {@link WtiLiveEditorSession.SaveSubmission#getExpectedRevision()}
/// carries the host-owned service CAS revision bound to the submission (never the editor's
/// internal snapshot version), and all settlement calls must run on the UI/session thread.
public interface WtiSaveTarget {

    WtiSaveReceipt save(
            String documentId,
            String expectedRevision,
            byte[] utf8Bytes,
            byte[] lastKnownDiskBytes);

    /// Returns {@code true} when persistence completes asynchronously after submission
    /// and must be settled explicitly on the UI/session thread through the submitted
    /// {@link WtiLiveEditorSession.SaveSubmission}.
    default boolean isAsynchronous() {
        return false;
    }

    /// Submits a preflighted revision for asynchronous host persistence.
    ///
    /// Synchronous implementations fall back to {@link #save} and settle the submission immediately.
    default void submitAsync(WtiLiveEditorSession.SaveSubmission submission) {
        if (submission == null) {
            return;
        }
        final WtiSaveReceipt receipt = save(
                submission.getDocumentId(),
                submission.getExpectedRevision(),
                submission.getUtf8Bytes(),
                submission.getLastKnownDiskBytes());
        submission.acknowledge(receipt);
    }

    /// Backwards-compatible asynchronous host persistence contract (e.g. LifeQuest)
    /// where the host submits a revision without blocking and acknowledges the bound
    /// {@link WtiLiveEditorSession.SaveSubmission} later on the UI/session thread.
    @FunctionalInterface
    interface Async extends WtiSaveTarget {

        void submit(WtiLiveEditorSession.SaveSubmission submission);

        @Override
        default boolean isAsynchronous() {
            return true;
        }

        @Override
        default void submitAsync(WtiLiveEditorSession.SaveSubmission submission) {
            submit(submission);
        }

        @Override
        default WtiSaveReceipt save(
                String documentId,
                String expectedRevision,
                byte[] utf8Bytes,
                byte[] lastKnownDiskBytes) {
            return WtiSaveReceipt.ioError(
                    "Asynchronous save target requires submitSave(...) with explicit host acknowledgment.");
        }
    }
}
