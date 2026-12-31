package net.wti.ui.components.board;

import java.util.Objects;

/// Immutable descriptor for one entry in a generic board switcher.
///
/// The component identifies entries solely by their stable {@link #getId()} value.
/// Display text, icon metadata, and unconfigured action labels are caller-owned data.
/// No persistence, IO, or product-specific semantics belong in this type.
public final class BoardSwitchItem {

    private final String id;
    private final String name;
    private final String iconKey;
    private final String iconGlyph;
    private final boolean configured;
    private final String actionLabel;
    private final String subtitle;

    private BoardSwitchItem(final Builder builder) {
        this.id = requireNonEmpty(builder.id, "id");
        this.name = requireNonEmpty(builder.name, "name");
        this.iconKey = normalizeOptional(builder.iconKey);
        this.iconGlyph = normalizeOptional(builder.iconGlyph);
        this.configured = builder.configured;
        this.actionLabel = normalizeOptional(builder.actionLabel);
        this.subtitle = normalizeOptional(builder.subtitle);
    }

    /// Creates a configured, selectable board entry.
    public static BoardSwitchItem configured(
            final String id,
            final String name,
            final String iconKey
    ) {
        return builder(id, name)
                .iconKey(iconKey)
                .configured(true)
                .build();
    }

    /// Creates an unconfigured entry that triggers the host's setup/action callback.
    public static BoardSwitchItem unconfigured(
            final String id,
            final String name,
            final String iconKey,
            final String actionLabel
    ) {
        return builder(id, name)
                .iconKey(iconKey)
                .configured(false)
                .actionLabel(actionLabel)
                .build();
    }

    /// Starts a builder for a board switcher entry with required id and display name.
    public static Builder builder(final String id, final String name) {
        return new Builder(id, name);
    }

    /// Returns the stable identifier used in callbacks and actor names.
    public String getId() {
        return id;
    }

    /// Returns the caller-supplied display name.
    public String getName() {
        return name;
    }

    /// Returns the optional Skin drawable key for this entry's icon, or {@code null}.
    public String getIconKey() {
        return iconKey;
    }

    /// Returns the optional fallback text/glyph badge when no drawable icon is available.
    public String getIconGlyph() {
        return iconGlyph;
    }

    /// Returns {@code true} when selecting this entry switches to it, or {@code false}
    /// when activating it should emit the unconfigured item action instead.
    public boolean isConfigured() {
        return configured;
    }

    /// Returns the optional action caption for unconfigured entries, or {@code null}.
    public String getActionLabel() {
        return actionLabel;
    }

    /// Returns the optional secondary caption displayed beneath the name, or {@code null}.
    public String getSubtitle() {
        return subtitle;
    }

    /// Returns the short text badge used when no drawable icon resolves.
    ///
    /// Uses {@link #getIconGlyph()} if provided; otherwise returns the uppercased first
    /// non-whitespace character of {@link #getName()}.
    public String resolvedIconBadge() {
        if (iconGlyph != null) {
            return iconGlyph;
        }
        for (int i = 0; i < name.length(); i++) {
            final char ch = name.charAt(i);
            if (!Character.isWhitespace(ch)) {
                return String.valueOf(Character.toUpperCase(ch));
            }
        }
        return "?";
    }

    private static String requireNonEmpty(final String value, final String fieldName) {
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalArgumentException(fieldName + " must not be null or empty");
        }
        return value;
    }

    private static String normalizeOptional(final String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value;
    }

    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof BoardSwitchItem)) {
            return false;
        }
        final BoardSwitchItem that = (BoardSwitchItem) other;
        return configured == that.configured
                && id.equals(that.id)
                && name.equals(that.name)
                && Objects.equals(iconKey, that.iconKey)
                && Objects.equals(iconGlyph, that.iconGlyph)
                && Objects.equals(actionLabel, that.actionLabel)
                && Objects.equals(subtitle, that.subtitle);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, name, iconKey, iconGlyph, configured, actionLabel, subtitle);
    }

    @Override
    public String toString() {
        return "BoardSwitchItem{id='" + id + "', name='" + name
                + "', configured=" + configured + "}";
    }

    /// Fluent builder for {@link BoardSwitchItem}.
    public static final class Builder {

        private final String id;
        private final String name;
        private String iconKey;
        private String iconGlyph;
        private boolean configured = true;
        private String actionLabel;
        private String subtitle;

        private Builder(final String id, final String name) {
            this.id = id;
            this.name = name;
        }

        /// Sets the optional Skin drawable key for the item's icon.
        public Builder iconKey(final String iconKey) {
            this.iconKey = iconKey;
            return this;
        }

        /// Sets the optional fallback glyph/badge text when no drawable icon resolves.
        public Builder iconGlyph(final String iconGlyph) {
            this.iconGlyph = iconGlyph;
            return this;
        }

        /// Sets whether this entry is configured and selectable ({@code true}) or
        /// requires setup action ({@code false}). Defaults to {@code true}.
        public Builder configured(final boolean configured) {
            this.configured = configured;
            return this;
        }

        /// Sets the optional action label shown for unconfigured entries.
        public Builder actionLabel(final String actionLabel) {
            this.actionLabel = actionLabel;
            return this;
        }

        /// Sets the optional secondary line displayed in the chooser row.
        public Builder subtitle(final String subtitle) {
            this.subtitle = subtitle;
            return this;
        }

        /// Builds and validates the immutable {@link BoardSwitchItem}.
        public BoardSwitchItem build() {
            return new BoardSwitchItem(this);
        }
    }
}
