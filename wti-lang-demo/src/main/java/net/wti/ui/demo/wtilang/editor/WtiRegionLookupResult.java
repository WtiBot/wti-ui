package net.wti.ui.demo.wtilang.editor;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Typed result of locating editable embed regions for one exact document revision.
public final class WtiRegionLookupResult {

    /// Classification of a region-mapping attempt.
    public enum Status {
        RESOLVED,
        UNMAPPED,
        AMBIGUOUS,
        STALE_REVISION
    }

    private final Status status;
    private final List<WtiEditableRegion> regions;
    private final String reason;

    private WtiRegionLookupResult(Status status, List<WtiEditableRegion> regions, String reason) {
        this.status = status;
        this.regions = regions;
        this.reason = reason == null ? "" : reason;
    }

    public static WtiRegionLookupResult resolved(List<WtiEditableRegion> regions) {
        if (regions == null) {
            throw new IllegalArgumentException("regions must not be null");
        }
        return new WtiRegionLookupResult(
                Status.RESOLVED,
                Collections.unmodifiableList(new ArrayList<WtiEditableRegion>(regions)),
                "");
    }

    public static WtiRegionLookupResult unmapped(String reason) {
        return new WtiRegionLookupResult(
                Status.UNMAPPED,
                Collections.<WtiEditableRegion>emptyList(),
                reason);
    }

    public static WtiRegionLookupResult ambiguous(String reason) {
        return new WtiRegionLookupResult(
                Status.AMBIGUOUS,
                Collections.<WtiEditableRegion>emptyList(),
                reason);
    }

    public static WtiRegionLookupResult staleRevision(String reason) {
        return new WtiRegionLookupResult(
                Status.STALE_REVISION,
                Collections.<WtiEditableRegion>emptyList(),
                reason);
    }

    public Status getStatus() {
        return status;
    }

    public boolean isResolved() {
        return status == Status.RESOLVED;
    }

    public List<WtiEditableRegion> getRegions() {
        return regions;
    }

    public String getReason() {
        return reason;
    }

    /// Finds the region matching `address`, or returns `null` if not resolved or absent.
    public WtiEditableRegion findByAddress(String address) {
        if (address == null || status != Status.RESOLVED) {
            return null;
        }
        for (int i = 0; i < regions.size(); i++) {
            final WtiEditableRegion region = regions.get(i);
            if (address.equals(region.getAddress())) {
                return region;
            }
        }
        return null;
    }
}
