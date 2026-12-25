package net.wti.ui.demo.wtilang.api;

/// Selectable parser/dialect mode for the standalone WTI-lang demo.
public enum WtiDialectMode {

    LEGACY("Legacy (Wti.jjt)", "Legacy"),
    R2("New Parser (r2)", "r2");

    private final String displayLabel;
    private final String shortLabel;

    WtiDialectMode(String displayLabel, String shortLabel) {
        this.displayLabel = displayLabel;
        this.shortLabel = shortLabel;
    }

    public String getDisplayLabel() {
        return displayLabel;
    }

    public String getShortLabel() {
        return shortLabel;
    }

    /// @return the pinned dialect metadata matching this mode
    public WtiDialectPin getPin() {
        return this == R2 ? WtiDialectPin.r2Pinned() : WtiDialectPin.legacyPinned();
    }

    /// @return the opposite dialect mode for toggle buttons
    public WtiDialectMode toggle() {
        return this == R2 ? LEGACY : R2;
    }

    /// Parses a mode token such as `"legacy"` or `"r2"`, defaulting to {@link #LEGACY} when null/blank.
    public static WtiDialectMode parse(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return LEGACY;
        }
        final String normalized = raw.trim().toLowerCase();
        if ("r2".equals(normalized) || "new".equals(normalized) || "wti-r2".equals(normalized)) {
            return R2;
        }
        if ("legacy".equals(normalized) || "old".equals(normalized) || "wti-legacy".equals(normalized)) {
            return LEGACY;
        }
        throw new IllegalArgumentException("Unknown dialect mode: " + raw + " (expected 'legacy' or 'r2')");
    }
}
