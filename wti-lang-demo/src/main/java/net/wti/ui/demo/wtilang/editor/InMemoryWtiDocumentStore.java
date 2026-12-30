package net.wti.ui.demo.wtilang.editor;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

/// In-memory {@link WtiDocumentStore} storing defensive copies of exact UTF-8 document bytes.
public final class InMemoryWtiDocumentStore implements WtiDocumentStore {

    private static final class Entry {

        private final String revision;
        private final byte[] bytes;

        private Entry(String revision, byte[] bytes) {
            this.revision = revision;
            this.bytes = bytes;
        }
    }

    private final Map<String, Entry> entries = new HashMap<String, Entry>();

    @Override
    public void save(String documentId, String revision, byte[] utf8Bytes) {
        if (documentId == null || documentId.isEmpty()) {
            throw new IllegalArgumentException("documentId must not be null or empty");
        }
        if (revision == null) {
            throw new IllegalArgumentException("revision must not be null");
        }
        if (utf8Bytes == null) {
            throw new IllegalArgumentException("utf8Bytes must not be null");
        }
        entries.put(documentId, new Entry(revision, Arrays.copyOf(utf8Bytes, utf8Bytes.length)));
    }

    @Override
    public byte[] load(String documentId) {
        if (documentId == null || documentId.isEmpty()) {
            throw new IllegalArgumentException("documentId must not be null or empty");
        }
        final Entry entry = entries.get(documentId);
        if (entry == null) {
            return null;
        }
        return Arrays.copyOf(entry.bytes, entry.bytes.length);
    }

    @Override
    public boolean exists(String documentId) {
        if (documentId == null || documentId.isEmpty()) {
            return false;
        }
        return entries.containsKey(documentId);
    }

    /// Returns the revision recorded with the most recent save of `documentId`, or `null` if absent.
    public String getRevision(String documentId) {
        if (documentId == null || documentId.isEmpty()) {
            return null;
        }
        final Entry entry = entries.get(documentId);
        return entry == null ? null : entry.revision;
    }
}
