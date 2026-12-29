package net.wti.ui.demo.wtilang.editor;

import java.io.IOException;

/// Byte-exact UTF-8 persistence seam for edited WTI-lang documents.
///
/// Implementations must never trim text or normalize line endings.
public interface WtiDocumentStore {

    /// Persists the exact UTF-8 byte sequence for `documentId` at `revision`.
    void save(String documentId, String revision, byte[] utf8Bytes) throws IOException;

    /// Loads the stored UTF-8 bytes for `documentId`, or returns `null` when absent.
    byte[] load(String documentId) throws IOException;

    /// Returns true if a stored document exists for `documentId`.
    boolean exists(String documentId);
}
