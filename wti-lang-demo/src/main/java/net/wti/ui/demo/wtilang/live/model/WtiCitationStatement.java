package net.wti.ui.demo.wtilang.live.model;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/// Immutable metadata for one citable statement authored by a person or live panel.
///
/// Live panel citations pin an exact 12-char SHA-256 source digest alongside the UTF-16 slice:
/// {@code @handle: [sourceLabel](targetPrefix@<digest>#cSTART-END) "exact slice"}
/// so stale links never silently clamp or retarget to a different phrase after edits.
/// Note: demo handles and card titles are display labels, not verified actor identities.
public final class WtiCitationStatement {

    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private final String statementId;
    private final String authorHandle;
    private final String authorDisplayName;
    private final String sourceLabel;
    private final String targetPrefix;
    private final String fullText;
    private final String panelDocId;
    private final String timestampLabel;
    private final String sourceDigest;
    private final int sourceBaseOffset;
    private final String attributionLabel;

    public WtiCitationStatement(
            String statementId,
            String authorHandle,
            String authorDisplayName,
            String sourceLabel,
            String targetPrefix,
            String fullText,
            String panelDocId,
            String timestampLabel) {
        this(statementId, authorHandle, authorDisplayName, sourceLabel, targetPrefix,
                fullText, panelDocId, timestampLabel, "", 0, "demo-label");
    }

    public WtiCitationStatement(
            String statementId,
            String authorHandle,
            String authorDisplayName,
            String sourceLabel,
            String targetPrefix,
            String fullText,
            String panelDocId,
            String timestampLabel,
            String sourceDigest,
            int sourceBaseOffset,
            String attributionLabel) {
        this.statementId = safe(statementId);
        this.authorHandle = normalizeHandle(authorHandle);
        this.authorDisplayName = safe(authorDisplayName).isEmpty() ? this.authorHandle : authorDisplayName;
        this.sourceLabel = safe(sourceLabel).isEmpty() ? "source" : sourceLabel;
        this.targetPrefix = safe(targetPrefix).isEmpty() ? ("cite:" + this.statementId) : targetPrefix;
        this.fullText = safe(fullText);
        this.panelDocId = safe(panelDocId);
        this.timestampLabel = safe(timestampLabel);
        this.sourceDigest = safe(sourceDigest);
        this.sourceBaseOffset = Math.max(0, sourceBaseOffset);
        this.attributionLabel = safe(attributionLabel).isEmpty() ? "demo-label" : attributionLabel;
    }

    public String getStatementId() {
        return statementId;
    }

    public String getAuthorHandle() {
        return authorHandle;
    }

    public String getAuthorDisplayName() {
        return authorDisplayName;
    }

    public String getSourceLabel() {
        return sourceLabel;
    }

    public String getTargetPrefix() {
        return targetPrefix;
    }

    public String getFullText() {
        return fullText;
    }

    public String getPanelDocId() {
        return panelDocId;
    }

    public String getTimestampLabel() {
        return timestampLabel;
    }

    public String getSourceDigest() {
        return sourceDigest;
    }

    public int getSourceBaseOffset() {
        return sourceBaseOffset;
    }

    public String getAttributionLabel() {
        return attributionLabel;
    }

    public boolean isLivePanel() {
        return !panelDocId.isEmpty();
    }

    public boolean hasSourceDigest() {
        return !sourceDigest.isEmpty();
    }

    public String buildTarget(int sliceStart, int sliceEnd) {
        final int s = Math.max(0, Math.min(sliceStart, fullText.length()));
        final int e = Math.max(s, Math.min(sliceEnd, fullText.length()));
        final String revPart = sourceDigest.isEmpty() ? "" : ("@" + sourceDigest);
        return targetPrefix + revPart + "#c" + s + "-" + e;
    }

    public static String shortSha256Hex(String source) {
        final String safe = source == null ? "" : source;
        try {
            final MessageDigest md = MessageDigest.getInstance("SHA-256");
            final byte[] bytes = md.digest(safe.getBytes(StandardCharsets.UTF_8));
            final char[] out = new char[12];
            for (int i = 0; i < 6; i++) {
                final int v = bytes[i] & 0xFF;
                out[i * 2] = HEX[v >>> 4];
                out[i * 2 + 1] = HEX[v & 0x0F];
            }
            return new String(out);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static String normalizeHandle(String handle) {
        if (handle == null) {
            return "";
        }
        String trimmed = handle.trim();
        while (trimmed.startsWith("@")) {
            trimmed = trimmed.substring(1);
        }
        return trimmed;
    }

    /// Parses `#c<start>-<end>` suffix from a citation link target, or returns null if absent/invalid.
    public static int[] parseSliceBounds(String target) {
        if (target == null) {
            return null;
        }
        final int hash = target.lastIndexOf("#c");
        if (hash < 0 || hash + 2 >= target.length()) {
            return null;
        }
        final String suffix = target.substring(hash + 2);
        final int dash = suffix.indexOf('-');
        if (dash <= 0 || dash >= suffix.length() - 1) {
            return null;
        }
        try {
            final int start = Integer.parseInt(suffix.substring(0, dash));
            final int end = Integer.parseInt(suffix.substring(dash + 1));
            if (start < 0 || end < start) {
                return null;
            }
            return new int[]{start, end};
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /// Parses `@<hex>` revision digest before `#c...` (or end of target); returns `""` if absent.
    public static String parseRevisionDigest(String target) {
        final String withoutSlice = stripSliceBounds(target);
        final int at = withoutSlice.lastIndexOf('@');
        if (at <= 0 || at + 1 >= withoutSlice.length()) {
            return "";
        }
        final String candidate = withoutSlice.substring(at + 1);
        if (candidate.length() < 6) {
            return "";
        }
        for (int i = 0; i < candidate.length(); i++) {
            final char c = candidate.charAt(i);
            final boolean hex = (c >= '0' && c <= '9')
                    || (c >= 'a' && c <= 'f')
                    || (c >= 'A' && c <= 'F');
            if (!hex) {
                return "";
            }
        }
        return candidate.toLowerCase();
    }

    /// Strips any trailing `#c<start>-<end>` slice fragment.
    public static String stripSliceBounds(String target) {
        if (target == null) {
            return "";
        }
        final int hash = target.lastIndexOf("#c");
        if (hash >= 0 && parseSliceBounds(target) != null) {
            return target.substring(0, hash);
        }
        return target;
    }

    /// Strips both `#c<start>-<end>` slice and `@<digest>` pin suffix for statement lookup.
    public static String stripRevisionAndSlice(String target) {
        final String withoutSlice = stripSliceBounds(target);
        final String digest = parseRevisionDigest(target);
        if (!digest.isEmpty()) {
            final int at = withoutSlice.lastIndexOf('@');
            if (at > 0) {
                return withoutSlice.substring(0, at);
            }
        }
        return withoutSlice;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
