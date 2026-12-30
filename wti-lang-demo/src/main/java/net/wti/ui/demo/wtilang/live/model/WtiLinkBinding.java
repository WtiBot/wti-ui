package net.wti.ui.demo.wtilang.live.model;

/// Durable link binding contract aligned with XApi {@code ModelKey} semantics (Sys PR #119).
///
/// Separate from display suggestions: never uses heading text, source offsets, list indexes,
/// or parser track IDs as persisted identity. Missing or revoked pins keep their original
/// revision and surface an explicit reason rather than substituting the latest revision.
public final class WtiLinkBinding {

    public enum Availability {
        AVAILABLE,
        UNAVAILABLE,
        REVOKED
    }

    private final String namespace;
    private final String kind;
    private final String idType;
    private final String idValue;
    private final String parentKey;
    private final String revisionPin;
    private final String anchorId;
    private final Availability availability;
    private final String availabilityReason;

    public WtiLinkBinding(
            String namespace,
            String kind,
            String idType,
            String idValue,
            String parentKey,
            String revisionPin,
            String anchorId,
            Availability availability,
            String availabilityReason) {
        this.namespace = safe(namespace);
        this.kind = safe(kind);
        this.idType = safe(idType);
        this.idValue = safe(idValue);
        this.parentKey = safe(parentKey);
        this.revisionPin = safe(revisionPin);
        this.anchorId = safe(anchorId);
        this.availability = availability == null ? Availability.UNAVAILABLE : availability;
        this.availabilityReason = safe(availabilityReason);
    }

    public static WtiLinkBinding liveDemoDocument(String idValue) {
        return new WtiLinkBinding(
                "wti-lang-demo",
                "document",
                "string",
                idValue,
                "",
                "",
                "",
                Availability.AVAILABLE,
                "");
    }

    public static WtiLinkBinding pinnedUnavailable(
            String namespace,
            String kind,
            String idType,
            String idValue,
            String parentKey,
            String revisionPin,
            String anchorId,
            Availability availability,
            String reason) {
        return new WtiLinkBinding(
                namespace,
                kind,
                idType,
                idValue,
                parentKey,
                revisionPin,
                anchorId,
                availability == null ? Availability.UNAVAILABLE : availability,
                reason == null || reason.isEmpty() ? "Original unavailable" : reason);
    }

    public String getNamespace() {
        return namespace;
    }

    public String getKind() {
        return kind;
    }

    public String getIdType() {
        return idType;
    }

    public String getIdValue() {
        return idValue;
    }

    public String getParentKey() {
        return parentKey;
    }

    public String getRevisionPin() {
        return revisionPin;
    }

    public String getAnchorId() {
        return anchorId;
    }

    public Availability getAvailability() {
        return availability;
    }

    public String getAvailabilityReason() {
        return availabilityReason;
    }

    public boolean isPinned() {
        return !revisionPin.isEmpty();
    }

    public boolean isAvailable() {
        return availability == Availability.AVAILABLE;
    }

    public String toCanonicalTarget() {
        if (anchorId.isEmpty()) {
            return idValue;
        }
        if (idValue.isEmpty()) {
            return "#" + anchorId;
        }
        return idValue + "#" + anchorId;
    }

    private static String safe(String value) {
        return value == null ? "" : value;
    }
}
