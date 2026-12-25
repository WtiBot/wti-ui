package net.wti.ui.demo.wtilang.editor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/// Directory-backed {@link WtiDocumentStore} writing exact UTF-8 bytes atomically via temp file
/// and `Files.move` while isolating filenames against path traversal.
public final class FileWtiDocumentStore implements WtiDocumentStore {

    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();
    private static final int MAX_PREFIX_LENGTH = 48;
    private static final int HASH_SUFFIX_LENGTH = 16;

    private final Path rootDirectory;

    /// Creates a store rooted at `rootDirectory`.
    ///
    /// @param rootDirectory directory where document files are persisted; created on demand
    public FileWtiDocumentStore(Path rootDirectory) {
        if (rootDirectory == null) {
            throw new IllegalArgumentException("rootDirectory must not be null");
        }
        this.rootDirectory = rootDirectory.toAbsolutePath().normalize();
    }

    /// Returns the normalized root directory used by this store.
    public Path getRootDirectory() {
        return rootDirectory;
    }

    /// Maps `documentId` to a collision-resistant `.wti` path directly inside `rootDirectory`.
    ///
    /// Replaces unsafe characters and appends a SHA-256 suffix of the raw `documentId` so
    /// path-traversal sequences cannot escape `rootDirectory` and distinct ids never collide.
    public Path resolveDocumentPath(String documentId) {
        if (documentId == null || documentId.isEmpty()) {
            throw new IllegalArgumentException("documentId must not be null or empty");
        }
        final String sanitized = sanitizePrefix(documentId);
        final String digestPrefix = sha256Hex(documentId).substring(0, HASH_SUFFIX_LENGTH);
        final String fileName = sanitized + "-" + digestPrefix + ".wti";
        final Path resolved = rootDirectory.resolve(fileName).normalize();
        if (!rootDirectory.equals(resolved.getParent())) {
            throw new IllegalArgumentException("Resolved path escapes root directory: " + resolved);
        }
        return resolved;
    }

    @Override
    public void save(String documentId, String revision, byte[] utf8Bytes) throws IOException {
        if (revision == null) {
            throw new IllegalArgumentException("revision must not be null");
        }
        if (utf8Bytes == null) {
            throw new IllegalArgumentException("utf8Bytes must not be null");
        }
        final Path target = resolveDocumentPath(documentId);
        Files.createDirectories(rootDirectory);
        // Write to a sibling temp file in rootDirectory so atomic rename stays on the same mount.
        final Path tempFile = Files.createTempFile(rootDirectory, ".wti-save-", ".tmp");
        boolean moved = false;
        try {
            Files.write(tempFile, utf8Bytes);
            try {
                Files.move(
                        tempFile,
                        target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tempFile, target, StandardCopyOption.REPLACE_EXISTING);
            }
            moved = true;
        } finally {
            if (!moved) {
                try {
                    Files.deleteIfExists(tempFile);
                } catch (IOException ignored) {
                    // Best-effort temp cleanup so failed writes do not mask the primary error.
                }
            }
        }
    }

    @Override
    public byte[] load(String documentId) throws IOException {
        final Path target = resolveDocumentPath(documentId);
        if (!Files.isRegularFile(target)) {
            return null;
        }
        return Files.readAllBytes(target);
    }

    @Override
    public boolean exists(String documentId) {
        if (documentId == null || documentId.isEmpty()) {
            return false;
        }
        return Files.isRegularFile(resolveDocumentPath(documentId));
    }

    private static String sanitizePrefix(String documentId) {
        final StringBuilder safe = new StringBuilder();
        final int limit = Math.min(documentId.length(), MAX_PREFIX_LENGTH);
        for (int i = 0; i < limit; i++) {
            final char c = documentId.charAt(i);
            final boolean allowed = (c >= 'A' && c <= 'Z')
                    || (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '-'
                    || c == '_';
            safe.append(allowed ? c : '_');
        }
        return safe.length() == 0 ? "doc" : safe.toString();
    }

    private static String sha256Hex(String text) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            final char[] hex = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                final int value = bytes[i] & 0xFF;
                hex[i * 2] = HEX_DIGITS[value >>> 4];
                hex[i * 2 + 1] = HEX_DIGITS[value & 0x0F];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", e);
        }
    }
}
