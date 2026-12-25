package net.wti.ui.demo.wtilang.api;

/// Honest support classification for each built-in WTI-lang demo example under the pinned
/// dialect and renderer.
public enum WtiFeatureStatus {

    WORKS("Works"),
    PARTIAL("Partial / Lossy"),
    UNSUPPORTED("Unsupported / Marker-Only");

    private final String displayLabel;

    WtiFeatureStatus(String displayLabel) {
        this.displayLabel = displayLabel;
    }

    /// @return human-readable status label for dropdown items and metadata badges
    public String getDisplayLabel() {
        return displayLabel;
    }
}
