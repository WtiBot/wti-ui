package net.wti.ui.demo.wtilang.live.model;

/// Display suggestion shown in the non-stealing {@code [label]} link editor popover.
///
/// Display metadata is intentionally separate from durable {@link WtiLinkBinding} identity.
public final class WtiLinkSuggestion {

    public enum Kind {
        DOCUMENT,
        ANCHOR,
        EXTERNAL_URL,
        ACTION_RESERVED,
        EMBED_VARIANT
    }

    private final Kind kind;
    private final String id;
    private final String displayTitle;
    private final String subtitle;
    private final String targetText;
    private final WtiEmbedVariant embedVariant;
    private final WtiLinkBinding binding;
    private final String availabilityReason;
    private final Object queryOrigin;

    public WtiLinkSuggestion(
            Kind kind,
            String id,
            String displayTitle,
            String subtitle,
            String targetText,
            WtiEmbedVariant embedVariant,
            WtiLinkBinding binding,
            String availabilityReason) {
        this(kind, id, displayTitle, subtitle, targetText, embedVariant, binding, availabilityReason, null);
    }

    private WtiLinkSuggestion(
            Kind kind, String id, String displayTitle, String subtitle, String targetText,
            WtiEmbedVariant embedVariant, WtiLinkBinding binding, String availabilityReason, Object queryOrigin) {
        if (kind == null) {
            throw new IllegalArgumentException("kind must not be null");
        }
        this.kind = kind;
        this.id = safe(id);
        this.displayTitle = safe(displayTitle);
        this.subtitle = safe(subtitle);
        this.targetText = safe(targetText);
        this.embedVariant = embedVariant;
        this.binding = binding;
        this.availabilityReason = safe(availabilityReason);
        this.queryOrigin = queryOrigin;
    }

    /// Providers can reuse a catalog entry. Give each displayed row its own query provenance.
    WtiLinkSuggestion forQuery(Object origin) {
        return new WtiLinkSuggestion(kind, id, displayTitle, subtitle, targetText,
                embedVariant, binding, availabilityReason, origin);
    }

    boolean isFrom(Object origin) {
        return queryOrigin == origin;
    }

    public static WtiLinkSuggestion forEmbedVariant(WtiEmbedVariant variant, String rawLabel) {
        return new WtiLinkSuggestion(
                Kind.EMBED_VARIANT,
                "variant:" + variant.name(),
                variant.getDisplayName() + "  " + variant.formatHeader(rawLabel),
                variant.getBadge(),
                "",
                variant,
                null,
                "");
    }

    public static WtiLinkSuggestion forDocument(
            String id,
            String displayTitle,
            String targetText,
            WtiLinkBinding binding) {
        final String reason = binding == null ? "" : binding.getAvailabilityReason();
        final String subtitle = reason.isEmpty() ? targetText : reason;
        return new WtiLinkSuggestion(
                Kind.DOCUMENT,
                id,
                displayTitle,
                subtitle,
                targetText,
                null,
                binding,
                reason);
    }

    public static WtiLinkSuggestion forAnchor(String headingText, String anchorTarget) {
        return new WtiLinkSuggestion(
                Kind.ANCHOR,
                "anchor:" + anchorTarget,
                headingText,
                "Heading in current doc",
                anchorTarget,
                null,
                null,
                "");
    }

    public static WtiLinkSuggestion forExternalUrl(String url) {
        return new WtiLinkSuggestion(
                Kind.EXTERNAL_URL,
                "url:" + url,
                url,
                "External URL (inert in editor)",
                url,
                null,
                null,
                "");
    }

    public static WtiLinkSuggestion forReservedAction(String actionTarget) {
        final String target = actionTarget.startsWith("wti:") ? actionTarget : "wti:" + actionTarget;
        return new WtiLinkSuggestion(
                Kind.ACTION_RESERVED,
                "action:" + target,
                target,
                "Reserved wti: action (inert)",
                target,
                null,
                null,
                "Reserved syntax; actions do not execute in the editor.");
    }

    public Kind getKind() {
        return kind;
    }

    public String getId() {
        return id;
    }

    public String getDisplayTitle() {
        return displayTitle;
    }

    public String getSubtitle() {
        return subtitle;
    }

    public String getTargetText() {
        return targetText;
    }

    public WtiEmbedVariant getEmbedVariant() {
        return embedVariant;
    }

    public WtiLinkBinding getBinding() {
        return binding;
    }

    public String getAvailabilityReason() {
        return availabilityReason;
    }

    public boolean isUnavailable() {
        return !availabilityReason.isEmpty() && kind == Kind.DOCUMENT;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
