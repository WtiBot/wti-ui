package net.wti.ui.demo.wtilang.editor;

import net.wti.ui.components.wti.doc.WtiDocPath;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/// Revision-scoped store of {@link WtiRegionDraft} instances keyed strictly by `(revision, address)`.
///
/// Drafts are never indexed by `address` alone so a revision transition can never silently
/// reattach an old draft to a shifted or renamed embed slot.
public final class WtiRegionDraftStore {

    /// Composite key enforcing strict `(revision, address)` draft isolation.
    private static final class DraftKey {

        private final String revision;
        private final String address;

        private DraftKey(String revision, String address) {
            this.revision = revision;
            this.address = address;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof DraftKey)) {
                return false;
            }
            final DraftKey other = (DraftKey) o;
            return revision.equals(other.revision) && address.equals(other.address);
        }

        @Override
        public int hashCode() {
            return Objects.hash(revision, address);
        }
    }

    /// Outcome of reconciling all drafts from `oldRevision` onto `newRevision`.
    public static final class ReconcileResult {

        private final List<String> reboundAddresses;
        private final List<String> droppedAddresses;
        private final List<String> droppedWarnings;

        /// Creates an immutable reconciliation summary.
        public ReconcileResult(
                List<String> reboundAddresses,
                List<String> droppedAddresses,
                List<String> droppedWarnings) {
            this.reboundAddresses = Collections.unmodifiableList(new ArrayList<String>(reboundAddresses));
            this.droppedAddresses = Collections.unmodifiableList(new ArrayList<String>(droppedAddresses));
            this.droppedWarnings = Collections.unmodifiableList(new ArrayList<String>(droppedWarnings));
        }

        public List<String> getReboundAddresses() {
            return reboundAddresses;
        }

        public List<String> getDroppedAddresses() {
            return droppedAddresses;
        }

        public List<String> getDroppedWarnings() {
            return droppedWarnings;
        }

        public boolean hasWarnings() {
            return !droppedWarnings.isEmpty();
        }

        /// Returns all dropped-draft warnings joined into one message, or empty string if none.
        public String getSummaryWarning() {
            if (droppedWarnings.isEmpty()) {
                return "";
            }
            final StringBuilder joined = new StringBuilder();
            for (int i = 0; i < droppedWarnings.size(); i++) {
                if (i > 0) {
                    joined.append('\n');
                }
                joined.append(droppedWarnings.get(i));
            }
            return joined.toString();
        }
    }

    private final Map<DraftKey, WtiRegionDraft> drafts = new LinkedHashMap<DraftKey, WtiRegionDraft>();

    /// Returns the draft stored under `(revision, address)`, or `null` if absent.
    public WtiRegionDraft get(String revision, String address) {
        if (revision == null || address == null) {
            return null;
        }
        return drafts.get(new DraftKey(revision, address));
    }

    /// Stores `draft` under its composite `(draft.getRevision(), draft.getAddress())` key.
    public void put(WtiRegionDraft draft) {
        if (draft == null) {
            throw new IllegalArgumentException("draft must not be null");
        }
        drafts.put(new DraftKey(draft.getRevision(), draft.getAddress()), draft);
    }

    /// Removes and returns the draft under `(revision, address)`, or `null` if absent.
    public WtiRegionDraft remove(String revision, String address) {
        if (revision == null || address == null) {
            return null;
        }
        return drafts.remove(new DraftKey(revision, address));
    }

    /// Returns true if any draft stored under `revision` has unsaved edits.
    public boolean hasDirtyDrafts(String revision) {
        if (revision == null) {
            return false;
        }
        for (Map.Entry<DraftKey, WtiRegionDraft> entry : drafts.entrySet()) {
            if (revision.equals(entry.getKey().revision) && entry.getValue().isDirty()) {
                return true;
            }
        }
        return false;
    }

    /// Discards all stored drafts across all revisions.
    public void clear() {
        drafts.clear();
    }

    /// Reconciles all drafts anchored to `oldRevision` onto `newRevision`.
    ///
    /// For an exact in-body save on `savedAddress`, the saved draft is rebound to
    /// `(newRevision, savedAddress)` with updated `originalBody` if `newRegions` proves exact
    /// target continuity (`inline`, `small`, `label`, `docPath`, `address`). Every other draft
    /// on `oldRevision` whose 1:1 `(address, docPath)` continuity and body baseline cannot be
    /// proven in `newRegions` is dropped with an explicit warning.
    public ReconcileResult reconcileRevision(
            String oldRevision,
            String newRevision,
            WtiRegionLookupResult newRegions,
            String savedAddress) {
        return reconcileRevision(oldRevision, newRevision, newRegions, savedAddress, null);
    }

    /// Reconciles all drafts anchored to `oldRevision` onto `newRevision`, additionally
    /// verifying `oldSavedRegion.isSameTarget(...)` when `oldSavedRegion` is provided.
    public ReconcileResult reconcileRevision(
            String oldRevision,
            String newRevision,
            WtiRegionLookupResult newRegions,
            String savedAddress,
            WtiEditableRegion oldSavedRegion) {
        if (oldRevision == null || oldRevision.isEmpty()) {
            throw new IllegalArgumentException("oldRevision must not be null or empty");
        }
        if (newRevision == null || newRevision.isEmpty()) {
            throw new IllegalArgumentException("newRevision must not be null or empty");
        }
        if (oldRevision.equals(newRevision)) {
            return new ReconcileResult(
                    Collections.<String>emptyList(),
                    Collections.<String>emptyList(),
                    Collections.<String>emptyList());
        }

        final List<WtiRegionDraft> oldDrafts = detachDraftsForRevision(oldRevision);
        final List<String> rebound = new ArrayList<String>();
        final List<String> dropped = new ArrayList<String>();
        final List<String> warnings = new ArrayList<String>();

        for (int i = 0; i < oldDrafts.size(); i++) {
            final WtiRegionDraft draft = oldDrafts.get(i);
            final String address = draft.getAddress();
            final WtiEditableRegion matched = findProvenMatch(
                    draft,
                    newRevision,
                    newRegions,
                    savedAddress,
                    oldSavedRegion);
            if (matched != null) {
                draft.rebindToRevision(newRevision, matched.getBodyText());
                put(draft);
                rebound.add(address);
            } else {
                dropped.add(address);
                warnings.add(buildDroppedWarning(draft, newRegions));
            }
        }

        return new ReconcileResult(rebound, dropped, warnings);
    }

    private List<WtiRegionDraft> detachDraftsForRevision(String revision) {
        final List<WtiRegionDraft> detached = new ArrayList<WtiRegionDraft>();
        final Iterator<Map.Entry<DraftKey, WtiRegionDraft>> iterator = drafts.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<DraftKey, WtiRegionDraft> entry = iterator.next();
            if (revision.equals(entry.getKey().revision)) {
                detached.add(entry.getValue());
                iterator.remove();
            }
        }
        return detached;
    }

    /// Returns the matching region in `newRegions` only when 1:1 target continuity is proven.
    private WtiEditableRegion findProvenMatch(
            WtiRegionDraft draft,
            String newRevision,
            WtiRegionLookupResult newRegions,
            String savedAddress,
            WtiEditableRegion oldSavedRegion) {
        if (newRegions == null || !newRegions.isResolved()) {
            return null;
        }
        final String address = draft.getAddress();
        final WtiEditableRegion candidate = newRegions.findByAddress(address);
        if (candidate == null || !newRevision.equals(candidate.getRevision())) {
            return null;
        }
        if (countByAddress(newRegions, address) != 1 || countByDocPath(newRegions, draft.getDocPath()) != 1) {
            return null;
        }
        if (!draft.matchesTarget(candidate)) {
            return null;
        }
        final boolean isSavedRegion = savedAddress != null && savedAddress.equals(address);
        if (isSavedRegion) {
            if (oldSavedRegion != null && !oldSavedRegion.isSameTarget(candidate)) {
                return null;
            }
            return candidate;
        }
        // Non-saved drafts can survive a revision change only if their original body stayed untouched.
        if (!draft.getOriginalBody().equals(candidate.getBodyText())) {
            return null;
        }
        return candidate;
    }

    private static int countByAddress(WtiRegionLookupResult regions, String address) {
        int count = 0;
        final List<WtiEditableRegion> list = regions.getRegions();
        for (int i = 0; i < list.size(); i++) {
            if (address.equals(list.get(i).getAddress())) {
                count++;
            }
        }
        return count;
    }

    private static int countByDocPath(WtiRegionLookupResult regions, WtiDocPath docPath) {
        int count = 0;
        final List<WtiEditableRegion> list = regions.getRegions();
        for (int i = 0; i < list.size(); i++) {
            if (docPath.equals(list.get(i).getDocPath())) {
                count++;
            }
        }
        return count;
    }

    private static String buildDroppedWarning(WtiRegionDraft draft, WtiRegionLookupResult newRegions) {
        final String statusNote;
        if (newRegions == null) {
            statusNote = "target revision regions are unavailable";
        } else if (!newRegions.isResolved()) {
            statusNote = "target revision lookup status is " + newRegions.getStatus();
        } else {
            statusNote = "region shifted or changed identity in the new revision";
        }
        final String dirtyNote = draft.isDirty() ? " (unsaved draft edits discarded)" : "";
        return "Dropped draft for '" + draft.getAddress() + "' at " + draft.getDocPath()
                + ": " + statusNote + dirtyNote + ".";
    }
}
