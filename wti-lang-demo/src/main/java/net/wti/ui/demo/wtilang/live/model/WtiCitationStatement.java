package net.wti.ui.demo.wtilang.live.model;

/// Immutable metadata for one citable statement authored by a person or live panel.
///
/// Citations serialize into native r2 reference syntax:
/// {@code @handle: [sourceLabel](targetPrefix#cSTART-END) "exact slice"}
/// so even a plain read-only viewer can display the author, quoted text, and backlink.
public final class WtiCitationStatement {

    private final String statementId;
    private final String authorHandle;
    private final String authorDisplayName;
    private final String sourceLabel;
    private final String targetPrefix;
    private final String fullText;
    private final String panelDocId;
    private final String timestampLabel;

    public WtiCitationStatement(
            String statementId,
            String authorHandle,
            String authorDisplayName,
            String sourceLabel,
            String targetPrefix,
            String fullText,
            String panelDocId,
            String timestampLabel) {
        this.statementId = safe(statementId);
        this.authorHandle = normalizeHandle(authorHandle);
        this.authorDisplayName = safe(authorDisplayName).isEmpty() ? this.authorHandle : authorDisplayName;
        this.sourceLabel = safe(sourceLabel).isEmpty() ? "source" : sourceLabel;
        this.targetPrefix = safe(targetPrefix).isEmpty() ? ("cite:" + this.statementId) : targetPrefix;
        this.fullText = safe(fullText);
        this.panelDocId = safe(panelDocId);
        this.timestampLabel = safe(timestampLabel);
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

    public boolean isLivePanel() {
        return !panelDocId.isEmpty();
    }

    public String buildTarget(int sliceStart, int sliceEnd) {
        final int s = Math.max(0, Math.min(sliceStart, fullText.length()));
        final int e = Math.max(s, Math.min(sliceEnd, fullText.length()));
        return targetPrefix + "#c" + s + "-" + e;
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

    /// Strips any trailing `#c<start>-<end>` slice fragment for statement resolution.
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

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
