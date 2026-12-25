package net.wti.ui.demo.wtilang.editor;

/// Immutable summary of an incremental r2 reparse and open-embed tracking pass.
public final class WtiReparseMetrics {

    private final boolean incremental;
    private final String levelName;
    private final int charsParsed;
    private final int trackedOpenCount;
    private final int droppedOpenCount;

    public WtiReparseMetrics(
            boolean incremental,
            String levelName,
            int charsParsed,
            int trackedOpenCount,
            int droppedOpenCount) {
        this.incremental = incremental;
        this.levelName = levelName == null || levelName.trim().isEmpty() ? "FULL" : levelName.trim();
        this.charsParsed = Math.max(0, charsParsed);
        this.trackedOpenCount = Math.max(0, trackedOpenCount);
        this.droppedOpenCount = Math.max(0, droppedOpenCount);
    }

    public boolean isIncremental() {
        return incremental;
    }

    public String getLevelName() {
        return levelName;
    }

    public int getCharsParsed() {
        return charsParsed;
    }

    public int getTrackedOpenCount() {
        return trackedOpenCount;
    }

    public int getDroppedOpenCount() {
        return droppedOpenCount;
    }

    /// @return compact status summary suitable for the demo footer
    public String toSummary() {
        final String mode = incremental ? levelName : "FULL";
        final String base = "r2 reparse: " + mode + " (" + charsParsed + " chars, tracked " + trackedOpenCount;
        if (droppedOpenCount > 0) {
            return base + ", dropped " + droppedOpenCount + ")";
        }
        return base + ")";
    }
}
