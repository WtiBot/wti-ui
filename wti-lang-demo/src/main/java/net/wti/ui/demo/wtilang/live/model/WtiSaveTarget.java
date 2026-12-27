package net.wti.ui.demo.wtilang.live.model;

/// Pluggable persistence seam for live structured WTI-lang documents.
///
/// Backed by {@link LocalStoreWtiSaveTarget} today; LifeQuest's Git V1 server draft
/// endpoint can plug directly into this interface without rewriting the editor.
public interface WtiSaveTarget {

    WtiSaveReceipt save(
            String documentId,
            String expectedRevision,
            byte[] utf8Bytes,
            byte[] lastKnownDiskBytes);
}
