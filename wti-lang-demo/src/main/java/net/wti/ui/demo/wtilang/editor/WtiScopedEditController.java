package net.wti.ui.demo.wtilang.editor;

import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;

/// Headless controller coordinating scoped embed-body editing, live scratch validation,
/// revision-safe drafts/undo, and atomic UTF-8 persistence.
///
/// Never mutates the active document source or persisted store until {@link #save(String)}
/// passes revision, parse, and structural-continuity checks.
public final class WtiScopedEditController {

    private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();

    /// Internal result of validating a candidate body splice against parser and locator.
    private static final class ScratchValidation {

        private final WtiSaveOutcome.Status status;
        private final String newSource;
        private final String newRevision;
        private final WtiDocResult parsedResult;
        private final WtiRegionLookupResult regions;
        private final WtiDocFailure failure;
        private final String message;

        private ScratchValidation(
                WtiSaveOutcome.Status status,
                String newSource,
                String newRevision,
                WtiDocResult parsedResult,
                WtiRegionLookupResult regions,
                WtiDocFailure failure,
                String message) {
            this.status = status;
            this.newSource = newSource;
            this.newRevision = newRevision;
            this.parsedResult = parsedResult;
            this.regions = regions;
            this.failure = failure;
            this.message = message == null ? "" : message;
        }

        private static ScratchValidation valid(
                String newSource,
                String newRevision,
                WtiDocResult parsedResult,
                WtiRegionLookupResult regions) {
            return new ScratchValidation(
                    WtiSaveOutcome.Status.SAVED,
                    newSource,
                    newRevision,
                    parsedResult,
                    regions,
                    null,
                    "");
        }

        private static ScratchValidation parseFailure(
                WtiDocResult parsedResult,
                WtiDocFailure failure,
                String message) {
            return new ScratchValidation(
                    WtiSaveOutcome.Status.REJECTED_PARSE_FAILURE,
                    null,
                    null,
                    parsedResult,
                    null,
                    failure,
                    message);
        }

        private static ScratchValidation structuralMismatch(String message) {
            return new ScratchValidation(
                    WtiSaveOutcome.Status.REJECTED_STRUCTURAL_MISMATCH,
                    null,
                    null,
                    null,
                    null,
                    null,
                    message);
        }

        private boolean isValid() {
            return status == WtiSaveOutcome.Status.SAVED;
        }
    }

    private final WtiDocSource docSource;
    private final WtiRegionLocator locator;
    private final WtiDocumentStore store;
    private final WtiRegionDraftStore draftStore;

    private String currentDocumentId;
    private String currentRevision;
    private String currentSource;
    private WtiDocResult currentResult;
    private WtiRegionLookupResult currentRegions;
    private String activeAddress;
    private String lastReconcileWarning;
    private String lastErrorMessage;

    /// Creates a controller backed by `docSource`, `locator`, and `store`.
    public WtiScopedEditController(
            WtiDocSource docSource,
            WtiRegionLocator locator,
            WtiDocumentStore store) {
        this(docSource, locator, store, new WtiRegionDraftStore());
    }

    /// Creates a controller with an explicit {@link WtiRegionDraftStore}.
    public WtiScopedEditController(
            WtiDocSource docSource,
            WtiRegionLocator locator,
            WtiDocumentStore store,
            WtiRegionDraftStore draftStore) {
        if (docSource == null) {
            throw new IllegalArgumentException("docSource must not be null");
        }
        if (locator == null) {
            throw new IllegalArgumentException("locator must not be null");
        }
        if (store == null) {
            throw new IllegalArgumentException("store must not be null");
        }
        if (draftStore == null) {
            throw new IllegalArgumentException("draftStore must not be null");
        }
        this.docSource = docSource;
        this.locator = locator;
        this.store = store;
        this.draftStore = draftStore;
        this.lastReconcileWarning = "";
        this.lastErrorMessage = "";
    }

    /// Computes the canonical revision identifier (`documentId + "@" + sha256Hex(sourceText)`).
    public static String computeRevision(String documentId, String sourceText) {
        if (documentId == null || documentId.isEmpty()) {
            throw new IllegalArgumentException("documentId must not be null or empty");
        }
        final String exact = sourceText == null ? "" : sourceText;
        return documentId + "@" + sha256Hex(exact);
    }

    /// Loads `sourceText` verbatim for `documentId`, parses it, locates editable regions, and
    /// reconciles any prior drafts for the same document across a revision change.
    public WtiRegionLookupResult loadDocument(String documentId, String sourceText) {
        if (documentId == null || documentId.isEmpty()) {
            throw new IllegalArgumentException("documentId must not be null or empty");
        }
        final String exactSource = sourceText == null ? "" : sourceText;
        final String newRevision = computeRevision(documentId, exactSource);
        final String oldDocumentId = this.currentDocumentId;
        final String oldRevision = this.currentRevision;

        final WtiDocResult result = docSource.parse(newRevision, exactSource);
        if (result == null) {
            throw new IllegalStateException("WtiDocSource returned null for revision " + newRevision);
        }

        final WtiRegionLookupResult regions;
        if (result.isSuccess()) {
            final WtiRegionLookupResult located = locator.locate(
                    documentId,
                    newRevision,
                    exactSource,
                    result.getDoc());
            regions = located == null
                    ? WtiRegionLookupResult.unmapped("Region locator returned null.")
                    : located;
        } else {
            regions = WtiRegionLookupResult.unmapped(formatParseFailureMessage(result.getFailure()));
        }

        if (oldRevision != null && !oldRevision.equals(newRevision)) {
            if (documentId.equals(oldDocumentId)) {
                final WtiRegionDraftStore.ReconcileResult reconciled = draftStore.reconcileRevision(
                        oldRevision,
                        newRevision,
                        regions,
                        null);
                this.lastReconcileWarning = reconciled.getSummaryWarning();
                if (this.activeAddress != null && draftStore.get(newRevision, this.activeAddress) == null) {
                    this.activeAddress = null;
                }
            } else {
                this.lastReconcileWarning = "";
                this.activeAddress = null;
            }
        } else {
            this.lastReconcileWarning = "";
            if (this.activeAddress != null && regions.findByAddress(this.activeAddress) == null) {
                this.activeAddress = null;
            }
        }

        this.currentDocumentId = documentId;
        this.currentRevision = newRevision;
        this.currentSource = exactSource;
        this.currentResult = result;
        this.currentRegions = regions;
        this.lastErrorMessage = result.isSuccess() ? "" : formatParseFailureMessage(result.getFailure());
        return regions;
    }

    /// Opens `address` for scoped editing, restoring any existing draft (including draft text,
    /// caret, scroll position, and undo stack) for `(currentRevision, address)`.
    ///
    /// Returns `null` and records a clear error message if the region lookup is unmapped or
    /// ambiguous, or if `address` is missing.
    public WtiRegionDraft openRegion(String address) {
        if (currentRevision == null || currentRegions == null) {
            this.lastErrorMessage = "No document is currently loaded.";
            return null;
        }
        if (!currentRegions.isResolved()) {
            this.lastErrorMessage = "Cannot open region '" + address + "': lookup status is "
                    + currentRegions.getStatus()
                    + (currentRegions.getReason().isEmpty() ? "" : " (" + currentRegions.getReason() + ")")
                    + ".";
            return null;
        }
        if (address == null || address.isEmpty()) {
            this.lastErrorMessage = "Region address must not be empty.";
            return null;
        }
        final WtiEditableRegion target = currentRegions.findByAddress(address);
        if (target == null) {
            this.lastErrorMessage = "No editable region found at address '" + address + "'.";
            return null;
        }

        WtiRegionDraft draft = draftStore.get(currentRevision, address);
        if (draft == null) {
            draft = new WtiRegionDraft(target);
            draftStore.put(draft);
        }
        this.activeAddress = address;
        this.lastErrorMessage = "";
        return draft;
    }

    /// Reopens a previously opened or collapsed region at `address`, restoring its exact draft,
    /// caret, scroll position, and undo history.
    public WtiRegionDraft reopenRegion(String address) {
        return openRegion(address);
    }

    /// Updates the active draft text, caret, and scroll position, records an undo snapshot, and
    /// runs live scratch validation against the spliced candidate document.
    ///
    /// On parse or structural failure, keeps the draft open and intact while recording the
    /// {@link WtiDocFailure} or structural error message on the draft.
    public WtiRegionDraft updateDraft(String newText, int caretPosition, float scrollY) {
        final WtiEditableRegion target = getActiveRegion();
        final WtiRegionDraft draft = getActiveDraft();
        if (target == null || draft == null) {
            this.lastErrorMessage = "No active region is open.";
            return null;
        }
        final String candidateText = newText == null ? "" : newText;
        draft.getUndoStack().record(candidateText, caretPosition);
        draft.setDraftText(candidateText);
        draft.setCaretPosition(caretPosition);
        draft.setScrollY(scrollY);

        applyScratchValidation(draft, validateCandidateBody(target, candidateText));
        return draft;
    }

    /// Undoes one step in the active draft's {@link WtiUndoStack} and re-runs scratch validation.
    public boolean undo() {
        final WtiEditableRegion target = getActiveRegion();
        final WtiRegionDraft draft = getActiveDraft();
        if (target == null || draft == null || !draft.getUndoStack().canUndo()) {
            return false;
        }
        final WtiUndoStack.Snapshot restored = draft.getUndoStack().undo();
        if (restored == null) {
            return false;
        }
        draft.setDraftText(restored.getText());
        draft.setCaretPosition(restored.getCaretPosition());
        applyScratchValidation(draft, validateCandidateBody(target, restored.getText()));
        return true;
    }

    /// Redoes one step in the active draft's {@link WtiUndoStack} and re-runs scratch validation.
    public boolean redo() {
        final WtiEditableRegion target = getActiveRegion();
        final WtiRegionDraft draft = getActiveDraft();
        if (target == null || draft == null || !draft.getUndoStack().canRedo()) {
            return false;
        }
        final WtiUndoStack.Snapshot restored = draft.getUndoStack().redo();
        if (restored == null) {
            return false;
        }
        draft.setDraftText(restored.getText());
        draft.setCaretPosition(restored.getCaretPosition());
        applyScratchValidation(draft, validateCandidateBody(target, restored.getText()));
        return true;
    }

    /// Persists caret and scroll position under `(currentRevision, activeAddress)` and clears
    /// `activeAddress` without discarding the draft or its undo history.
    public boolean collapseActiveRegion(int caretPosition, float scrollY) {
        if (activeAddress == null || currentRevision == null) {
            return false;
        }
        final WtiRegionDraft draft = draftStore.get(currentRevision, activeAddress);
        if (draft != null) {
            draft.setCaretPosition(caretPosition);
            draft.setScrollY(scrollY);
            draftStore.put(draft);
        }
        this.activeAddress = null;
        return true;
    }

    /// Validates and atomically saves the active dirty draft when `expectedRevision` matches
    /// {@link #getCurrentRevision()}.
    ///
    /// Keeps the draft intact on every rejection status and never modifies the store or
    /// `currentSource` unless validation and persistence both succeed.
    public WtiSaveOutcome save(String expectedRevision) {
        if (currentRevision == null || !currentRevision.equals(expectedRevision)) {
            return WtiSaveOutcome.staleRevision(
                    "Stale revision: expected '" + expectedRevision + "', current is '" + currentRevision + "'.");
        }
        final WtiRegionDraft draft = getActiveDraft();
        if (draft == null || !draft.isDirty()) {
            return WtiSaveOutcome.noChanges("No active dirty draft to save.");
        }
        if (currentRegions == null || !currentRegions.isResolved()) {
            final String reason = currentRegions == null
                    ? "No resolved regions available."
                    : "Region lookup status is " + currentRegions.getStatus()
                    + (currentRegions.getReason().isEmpty() ? "" : ": " + currentRegions.getReason());
            return WtiSaveOutcome.ambiguousRegion(reason);
        }
        final WtiEditableRegion target = currentRegions.findByAddress(activeAddress);
        if (target == null) {
            return WtiSaveOutcome.ambiguousRegion(
                    "Active region '" + activeAddress + "' is missing from resolved regions.");
        }

        final ScratchValidation validation = validateCandidateBody(target, draft.getDraftText());
        applyScratchValidation(draft, validation);
        if (validation.status == WtiSaveOutcome.Status.REJECTED_PARSE_FAILURE) {
            return WtiSaveOutcome.parseFailure(
                    validation.parsedResult,
                    validation.failure,
                    validation.message);
        }
        if (validation.status == WtiSaveOutcome.Status.REJECTED_STRUCTURAL_MISMATCH) {
            return WtiSaveOutcome.structuralMismatch(validation.message);
        }

        final byte[] utf8Bytes = validation.newSource.getBytes(StandardCharsets.UTF_8);
        try {
            store.save(currentDocumentId, validation.newRevision, utf8Bytes);
        } catch (IOException e) {
            final String message = "Failed to persist document '" + currentDocumentId + "': " + e.getMessage();
            draft.setLastFailure(null);
            draft.setLastErrorMessage(message);
            return WtiSaveOutcome.ioError(message);
        }

        final String oldRevision = this.currentRevision;
        final String savedAddress = target.getAddress();
        this.currentSource = validation.newSource;
        this.currentRevision = validation.newRevision;
        this.currentResult = validation.parsedResult;
        this.currentRegions = validation.regions;

        final WtiRegionDraftStore.ReconcileResult reconciled = draftStore.reconcileRevision(
                oldRevision,
                validation.newRevision,
                validation.regions,
                savedAddress,
                target);
        this.lastReconcileWarning = reconciled.getSummaryWarning();

        final WtiRegionDraft rebound = draftStore.get(validation.newRevision, savedAddress);
        if (rebound != null) {
            rebound.setLastFailure(null);
            rebound.setLastErrorMessage("");
        }
        this.lastErrorMessage = "";

        return WtiSaveOutcome.saved(
                validation.newSource,
                validation.newRevision,
                validation.parsedResult,
                "Saved region '" + savedAddress + "'.");
    }

    /// Reloads raw UTF-8 bytes for {@link #getCurrentDocumentId()} from {@link WtiDocumentStore}
    /// and passes them through {@link #loadDocument(String, String)}.
    ///
    /// @return true if a document existed and was loaded cleanly; false if missing or unreadable
    public boolean reopenFromStore() {
        return reopenFromStore(currentDocumentId);
    }

    /// Reloads raw UTF-8 bytes for `documentId` from {@link WtiDocumentStore} and passes them
    /// through {@link #loadDocument(String, String)}.
    ///
    /// @return true if a document existed and was loaded cleanly; false if missing or unreadable
    public boolean reopenFromStore(String documentId) {
        if (documentId == null || documentId.isEmpty()) {
            this.lastErrorMessage = "Cannot reopen from store: documentId is empty.";
            return false;
        }
        final byte[] bytes;
        try {
            bytes = store.load(documentId);
        } catch (IOException e) {
            this.lastErrorMessage = "Failed to load document '" + documentId + "' from store: " + e.getMessage();
            return false;
        }
        if (bytes == null) {
            this.lastErrorMessage = "";
            return false;
        }
        final String exactSource = new String(bytes, StandardCharsets.UTF_8);
        loadDocument(documentId, exactSource);
        return true;
    }

    public String getCurrentDocumentId() {
        return currentDocumentId;
    }

    public String getCurrentRevision() {
        return currentRevision;
    }

    public String getCurrentSource() {
        return currentSource;
    }

    public WtiDocResult getCurrentResult() {
        return currentResult;
    }

    public WtiRegionLookupResult getCurrentRegions() {
        return currentRegions;
    }

    public String getActiveAddress() {
        return activeAddress;
    }

    /// Returns the resolved {@link WtiEditableRegion} for the active region, or `null` if closed.
    public WtiEditableRegion getActiveRegion() {
        if (activeAddress == null || currentRegions == null) {
            return null;
        }
        return currentRegions.findByAddress(activeAddress);
    }

    /// Returns the {@link WtiRegionDraft} for the active `(currentRevision, activeAddress)`, or `null`.
    public WtiRegionDraft getActiveDraft() {
        if (activeAddress == null || currentRevision == null) {
            return null;
        }
        return draftStore.get(currentRevision, activeAddress);
    }

    /// Returns true when an active region is currently open with a valid draft.
    public boolean isRegionOpen() {
        return activeAddress != null && getActiveDraft() != null;
    }

    public String getLastReconcileWarning() {
        return lastReconcileWarning;
    }

    public String getLastErrorMessage() {
        return lastErrorMessage;
    }

    public WtiRegionDraftStore getDraftStore() {
        return draftStore;
    }

    /// Splices `candidateBody` into `currentSource`, parses the candidate document, locates
    /// regions, and verifies exact structural continuity with `currentRegions`.
    private ScratchValidation validateCandidateBody(WtiEditableRegion target, String candidateBody) {
        final String candidateSource;
        try {
            candidateSource = target.getBodySpan().splice(currentSource, candidateBody);
        } catch (IllegalArgumentException e) {
            return ScratchValidation.structuralMismatch(
                    "Invalid source span splice for region '" + target.getAddress() + "': " + e.getMessage());
        }

        final String candidateRevision = computeRevision(currentDocumentId, candidateSource);
        final WtiDocResult parsedResult = docSource.parse(candidateRevision, candidateSource);
        if (parsedResult == null) {
            final WtiDocFailure failure = new WtiDocFailure("Parser returned null.", 0, 0);
            return ScratchValidation.parseFailure(null, failure, failure.getMessage());
        }
        if (!parsedResult.isSuccess()) {
            final WtiDocFailure failure = parsedResult.getFailure();
            return ScratchValidation.parseFailure(parsedResult, failure, formatParseFailureMessage(failure));
        }

        final WtiRegionLookupResult candidateRegions = locator.locate(
                currentDocumentId,
                candidateRevision,
                candidateSource,
                parsedResult.getDoc());
        if (candidateRegions == null || !candidateRegions.isResolved()) {
            final String reason = candidateRegions == null
                    ? "Region locator returned null."
                    : candidateRegions.getStatus()
                    + (candidateRegions.getReason().isEmpty() ? "" : ": " + candidateRegions.getReason());
            return ScratchValidation.structuralMismatch(
                    "Edit broke document region structure (" + reason + ").");
        }

        final List<WtiEditableRegion> baselineList = currentRegions.getRegions();
        final List<WtiEditableRegion> candidateList = candidateRegions.getRegions();
        if (candidateList.size() != baselineList.size()) {
            return ScratchValidation.structuralMismatch(
                    "Edit altered embed count from " + baselineList.size()
                            + " to " + candidateList.size() + ".");
        }

        final WtiEditableRegion candidateTarget = candidateRegions.findByAddress(target.getAddress());
        if (candidateTarget == null || !target.isSameTarget(candidateTarget)) {
            return ScratchValidation.structuralMismatch(
                    "Edit altered target embed identity at '" + target.getAddress() + "'.");
        }

        for (int i = 0; i < baselineList.size(); i++) {
            final WtiEditableRegion baselineRegion = baselineList.get(i);
            final WtiEditableRegion candidateRegion = candidateList.get(i);
            if (!baselineRegion.isSameTarget(candidateRegion)) {
                return ScratchValidation.structuralMismatch(
                        "Edit shifted or altered embed structure at '" + baselineRegion.getAddress() + "'.");
            }
        }

        // Verify the spliced body stayed strictly bounded by the original body start and new length.
        final int expectedStart = target.getBodySpan().getStart();
        final int expectedEnd = expectedStart + candidateBody.length();
        if (candidateTarget.getBodySpan().getStart() != expectedStart
                || candidateTarget.getBodySpan().getEnd() != expectedEnd
                || !candidateBody.equals(candidateTarget.getBodyText())) {
            return ScratchValidation.structuralMismatch(
                    "Edit escaped embed body boundaries at '" + target.getAddress() + "'.");
        }

        return ScratchValidation.valid(candidateSource, candidateRevision, parsedResult, candidateRegions);
    }

    private static void applyScratchValidation(WtiRegionDraft draft, ScratchValidation validation) {
        if (validation.isValid()) {
            draft.setLastFailure(null);
            draft.setLastErrorMessage("");
        } else {
            draft.setLastFailure(validation.failure);
            draft.setLastErrorMessage(validation.message);
        }
    }

    private static String formatParseFailureMessage(WtiDocFailure failure) {
        if (failure == null) {
            return "Document failed to parse.";
        }
        final String base = failure.getMessage().isEmpty()
                ? "Document failed to parse."
                : failure.getMessage();
        if (failure.getLine() > 0) {
            if (failure.getColumn() > 0) {
                return "Line " + failure.getLine() + ", column " + failure.getColumn() + ": " + base;
            }
            return "Line " + failure.getLine() + ": " + base;
        }
        return base;
    }

    private static String sha256Hex(String text) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] bytes = digest.digest(text.getBytes(StandardCharsets.UTF_8));
            final char[] hex = new char[bytes.length * 2];
            for (int i = 0; i < bytes.length; i++) {
                final int value = bytes[i] & 0xFF;
                hex[i * 2] = HEX_DIGITS[value >>> 4];
                hex[i * 2 + 1] = HEX_DIGITS[value & 0x0F];
            }
            return new String(hex);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 MessageDigest unavailable", e);
        }
    }
}
