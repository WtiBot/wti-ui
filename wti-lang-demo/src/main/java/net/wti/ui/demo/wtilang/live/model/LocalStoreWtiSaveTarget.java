package net.wti.ui.demo.wtilang.live.model;

import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;

import java.io.IOException;
import java.util.Arrays;

/// Local-disk {@link WtiSaveTarget} enforcing byte-exact writes and stale-file conflict detection.
public final class LocalStoreWtiSaveTarget implements WtiSaveTarget {

    private final WtiDocumentStore store;

    public LocalStoreWtiSaveTarget(WtiDocumentStore store) {
        this.store = store;
    }

    @Override
    public WtiSaveReceipt save(
            String documentId,
            String expectedRevision,
            byte[] utf8Bytes,
            byte[] lastKnownDiskBytes) {
        if (store == null) {
            return WtiSaveReceipt.ioError("No document store configured");
        }
        try {
            if (lastKnownDiskBytes != null && store.exists(documentId)) {
                final byte[] diskNow = store.load(documentId);
                if (diskNow != null && !Arrays.equals(lastKnownDiskBytes, diskNow)) {
                    return WtiSaveReceipt.conflict(
                            "Save refused: file changed on disk since load (draft preserved)",
                            "");
                }
            }
            if (lastKnownDiskBytes != null && Arrays.equals(lastKnownDiskBytes, utf8Bytes)
                    && store.exists(documentId)) {
                return WtiSaveReceipt.nothingNew(expectedRevision);
            }
            store.save(documentId, expectedRevision, utf8Bytes);
            return WtiSaveReceipt.saved(expectedRevision, utf8Bytes.length);
        } catch (IOException ex) {
            return WtiSaveReceipt.ioError("Save failed: " + ex.getMessage());
        }
    }
}
