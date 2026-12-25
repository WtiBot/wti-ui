package net.wti.ui.demo.wtilang.live.model;

/// The four canonical WTI-lang embed variants supported by the r2 parser.
///
/// Legacy small aliases ({@code <+}, {@code +>}) map onto the corresponding small variant
/// while callers may preserve the exact original arrow token when untouched.
public enum WtiEmbedVariant {
    SEPARATE_LARGE("[", "]", "->", "page", "Separate page"),
    SEPARATE_SMALL("[", "]", "<-", "peek", "Separate peek"),
    INLINE_LARGE("(", ")", "->", "below", "Inline below"),
    INLINE_SMALL("(", ")", "<-", "note", "Inline note");

    private final String openDelim;
    private final String closeDelim;
    private final String arrow;
    private final String badge;
    private final String displayName;

    WtiEmbedVariant(
            String openDelim,
            String closeDelim,
            String arrow,
            String badge,
            String displayName) {
        this.openDelim = openDelim;
        this.closeDelim = closeDelim;
        this.arrow = arrow;
        this.badge = badge;
        this.displayName = displayName;
    }

    public String getOpenDelim() {
        return openDelim;
    }

    public String getCloseDelim() {
        return closeDelim;
    }

    public String getArrow() {
        return arrow;
    }

    public String getBadge() {
        return badge;
    }

    public String getDisplayName() {
        return displayName;
    }

    public boolean isInline() {
        return "(".equals(openDelim);
    }

    public boolean isLarge() {
        return "->".equals(arrow);
    }

    public boolean isSmall() {
        return !isLarge();
    }

    /// Resolves the canonical variant from opener kind and arrow text.
    public static WtiEmbedVariant fromDelimiters(boolean inline, String arrowText) {
        final boolean large = "->".equals(arrowText);
        if (inline) {
            return large ? INLINE_LARGE : INLINE_SMALL;
        }
        return large ? SEPARATE_LARGE : SEPARATE_SMALL;
    }

    /// Formats a compact header preview matching this variant's exact syntax delimiters.
    public String formatHeader(String rawLabel) {
        final String safeLabel = rawLabel == null ? "" : rawLabel;
        return openDelim + safeLabel + closeDelim + arrow + "{}";
    }
}
