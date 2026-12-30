package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.parse.Reparser;
import de.mocra.cy.lang.parse.TextEdit;
import de.mocra.cy.lang.parse.WtiParser;
import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.LineIndex;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;
import de.mocra.cy.lang.syntax.TextSpan;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.BlockNode;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineLinkSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineStyleSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.JustExitedSide;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentMode;
import net.wti.ui.demo.wtilang.r2.WtiR2DocSource;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/// Authoritative lossless source buffer and editing session over the vendored r2 parser
/// ({@code de.mocra.cy.lang.*}, zero LibGDX dependencies).
///
/// Single owner of the source buffer, {@link WtiLiveUndoStack}, incremental {@link Reparser},
/// and snapshot publishing. Composes {@link WtiEmbedFocusTracker},
/// {@link WtiLinkIntentController}, {@link WtiCitationController}, and stateless
/// {@link WtiDocumentTransform} policies.
public final class WtiLiveEditorSession {

    public enum Direction {
        LEFT,
        RIGHT,
        UP,
        DOWN
    }

    /// Find may advance when nothing was selected, but a refused edit must stay put.
    public enum ReplaceResult {
        REPLACED, NO_MATCH, REFUSED
    }

    public static final class SaveResult {

        private final WtiSaveReceipt receipt;

        private SaveResult(WtiSaveReceipt receipt) {
            this.receipt = receipt;
        }

        public static SaveResult ok(String message) {
            return new SaveResult(new WtiSaveReceipt(WtiSaveReceipt.Status.SAVED, message, "", "", 0));
        }

        public static SaveResult conflict(String message) {
            return new SaveResult(WtiSaveReceipt.conflict(message, ""));
        }

        public static SaveResult invalid(String message) {
            return new SaveResult(WtiSaveReceipt.invalid(message));
        }

        public static SaveResult ioError(String message) {
            return new SaveResult(WtiSaveReceipt.ioError(message));
        }

        /// Exposes the same outcome as the session's save receipt, including READ_ONLY.
        public WtiSaveReceipt.Status getStatus() {
            return receipt.getStatus();
        }

        public boolean isReadOnly() {
            return getStatus() == WtiSaveReceipt.Status.READ_ONLY;
        }

        public boolean isSaved() {
            return receipt.isSuccess();
        }

        public boolean isConflict() {
            return getStatus() == WtiSaveReceipt.Status.CONFLICT;
        }

        public boolean isInvalidSyntax() {
            return getStatus() == WtiSaveReceipt.Status.INVALID_SYNTAX;
        }

        public String getMessage() {
            return receipt.getMessage();
        }
    }

    /// Outcome of settling a bound asynchronous {@link SaveSubmission} acknowledgment.
    public enum SaveAckStatus {
        /// Acknowledged revision matched the current buffer; the session is now clean at that revision.
        APPLIED,
        /// Acknowledged an older submitted revision while newer unsaved edits exist;
        /// the saved baseline advanced to the acknowledged revision while preserving the newer draft as dirty.
        STALE_CONTENT,
        /// Save failed (conflict, syntax, read-only, or I/O error); draft remains dirty.
        FAILED,
        /// Ignored because the token belongs to another editor, a stale binding/document,
        /// a superseded submission, or was already settled.
        STALE_BINDING
    }

    /// Explicit result returned when a host acknowledges or fails a {@link SaveSubmission}.
    public static final class SaveAckResult {

        private final SaveAckStatus status;
        private final WtiSaveReceipt receipt;
        private final String message;

        private SaveAckResult(SaveAckStatus status, WtiSaveReceipt receipt, String message) {
            this.status = status;
            this.receipt = receipt;
            this.message = message == null ? "" : message;
        }

        static SaveAckResult applied(WtiSaveReceipt receipt) {
            return new SaveAckResult(SaveAckStatus.APPLIED, receipt, receipt.getMessage());
        }

        static SaveAckResult staleContent(WtiSaveReceipt receipt, String message) {
            return new SaveAckResult(SaveAckStatus.STALE_CONTENT, receipt, message);
        }

        static SaveAckResult failed(WtiSaveReceipt receipt) {
            return new SaveAckResult(SaveAckStatus.FAILED, receipt, receipt.getMessage());
        }

        static SaveAckResult staleBinding(String message) {
            return new SaveAckResult(SaveAckStatus.STALE_BINDING, null, message);
        }

        public SaveAckStatus getStatus() {
            return status;
        }

        public WtiSaveReceipt getReceipt() {
            return receipt;
        }

        public String getMessage() {
            return message;
        }

        public boolean isAppliedClean() {
            return status == SaveAckStatus.APPLIED;
        }

        public boolean isFailed() {
            return status == SaveAckStatus.FAILED;
        }

        public boolean isStale() {
            return status == SaveAckStatus.STALE_CONTENT || status == SaveAckStatus.STALE_BINDING;
        }

        public boolean isIgnored() {
            return status == SaveAckStatus.STALE_BINDING;
        }
    }

    /// Save submission and single-use acknowledgment token bound to one editor instance,
    /// binding epoch, document ID, and exact submitted source snapshot.
    public static final class SaveSubmission {

        private final WtiLiveEditorSession session;
        private final long bindingEpoch;
        private final Object hostBinding;
        private final long submissionSeq;
        private final String documentId;
        private final String expectedRevision;
        private final String source;
        private final byte[] utf8Bytes;
        private final byte[] lastKnownDiskBytes;
        private final boolean submitted;
        private final WtiSaveReceipt immediateReceipt;
        private boolean settled;

        private SaveSubmission(
                WtiLiveEditorSession session,
                long bindingEpoch,
                Object hostBinding,
                long submissionSeq,
                String documentId,
                String expectedRevision,
                String source,
                byte[] utf8Bytes,
                byte[] lastKnownDiskBytes,
                boolean submitted,
                WtiSaveReceipt immediateReceipt,
                boolean settled) {
            this.session = session;
            this.bindingEpoch = bindingEpoch;
            this.hostBinding = hostBinding;
            this.submissionSeq = submissionSeq;
            this.documentId = documentId == null ? "" : documentId;
            this.expectedRevision = expectedRevision == null ? "" : expectedRevision;
            this.source = source == null ? "" : source;
            this.utf8Bytes = utf8Bytes == null ? new byte[0] : Arrays.copyOf(utf8Bytes, utf8Bytes.length);
            this.lastKnownDiskBytes = lastKnownDiskBytes == null
                    ? null
                    : Arrays.copyOf(lastKnownDiskBytes, lastKnownDiskBytes.length);
            this.submitted = submitted;
            this.immediateReceipt = immediateReceipt;
            this.settled = settled;
        }

        static SaveSubmission rejected(
                WtiLiveEditorSession session,
                long bindingEpoch,
                Object hostBinding,
                String documentId,
                WtiSaveReceipt receipt) {
            return new SaveSubmission(
                    session,
                    bindingEpoch,
                    hostBinding,
                    0L,
                    documentId,
                    "",
                    "",
                    new byte[0],
                    null,
                    false,
                    receipt,
                    true);
        }

        static SaveSubmission completedSync(
                WtiLiveEditorSession session,
                long bindingEpoch,
                Object hostBinding,
                long submissionSeq,
                String documentId,
                String expectedRevision,
                String source,
                byte[] utf8Bytes,
                byte[] lastKnownDiskBytes,
                WtiSaveReceipt receipt) {
            return new SaveSubmission(
                    session,
                    bindingEpoch,
                    hostBinding,
                    submissionSeq,
                    documentId,
                    expectedRevision,
                    source,
                    utf8Bytes,
                    lastKnownDiskBytes,
                    true,
                    receipt,
                    true);
        }

        static SaveSubmission pending(
                WtiLiveEditorSession session,
                long bindingEpoch,
                Object hostBinding,
                long submissionSeq,
                String documentId,
                String expectedRevision,
                String source,
                byte[] utf8Bytes,
                byte[] lastKnownDiskBytes) {
            return new SaveSubmission(
                    session,
                    bindingEpoch,
                    hostBinding,
                    submissionSeq,
                    documentId,
                    expectedRevision,
                    source,
                    utf8Bytes,
                    lastKnownDiskBytes,
                    true,
                    null,
                    false);
        }

        boolean belongsTo(WtiLiveEditorSession candidate) {
            return this.session == candidate;
        }

        public long getBindingEpoch() {
            return bindingEpoch;
        }

        public Object getHostBinding() {
            return hostBinding;
        }

        public long getSubmissionSequence() {
            return submissionSeq;
        }

        public String getDocumentId() {
            return documentId;
        }

        public String getExpectedRevision() {
            return expectedRevision;
        }

        public String getSource() {
            return source;
        }

        public byte[] getUtf8Bytes() {
            return Arrays.copyOf(utf8Bytes, utf8Bytes.length);
        }

        public byte[] getLastKnownDiskBytes() {
            return lastKnownDiskBytes == null
                    ? null
                    : Arrays.copyOf(lastKnownDiskBytes, lastKnownDiskBytes.length);
        }

        public boolean isSubmitted() {
            return submitted;
        }

        public boolean isPending() {
            return submitted
                    && !settled
                    && session != null
                    && session.isSubmissionActive(this);
        }

        public boolean isSettled() {
            return settled;
        }

        public WtiSaveReceipt getImmediateReceipt() {
            return immediateReceipt;
        }

        /// Settles this submission on its originating session (must be called on the UI/session thread).
        public SaveAckResult acknowledge(WtiSaveReceipt receipt) {
            return acknowledge(receipt, null);
        }

        /// Settles this submission on its originating session with an explicit host-owned CAS
        /// revision (must be called on the UI/session thread).
        public SaveAckResult acknowledge(WtiSaveReceipt receipt, String acknowledgedRevision) {
            if (session == null) {
                return SaveAckResult.staleBinding("Save submission is not bound to a session.");
            }
            return session.acknowledgeSave(this, receipt, acknowledgedRevision);
        }

        /// Convenience failure acknowledgment on the originating session (must be called on the UI/session thread).
        public SaveAckResult fail(String message) {
            return acknowledge(WtiSaveReceipt.ioError(message));
        }
    }

    public interface Listener {
        void onSnapshotChanged(DocumentSnapshot snapshot);
    }

    private final WtiR2DocSource strictSource = WtiR2DocSource.strictForEditing();
    private final WtiLiveUndoStack undoStack = new WtiLiveUndoStack();
    private final WtiEmbedFocusTracker embedTracker = new WtiEmbedFocusTracker();
    private final WtiLinkIntentController linkController;
    private final WtiCitationController citationController = new WtiCitationController();
    private final List<Listener> listeners = new ArrayList<Listener>();
    private final List<SaveSubmission> pendingSubmissions = new ArrayList<SaveSubmission>();

    private WtiSaveTarget defaultSaveTarget;
    private Object hostBinding;
    private boolean bindingAwaitingLoad;
    private long bindingEpoch = 1L;
    private long nextSubmissionSeq = 0L;
    private long latestSubmissionSeq = 0L;
    private long highestAckedSubmissionSeq = 0L;
    private long latestFailedSubmissionSeq = 0L;
    private String documentId = "";
    private String source = "";
    private String savedSource = "";
    private byte[] lastKnownDiskBytes;
    private String hostRevision = "";
    private WtiSaveReceipt lastSaveReceipt;
    private boolean localReadOnly;
    private boolean hostReadOnly;
    private String hostReadOnlyReason = "";
    private ParseResult parseResult;

    private int caretOffset;
    private int selectionAnchor;
    private long version = 1L;
    private long structureEpoch = 1L;
    private String statusMessage = "Ready \u2014 type [label] or ->{ to author inline";
    private DocumentSnapshot currentSnapshot;

    public WtiLiveEditorSession(WtiLinkTargetProvider targetProvider) {
        this.linkController = new WtiLinkIntentController(targetProvider, new WtiLinkIntentController.AsyncHost() {
            @Override
            public String getSource() {
                return source;
            }

            @Override
            public long getStructureEpoch() {
                return structureEpoch;
            }

            @Override
            public void onAsyncResultsUpdated() {
                publish();
            }
        });
        loadDocument("untitled", "", null);
    }

    public void setTargetProvider(WtiLinkTargetProvider targetProvider) {
        linkController.setTargetProvider(targetProvider);
    }

    public WtiCitationProvider getCitationProvider() {
        return citationController.getProvider();
    }

    public void setCitationProvider(WtiCitationProvider citationProvider) {
        citationController.setProvider(citationProvider);
    }

    /// Re-scans pin health and publishes a fresh snapshot (e.g. after a sibling panel edits/saves).
    public void refreshPinHealth() {
        if (parseResult != null) {
            publish();
        }
    }

    public void setDefaultSaveTarget(WtiSaveTarget saveTarget) {
        if (this.defaultSaveTarget == saveTarget) {
            return;
        }
        this.defaultSaveTarget = saveTarget;
        advanceBindingEpoch();
    }

    /// Binds this session to a host identity key on the UI/session thread.
    ///
    /// Changing the binding invalidates any previously submitted in-flight asynchronous saves
    /// and suppresses edits and save submissions until a matching document load completes,
    /// preventing stale bytes from being submitted under the new host binding. Prefer
    /// {@link #loadHostDocument} so host binding, document bytes, baseline, and service CAS
    /// revision transition atomically.
    public void setHostBinding(Object hostBinding) {
        if (Objects.equals(this.hostBinding, hostBinding)) {
            return;
        }
        this.hostBinding = hostBinding;
        this.bindingAwaitingLoad = true;
        this.hostRevision = "";
        this.lastSaveReceipt = null;
        linkController.clear();
        citationController.clear();
        advanceBindingEpoch();
        this.statusMessage = bindingAwaitingLoadMessage();
        publish();
    }

    public Object getHostBinding() {
        return hostBinding;
    }

    /// Returns {@code true} after {@link #setHostBinding(Object)} changed bindings and before
    /// a matching {@link #loadDocument} or {@link #loadHostDocument} completes.
    public boolean isBindingAwaitingLoad() {
        return bindingAwaitingLoad;
    }

    /// Returns the host-owned service CAS revision for the currently loaded document,
    /// or {@code ""} when no host revision has been provided. Never derived from {@link #getVersion()}.
    public String getHostRevision() {
        return hostRevision;
    }

    public long getBindingEpoch() {
        return bindingEpoch;
    }

    public boolean hasPendingSave() {
        return !pendingSubmissions.isEmpty();
    }

    public boolean isDirty() {
        return !source.equals(savedSource);
    }

    public WtiSaveReceipt getLastSaveReceipt() {
        return lastSaveReceipt;
    }

    public long getVersion() {
        return version;
    }

    public boolean isReadOnly() {
        return hostReadOnly || localReadOnly;
    }

    public boolean isHostReadOnly() {
        return hostReadOnly;
    }

    public String getHostReadOnlyReason() {
        return hostReadOnlyReason;
    }

    /// Sets or clears a host-mandated read-only lock. While enabled, local
    /// {@link #toggleReadOnly()} and {@link #setReadOnly(boolean)} calls cannot unlock the session.
    public void setHostReadOnly(boolean hostReadOnly) {
        setHostReadOnly(hostReadOnly, "");
    }

    public void setHostReadOnly(boolean hostReadOnly, String reason) {
        final String effectiveReason = hostReadOnly && reason != null ? reason.trim() : "";
        final boolean wasReadOnly = isReadOnly();
        if (this.hostReadOnly == hostReadOnly && this.hostReadOnlyReason.equals(effectiveReason)) {
            return;
        }
        this.hostReadOnly = hostReadOnly;
        this.hostReadOnlyReason = effectiveReason;
        if (this.hostReadOnly) {
            linkController.clear();
            citationController.clear();
        }
        final boolean nowReadOnly = isReadOnly();
        if (this.hostReadOnly) {
            statusMessage = hostReadOnlyMessage();
        } else if (bindingAwaitingLoad) {
            statusMessage = bindingAwaitingLoadMessage();
        } else if (wasReadOnly && !nowReadOnly) {
            statusMessage = "Editing enabled";
        } else if (nowReadOnly) {
            statusMessage = "Read-only (Ctrl+Shift+R to edit)";
        }
        publish();
    }

    public void setReadOnly(boolean readOnly) {
        if (hostReadOnly) {
            if (!readOnly) {
                statusMessage = hostReadOnlyMessage();
                publish();
            }
            return;
        }
        if (this.localReadOnly == readOnly) {
            return;
        }
        this.localReadOnly = readOnly;
        if (readOnly) {
            linkController.clear();
            citationController.clear();
        }
        statusMessage = readOnly ? "Read-only (Ctrl+Shift+R to edit)" : "Editing enabled";
        publish();
    }

    public void toggleReadOnly() {
        setReadOnly(!isReadOnly());
    }

    public List<String> collectSectionLabels() {
        return embedTracker.collectSectionLabels();
    }

    public void addListener(Listener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeListener(Listener listener) {
        listeners.remove(listener);
    }

    public String getDocumentId() {
        return documentId;
    }

    public String getSource() {
        return source;
    }

    public DocumentSnapshot getSnapshot() {
        return currentSnapshot;
    }

    public boolean isPopoverEngaged() {
        return linkController.isPopoverEngaged();
    }

    public boolean isAmbientLinkIntentActive() {
        return linkController.isAmbientOrInline();
    }

    public boolean isInlineTargetMode() {
        return linkController.isInlineTarget();
    }

    public boolean isCitationPickerActive() {
        return citationController.isPickerActive();
    }

    public boolean isCitationResizerActive() {
        return citationController.isResizerActive();
    }

    public WtiCitationHelper.CitationNodeInfo getCitationAtCaret() {
        return WtiCitationHelper.findReferenceAtCaret(parseResult, caretOffset);
    }

    public static boolean isSingleUrl(String text) {
        return WtiDocumentTransform.isSingleUrl(text);
    }

    // ---- document load / selection / cursor ----

    public void loadDocument(String documentId, String newSource, byte[] diskBytes) {
        loadDocumentInternal(documentId, newSource, diskBytes, null);
    }

    /// Loads a document together with its host-owned service CAS revision on the UI/session thread.
    public void loadDocument(String documentId, String newSource, byte[] diskBytes, String hostRevision) {
        loadDocumentInternal(documentId, newSource, diskBytes, hostRevision);
    }

    /// Atomically binds a host identity and loads its matching document on the UI/session thread,
    /// invalidating any prior in-flight saves with no intermediate awaiting-load window.
    public void loadHostDocument(Object hostBinding, String documentId, String newSource, byte[] diskBytes) {
        loadHostDocument(hostBinding, documentId, newSource, diskBytes, null);
    }

    /// Atomically binds a host identity and loads its matching document, disk baseline, and
    /// host-owned service CAS revision on the UI/session thread.
    public void loadHostDocument(
            Object hostBinding,
            String documentId,
            String newSource,
            byte[] diskBytes,
            String hostRevision) {
        this.hostBinding = hostBinding;
        loadDocumentInternal(documentId, newSource, diskBytes, hostRevision);
    }

    private void loadDocumentInternal(
            String documentId,
            String newSource,
            byte[] diskBytes,
            String hostRevision) {
        advanceBindingEpoch();
        this.bindingAwaitingLoad = false;
        this.documentId = documentId == null ? "untitled" : documentId;
        this.source = newSource == null ? "" : newSource;
        this.savedSource = this.source;
        this.lastKnownDiskBytes = diskBytes == null ? null : Arrays.copyOf(diskBytes, diskBytes.length);
        this.hostRevision = hostRevision == null ? "" : hostRevision;
        this.lastSaveReceipt = null;
        this.parseResult = WtiParser.parse(this.source);
        this.undoStack.clear();
        this.caretOffset = 0;
        this.selectionAnchor = 0;
        linkController.clear();
        citationController.clear();
        embedTracker.reset(this.parseResult);
        this.statusMessage = "Loaded " + this.documentId + " (" + this.source.length() + " chars)";
        bumpStructureAndPublish();
    }

    public void setCaret(int offset, boolean extendSelection) {
        final int safe = WtiParserContextHelper.clampToCodePointBoundary(source, offset, true);
        if (safe == caretOffset && extendSelection) {
            return;
        }
        caretOffset = safe;
        if (!extendSelection) {
            selectionAnchor = safe;
        }
        undoStack.breakCoalescing();
        embedTracker.syncFocusStackWithCaret(parseResult, caretOffset);
        linkController.clearIfCaretMovedOutside(safe);
        citationController.clearIfCaretMovedOutside(safe);
        publish();
    }

    public void selectAll() {
        selectionAnchor = 0;
        caretOffset = source.length();
        undoStack.breakCoalescing();
        linkController.clear();
        publish();
    }

    public void selectRange(int anchor, int caret) {
        this.selectionAnchor = WtiParserContextHelper.clampToCodePointBoundary(source, anchor, true);
        this.caretOffset = WtiParserContextHelper.clampToCodePointBoundary(source, caret, true);
        undoStack.breakCoalescing();
        embedTracker.syncFocusStackWithCaret(parseResult, caretOffset);
        linkController.clear();
        publish();
    }

    public void selectWordAt(int offset) {
        final int[] span = WtiWordNavigator.wordSpanAt(source, offset);
        selectRange(span[0], span[1]);
    }

    public void selectLineAt(int offset) {
        final int[] span = WtiWordNavigator.lineSpanAt(source, offset);
        selectRange(span[0], span[1]);
    }

    public void moveCaretByWord(int dir, boolean extendSelection) {
        if (dir != 0) {
            final int target = dir < 0 ? WtiWordNavigator.wordStartLeft(source, caretOffset)
                    : WtiWordNavigator.wordEndRight(source, caretOffset);
            setCaret(embedTracker.resolveVisibleHorizontalCaret(target, dir < 0), extendSelection);
        }
    }

    public String getSelectedText() {
        final int start = Math.min(caretOffset, selectionAnchor);
        final int end = Math.max(caretOffset, selectionAnchor);
        return start == end ? "" : source.substring(start, end);
    }

    public void moveCaret(Direction direction, boolean extendSelection) {
        if (direction == null) {
            return;
        }
        if (!extendSelection) {
            final int reentry = embedTracker.resolveJustExitedReentryCaret(direction, caretOffset);
            if (reentry >= 0) {
                caretOffset = reentry;
                selectionAnchor = reentry;
                statusMessage = "Re-entered section";
                bumpStructureAndPublish();
                return;
            }
        }
        if (direction == Direction.LEFT) {
            if (!extendSelection) {
                final int stepped = embedTracker.resolveStepAcrossExpandedEmbedCaret(caretOffset, true);
                if (stepped >= 0) {
                    setCaret(stepped, false);
                    return;
                }
            }
            final int target = WtiParserContextHelper.stepCodePoint(source, caretOffset, -1);
            setCaret(embedTracker.resolveVisibleHorizontalCaret(target, true), extendSelection);
        } else if (direction == Direction.RIGHT) {
            if (!extendSelection) {
                final int stepped = embedTracker.resolveStepAcrossExpandedEmbedCaret(caretOffset, false);
                if (stepped >= 0) {
                    setCaret(stepped, false);
                    return;
                }
            }
            final int target = WtiParserContextHelper.stepCodePoint(source, caretOffset, 1);
            setCaret(embedTracker.resolveVisibleHorizontalCaret(target, false), extendSelection);
        }
    }

    // ---- formatting, clipboard & structural transforms ----

    public void wrapSelection(String prefix, String suffix) {
        if (!guardWritable()) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        executePlan(WtiDocumentTransform.wrapOrUnwrap(source, selStart, selEnd, prefix, suffix));
    }

    public void wrapSelectionAsLink() {
        if (!guardWritable()) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (!executePlan(WtiDocumentTransform.wrapAsLink(source, selStart, selEnd))) {
            return;
        }
        if (selStart != selEnd) {
            final SyntaxNode link = WtiParserContextHelper.findLinkEndingAt(parseResult, caretOffset);
            if (link != null) {
                citationController.clear();
                linkController.activate(link, LinkIntentMode.AMBIENT, -1L, "");
                statusMessage = "Link created \u2014 keep typing ->{ or Tab / Ctrl+Space for options";
                publish();
            }
        }
    }

    public void deleteWordBackward() {
        if (!guardWritable()) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (selStart != selEnd) {
            backspace();
            return;
        }
        final int target = WtiWordNavigator.wordStartLeft(source, caretOffset);
        if (target < caretOffset && guardClosedEmbedDeletion(target, caretOffset, false)) {
            applyEdit(new TextEdit(target, caretOffset, ""), target, WtiLiveUndoStack.EditKind.STRUCTURAL, true);
        }
    }

    public void deleteWordForward() {
        if (!guardWritable()) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (selStart != selEnd) {
            deleteForward();
            return;
        }
        final int target = WtiWordNavigator.wordEndRight(source, caretOffset);
        if (target > caretOffset && guardClosedEmbedDeletion(caretOffset, target, false)) {
            applyEdit(new TextEdit(caretOffset, target, ""), caretOffset, WtiLiveUndoStack.EditKind.STRUCTURAL, true);
        }
    }

    public String cutSelection() {
        final String selected = getSelectedText();
        if (selected.isEmpty() || !guardWritable() || !deleteSelection()) {
            return "";
        }
        statusMessage = "Cut " + selected.length() + " chars";
        publish();
        return selected;
    }

    /// Direct removal may include complete collapsed sections in either selection direction.
    private boolean deleteSelection() {
        final int start = Math.min(caretOffset, selectionAnchor);
        final TextEdit edit = TextEdit.delete(start, Math.max(caretOffset, selectionAnchor));
        if (!guardClosedEmbedSplice(edit, true)) {
            return false;
        }
        commitEdit(edit, start, WtiLiveUndoStack.EditKind.DELETE_RUN, false);
        return true;
    }

    public void paste(String text) {
        if (text == null || text.isEmpty() || !guardWritable()) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        final WtiDocumentTransform.EditPlan urlPlan =
                WtiDocumentTransform.planPasteUrlOverSelection(source, selStart, selEnd, text);
        if (urlPlan != null) {
            if (!guardClosedEmbedSplice(urlPlan.getEdit(), false)) {
                return;
            }
            linkController.clear();
            commitPlan(urlPlan);
            return;
        }
        pasteRaw(text);
    }

    public void pasteRaw(String text) {
        if (text == null || text.isEmpty() || !guardWritable()) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        final TextEdit edit = new TextEdit(selStart, selEnd, text);
        if (!prepareInput(edit)) {
            return;
        }
        linkController.clear();
        commitEdit(edit, selStart + text.length(), WtiLiveUndoStack.EditKind.STRUCTURAL, true);
        statusMessage = (embedTracker.activeEmbedId() > 0 && WtiDocumentTransform.hasMoreClosingBraces(text))
                ? "Pasted " + text.length()
                        + " chars (unbalanced '}' \u2014 Ctrl+Z then Right-click -> Paste Escaping Braces if unintended)"
                : "Pasted " + text.length() + " chars";
        publish();
    }

    public void pasteEscapingBraces(String text) {
        if (text == null || text.isEmpty() || !guardWritable()) {
            return;
        }
        final String previous = source;
        paste(text.replace("{", "\\{").replace("}", "\\}"));
        if (source.equals(previous)) {
            return;
        }
        statusMessage = "Pasted " + text.length() + " chars (braces escaped)";
        publish();
    }

    public long extractSelectionToSection(WtiEmbedVariant variant, String defaultLabel) {
        if (!guardWritable()) {
            return -1L;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        return extractToSection(selStart, selEnd, variant, defaultLabel);
    }

    private long extractToSection(int selStart, int selEnd, WtiEmbedVariant variant, String defaultLabel) {
        final WtiDocumentTransform.EditPlan plan =
                WtiDocumentTransform.extractToSection(source, selStart, selEnd, variant, defaultLabel);
        if (!guardClosedEmbedSplice(plan.getEdit(), false)) {
            return -1L;
        }
        recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        linkController.clear();
        embedTracker.clearJustExited();
        applySpliceAndReparse(plan.getEdit(), plan.getNewCaret(), true);
        embedTracker.openAndFocusEnclosing(parseResult, plan.getNewCaret());
        final long createdId = embedTracker.activeEmbedId();
        statusMessage = plan.getStatusMessage();
        bumpStructureAndPublish();
        return createdId > 0 ? createdId : -1L;
    }

    public void insertSectionAtCaret(WtiEmbedVariant variant, String defaultLabel) {
        if (!guardWritable()) {
            return;
        }
        final int pos = Math.min(caretOffset, selectionAnchor);
        extractToSection(pos, pos, variant, defaultLabel);
    }

    public boolean renameEmbedLabel(long embedId, String newRawLabel) {
        if (!guardWritable()) {
            return false;
        }
        if (newRawLabel == null) {
            return false;
        }
        if (newRawLabel.replace("\r", "").replace("\n", "").trim().isEmpty()) {
            statusMessage = "Section label cannot be empty";
            publish();
            return false;
        }
        final WtiDocumentTransform.EditPlan plan = WtiDocumentTransform.renameEmbedLabel(
                source, embedTracker.getVisibleEmbed(embedId), caretOffset, newRawLabel);
        if (plan == null) {
            return false;
        }
        recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        applySpliceAndReparse(plan.getEdit(), plan.getNewCaret(), true);
        statusMessage = plan.getStatusMessage();
        bumpStructureAndPublish();
        return true;
    }

    public boolean changeActiveEmbedVariant(WtiEmbedVariant variant) {
        final long activeId = embedTracker.activeEmbedId();
        if (activeId <= 0 || variant == null) {
            return false;
        }
        changeEmbedVariant(activeId, variant);
        return true;
    }

    public void changeEmbedVariant(long embedId, WtiEmbedVariant newVariant) {
        if (!guardWritable()) {
            return;
        }
        final WtiDocumentTransform.EditPlan plan = WtiDocumentTransform.changeEmbedVariant(
                source, embedTracker.getVisibleEmbed(embedId), caretOffset, newVariant);
        if (plan == null) {
            return;
        }
        recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        applySpliceAndReparse(plan.getEdit(), plan.getNewCaret(), true);
        statusMessage = plan.getStatusMessage();
        bumpStructureAndPublish();
    }

    public boolean revertToSaved() {
        if (!guardWritable() || source.equals(savedSource)) {
            return false;
        }
        recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        this.source = this.savedSource;
        this.parseResult = WtiParser.parse(this.source);
        this.caretOffset = WtiParserContextHelper.clampToCodePointBoundary(this.source, this.caretOffset, true);
        this.selectionAnchor = this.caretOffset;
        embedTracker.clearOpenAndFocus();
        embedTracker.reindexFresh(this.parseResult);
        linkController.clear();
        citationController.clear();
        statusMessage = "Reverted to saved version";
        bumpStructureAndPublish();
        return true;
    }

    // ---- find & replace ----

    public List<WtiTextSearcher.MatchSpan> findMatches(String query, boolean caseSensitive) {
        return WtiTextSearcher.findAll(source, query, caseSensitive);
    }

    public void jumpToMatch(int start, int end) {
        final int safeStart = WtiParserContextHelper.clampToCodePointBoundary(source, start, true);
        final int safeEnd = WtiParserContextHelper.clampToCodePointBoundary(source, end, false);
        final boolean expandedAny = embedTracker.expandEnclosingEmbedsForOffset(parseResult, safeStart);
        this.selectionAnchor = safeStart;
        this.caretOffset = safeEnd;
        embedTracker.clearJustExited();
        undoStack.breakCoalescing();
        embedTracker.syncFocusStackWithCaret(parseResult, caretOffset);
        linkController.clear();
        if (expandedAny) {
            bumpStructureAndPublish();
        } else {
            publish();
        }
    }

    public boolean replaceSelectionIfMatches(String query, String replacement, boolean caseSensitive) {
        return replaceCurrent(query, replacement, caseSensitive) == ReplaceResult.REPLACED;
    }

    /// Tells the find bar whether to refresh, search, or leave the refused match selected.
    public ReplaceResult replaceCurrent(String query, String replacement, boolean caseSensitive) {
        if (!guardWritable()) {
            return ReplaceResult.REFUSED;
        }
        final int s = Math.min(caretOffset, selectionAnchor);
        final int e = Math.max(caretOffset, selectionAnchor);
        final WtiDocumentTransform.EditPlan plan = WtiDocumentTransform.replaceSelectionIfMatches(
                source, s, e, query, replacement, caseSensitive);
        if (plan == null) {
            return ReplaceResult.NO_MATCH;
        }
        return executePlan(plan) ? ReplaceResult.REPLACED : ReplaceResult.REFUSED;
    }

    public int replaceAllMatches(String query, String replacement, boolean caseSensitive) {
        if (!guardWritable()) {
            return 0;
        }
        final List<WtiTextSearcher.MatchSpan> matches = findMatches(query, caseSensitive);
        if (matches.isEmpty()) {
            return 0;
        }
        // Validate each original span, not the whole-document splice used to apply the batch.
        final List<TextEdit> edits = new ArrayList<>(matches.size());
        for (WtiTextSearcher.MatchSpan match : matches) {
            if (embedTracker.replacementWouldEditHiddenOrStructuralText(match.getStart(), match.getEnd())) {
                statusMessage = "Replace All blocked: a match touches a closed section or section syntax. No changes made.";
                publish();
                return 0;
            }
            edits.add(new TextEdit(match.getStart(), match.getEnd(), replacement == null ? "" : replacement));
        }
        final WtiDocumentTransform.EditPlan plan =
                WtiDocumentTransform.replaceAllMatches(source, replacement, caretOffset, matches);
        if (!embedTracker.preservesClosedEmbeds(edits, false, embedTracker.pendingClosure(caretOffset),
                () -> WtiParser.parse(plan.getEdit().text()))) {
            statusMessage = "Replace All blocked: nearby edits would change a closed section. No changes made.";
            publish();
            return 0;
        }
        recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        applySpliceAndReparse(plan.getEdit(), plan.getNewCaret(), true);
        // Both pickers store offsets in the pre-replacement source. Refusals keep them intact.
        linkController.clear();
        citationController.clear();
        statusMessage = plan.getStatusMessage();
        bumpStructureAndPublish();
        return matches.size();
    }

    // ---- typing / keyboard-first authoring ----

    public void typeChar(char ch) {
        if (!guardWritable()) {
            return;
        }
        if (ch == '\r' || ch == '\n') {
            insertNewline();
            return;
        }
        if (ch < 32 || ch == 127) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        // Brace navigation does not insert a literal brace. Validate only the actual splice.
        if (selStart == selEnd && (ch == '{' || ch == '}')
                && !guardClosedEmbedDeletion(selStart, selEnd, false)) {
            return;
        }
        if (ch == '{' && selStart == selEnd) {
            final WtiParserContextHelper.EmbedOpenerMatch opener =
                    WtiParserContextHelper.findEmbedOpenerBeforeBrace(parseResult, source, caretOffset);
            if (opener != null) {
                morphIntoSectionEditor(opener);
                return;
            }
            final long activeId = embedTracker.activeEmbedId();
            if (activeId > 0 && !WtiParserContextHelper.isBraceLiteralAt(parseResult, caretOffset, '{')) {
                closePendingSection();
                exitActiveEmbed(activeId, JustExitedSide.BEFORE_TOP);
                return;
            }
        }
        if (ch == '}' && selStart == selEnd) {
            final long activeId = embedTracker.activeEmbedId();
            if (activeId > 0 && !WtiParserContextHelper.isBraceLiteralAt(parseResult, caretOffset, '}')) {
                closePendingSection();
                exitActiveEmbed(activeId, JustExitedSide.AFTER_BOTTOM);
                return;
            }
        }

        final TextEdit edit = new TextEdit(selStart, selEnd, String.valueOf(ch));
        if (!prepareInput(edit)) {
            return;
        }
        final boolean prevIntentInline = linkController.isInlineTarget();
        final int oldIntentLabelStart = linkController.getLabelStart();
        // Refresh inline results before listeners see the new text.
        recordUndo(WtiLiveUndoStack.EditKind.TYPING_RUN);
        applySpliceAndReparse(edit, selStart + 1, false);
        linkController.clearIfStructureChanged();

        final String linkStatus = linkController.updateAfterTypedChar(
                ch, prevIntentInline, oldIntentLabelStart, parseResult, source, caretOffset);
        if (linkStatus != null) {
            if (!linkStatus.isEmpty()) {
                statusMessage = linkStatus;
            }
        } else if (!linkController.isActive() && !citationController.isResizerActive()) {
            citationController.refreshTrigger(parseResult, source, caretOffset);
        }
        publish();
    }

    public void insertNewline() {
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (selStart == selEnd) {
            if (linkController.isInlineTarget() && commitInlineSuggestion()) {
                return;
            }
            final SyntaxNode atCaret = WtiParserContextHelper.findLinkOrEmbedAtCaret(parseResult, caretOffset);
            if (atCaret != null && atCaret.kind() == SyntaxKind.EMBED) {
                final Long id = embedTracker.getIdForNode(atCaret);
                final TextSpan label = WtiParserContextHelper.labelSpan(atCaret);
                // Enter opens from the label, not from a parent boundary or hidden source.
                if (id != null && label != null && caretOffset >= label.start() && caretOffset <= label.end()) {
                    openAndEnterEmbed(id);
                    return;
                }
            }
            if (atCaret != null && atCaret.kind() == SyntaxKind.LINK) {
                citationController.clear();
                linkController.activate(
                        atCaret,
                        LinkIntentMode.POPOVER_ENGAGED,
                        -1L,
                        WtiLinkIntentController.extractExistingLinkTarget(atCaret));
                statusMessage = "Link editor \u2014 type to filter, Enter to apply, Esc to cancel";
                publish();
                return;
            }
        }
        if (!guardWritable()) {
            return;
        }
        final String newline = WtiParserContextHelper.detectPreferredLineEnding(source);
        final TextEdit edit = new TextEdit(selStart, selEnd, newline);
        if (!prepareInput(edit)) {
            return;
        }
        linkController.clear();
        commitEdit(
                edit,
                selStart + newline.length(),
                WtiLiveUndoStack.EditKind.TYPING_RUN,
                false);
    }

    public void backspace() {
        if (!guardWritable()) {
            return;
        }
        if (caretOffset != selectionAnchor) {
            deleteSelection();
            return;
        }
        if (caretOffset == 0) {
            return;
        }
        if (tryUnwindEmptyEmbed()) {
            return;
        }
        final int deleteFrom = WtiParserContextHelper.stepCodePoint(source, caretOffset, -1);
        if (!guardClosedEmbedDeletion(deleteFrom, caretOffset, false)) {
            return;
        }
        final char deletedChar = source.charAt(deleteFrom);
        final boolean structural = deletedChar == '{' || deletedChar == '}';
        if (!applyEdit(
                new TextEdit(deleteFrom, caretOffset, ""),
                deleteFrom,
                structural ? WtiLiveUndoStack.EditKind.STRUCTURAL : WtiLiveUndoStack.EditKind.DELETE_RUN,
                structural)) {
            return;
        }
        if (!linkController.isActive() && citationController.refreshTrigger(parseResult, source, caretOffset)) {
            publish();
        }
    }

    public void deleteForward() {
        if (!guardWritable()) {
            return;
        }
        if (caretOffset != selectionAnchor) {
            deleteSelection();
            return;
        }
        if (caretOffset >= source.length()) {
            return;
        }
        final int deleteTo = WtiParserContextHelper.stepCodePoint(source, caretOffset, 1);
        if (!guardClosedEmbedDeletion(caretOffset, deleteTo, false)) {
            return;
        }
        final boolean structural = source.charAt(caretOffset) == '{' || source.charAt(caretOffset) == '}';
        applyEdit(
                new TextEdit(caretOffset, deleteTo, ""),
                caretOffset,
                structural ? WtiLiveUndoStack.EditKind.STRUCTURAL : WtiLiveUndoStack.EditKind.DELETE_RUN,
                structural);
    }

    // ---- embed open/close/exit ----

    public void exitToRoot() {
        final long outermost = embedTracker.outermostEmbedId();
        if (outermost <= 0) {
            return;
        }
        final SyntaxNode node = embedTracker.getEmbed(outermost);
        embedTracker.clearFocusStack();
        linkController.clear();
        if (node != null) {
            caretOffset = WtiParserContextHelper.clampToCodePointBoundary(source, node.endOffset(), true);
            selectionAnchor = caretOffset;
        }
        statusMessage = "Returned to document root";
        bumpStructureAndPublish();
    }

    public void openAndEnterEmbed(long embedId) {
        final SyntaxNode embedNode = embedTracker.getVisibleEmbed(embedId);
        final TextSpan body = WtiParserContextHelper.embedBodySpan(embedNode);
        if (embedNode == null || body == null) {
            return;
        }
        linkController.clear();
        embedTracker.clearJustExited();
        embedTracker.openAndFocus(embedId);
        caretOffset = body.end();
        selectionAnchor = caretOffset;
        statusMessage = "Editing " + WtiParserContextHelper.variantOf(embedNode).getBadge()
                + " \u2014 type } to exit bottom, { to exit top";
        bumpStructureAndPublish();
    }

    public void collapseEmbed(long embedId) {
        final SyntaxNode embedNode = embedTracker.getVisibleEmbed(embedId);
        if (embedNode == null) {
            return;
        }
        embedTracker.collapse(embedId);
        caretOffset = WtiParserContextHelper.clampToCodePointBoundary(source, embedNode.endOffset(), true);
        selectionAnchor = caretOffset;
        embedTracker.syncFocusStackWithCaret(parseResult, caretOffset);
        linkController.clear();
        citationController.clear();
        statusMessage = "Section collapsed";
        bumpStructureAndPublish();
    }

    public void toggleEmbed(long embedId) {
        if (embedTracker.isOpen(embedId)) {
            collapseEmbed(embedId);
        } else {
            openAndEnterEmbed(embedId);
        }
    }

    public boolean escape() {
        return escape(false);
    }

    /// Dismiss pending intents first. Plain editor Escape closes the section,
    /// while Exit Bottom leaves it expanded for keyboard re-entry.
    public boolean escape(boolean collapseSection) {
        if (linkController.isActive()) {
            dismissLinkPopover();
            return true;
        }
        if (citationController.isActive()) {
            dismissCitationIntent();
            return true;
        }
        final long activeId = embedTracker.activeEmbedId();
        if (activeId > 0) {
            if (collapseSection) {
                collapseEmbed(activeId);
            } else {
                exitActiveEmbed(activeId, JustExitedSide.AFTER_BOTTOM);
            }
            return true;
        }
        return false;
    }

    // ---- link popover delegation ----

    /// Reads an existing link under the caret without opening the editor or editing source.
    public String getLinkTargetAtCaret() {
        final SyntaxNode node = WtiParserContextHelper.findLinkOrEmbedAtCaret(parseResult, caretOffset);
        if (node == null || node.kind() != SyntaxKind.LINK
                || caretOffset <= node.offset() || caretOffset >= node.endOffset()) {
            return "";
        }
        return WtiLinkIntentController.extractExistingLinkTarget(node);
    }

    public boolean hasLinkAtCaret() {
        return WtiParserContextHelper.findLinkOrEmbedAtCaret(parseResult, caretOffset) != null;
    }

    public boolean stepInlineSuggestion(int delta) {
        if (!linkController.stepInlineSuggestion(delta)) {
            return false;
        }
        publish();
        return true;
    }

    public boolean commitInlineSuggestion() {
        final WtiLinkSuggestion selected = linkController.selectedInlineSuggestion();
        return selected != null && tryApplyLinkSuggestion(selected);
    }

    public boolean engageLinkPopover(boolean fromTab) {
        if (fromTab) {
            if (!linkController.engageFromTab()) {
                return false;
            }
            statusMessage = "Link editor \u2014 type to filter, Enter to apply, Esc to cancel";
            publish();
            return true;
        }
        if (linkController.engageCurrent()) {
            statusMessage = "Link editor \u2014 type to filter, Enter to apply, Esc to cancel";
            publish();
            return true;
        }
        final SyntaxNode node = WtiParserContextHelper.findLinkOrEmbedAtCaret(parseResult, caretOffset);
        if (node == null) {
            return false;
        }
        final Long id = embedTracker.getIdForNode(node);
        citationController.clear();
        linkController.activate(
                node,
                LinkIntentMode.POPOVER_ENGAGED,
                id == null ? -1L : id.longValue(),
                WtiLinkIntentController.extractExistingLinkTarget(node));
        statusMessage = "Link editor \u2014 type to filter, Enter to apply, Esc to cancel";
        publish();
        return true;
    }

    public void updatePopoverQuery(String query) {
        if (!linkController.isPopoverEngaged()) {
            return;
        }
        linkController.updatePopoverQuery(query);
        publish();
    }

    public void dismissLinkPopover() {
        if (linkController.isActive()) {
            linkController.clear();
            statusMessage = "Link editor dismissed";
            publish();
        }
    }

    /// Apply a row from the current link snapshot. Without a provider, accept a direct target.
    public void applyLinkSuggestion(WtiLinkSuggestion suggestion) {
        tryApplyLinkSuggestion(suggestion);
    }

    /// A fresh query can still refer to a stale replacement range.
    private boolean tryApplyLinkSuggestion(WtiLinkSuggestion suggestion) {
        if (!guardWritable()) {
            return false;
        }
        if (linkController.clearIfRangeChanged(parseResult)) {
            publish();
            return false;
        }
        final WtiLinkIntentController.ApplyPlan plan = linkController.planApplySuggestion(suggestion);
        if (plan == null) {
            return false;
        }
        if (plan.changeExistingEmbedVariant) {
            linkController.clear();
            changeEmbedVariant(plan.existingEmbedId, plan.variant);
            return true;
        }
        if (!guardClosedEmbedSplice(plan.edit, false)) {
            return false;
        }
        linkController.clear();
        recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        applySpliceAndReparse(plan.edit, plan.newCaret, true);
        if (plan.convertedToNewEmbed) {
            embedTracker.openAndFocusEnclosing(parseResult, plan.newCaret);
        }
        statusMessage = plan.statusMessage;
        bumpStructureAndPublish();
        return true;
    }

    // ---- live @citation delegation ----

    public boolean stepCitationSuggestion(int delta) {
        if (!citationController.stepSuggestion(delta)) {
            return false;
        }
        publish();
        return true;
    }

    public boolean commitCitationSelection() {
        if (!guardWritable()) {
            return false;
        }
        return executeCitationPlan(citationController.planCommitSelected(parseResult, source));
    }

    public boolean selectCitationAuthor(int index) {
        if (!guardWritable()) {
            return false;
        }
        return executeCitationPlan(citationController.planSelectAuthor(index, source, false));
    }

    public boolean commitCitationMatch(int index) {
        if (!guardWritable()) {
            return false;
        }
        return executeCitationPlan(citationController.planCommitMatch(index, parseResult, source));
    }

    public boolean engageCitationSearchFocus() {
        if (!citationController.engageSearchFocus()) {
            return false;
        }
        publish();
        return true;
    }

    public void updateCitationSearchQuery(String query) {
        if (citationController.updateSearchQuery(query)) {
            publish();
        }
    }

    public boolean engageCitationAtCaret() {
        final WtiCitationController.ActionPlan plan =
                citationController.planEngageAtCaret(parseResult, source, caretOffset);
        if (plan == null) {
            return false;
        }
        if (plan.edit != null && !guardWritable()) {
            return false;
        }
        return executeCitationPlan(plan);
    }

    public boolean resizeActiveCitation(int newSliceStart, int newSliceEnd, boolean structuralUndo) {
        if (!guardWritable()) {
            return false;
        }
        return executeCitationPlan(
                citationController.planResize(newSliceStart, newSliceEnd, parseResult, source, structuralUndo));
    }

    public void dismissCitationIntent() {
        if (citationController.isActive()) {
            citationController.clear();
            statusMessage = "Citation closed";
            publish();
        }
    }

    // ---- undo / redo / save ----

    public boolean undo() {
        if (!guardWritable()) {
            return false;
        }
        final WtiLiveUndoStack.UndoFrame prev = undoStack.undo(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL));
        if (prev == null) {
            return false;
        }
        restoreUndoFrame(prev);
        statusMessage = "Undo";
        bumpStructureAndPublish();
        return true;
    }

    public boolean redo() {
        if (!guardWritable()) {
            return false;
        }
        final WtiLiveUndoStack.UndoFrame next = undoStack.redo(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL));
        if (next == null) {
            return false;
        }
        restoreUndoFrame(next);
        statusMessage = "Redo";
        bumpStructureAndPublish();
        return true;
    }

    public WtiSaveReceipt save(WtiSaveTarget target) {
        final WtiSaveReceipt blocked = checkSaveAllowed();
        if (blocked != null) {
            this.lastSaveReceipt = blocked;
            statusMessage = blocked.getMessage();
            publish();
            return blocked;
        }
        return persist(target, resolveSyncExpectedRevision(null), !this.hostRevision.isEmpty());
    }

    /** Internal board bootstrap: materialize only a clean seed with no existing disk baseline. */
    public WtiSaveReceipt materializeCleanSeed(WtiSaveTarget target) {
        if (hostReadOnly) {
            final WtiSaveReceipt refused = readOnlySaveReceipt();
            this.lastSaveReceipt = refused;
            statusMessage = refused.getMessage();
            publish();
            return refused;
        }
        if (bindingAwaitingLoad) {
            final WtiSaveReceipt refused = bindingAwaitingLoadSaveReceipt();
            this.lastSaveReceipt = refused;
            statusMessage = refused.getMessage();
            publish();
            return refused;
        }
        if (target == null || lastKnownDiskBytes != null || !source.equals(savedSource)) {
            return WtiSaveReceipt.conflict("No clean unsaved seed to materialize.", "");
        }
        if (target.isAsynchronous()) {
            return WtiSaveReceipt.ioError(
                    "Cannot materialize clean seed synchronously against an asynchronous save target.");
        }
        return persist(target, resolveSyncExpectedRevision(null), !this.hostRevision.isEmpty());
    }

    /// Preflights and allocates a bound save submission + acknowledgment token on the UI/session
    /// thread for a host driving asynchronous persistence directly.
    ///
    /// Binds the session's current host-owned CAS revision (never {@link #getVersion()}) to the
    /// submission and leaves the session dirty until explicitly acknowledged.
    public SaveSubmission beginSaveSubmission() {
        return beginSaveSubmission(null);
    }

    /// Preflights and allocates a bound save submission + acknowledgment token on the UI/session
    /// thread with an explicit host-owned CAS revision (or the session's loaded/acknowledged
    /// host revision when {@code expectedRevision} is {@code null}).
    public SaveSubmission beginSaveSubmission(String expectedRevision) {
        final WtiSaveReceipt blocked = checkSaveAllowed();
        if (blocked != null) {
            this.lastSaveReceipt = blocked;
            this.statusMessage = blocked.getMessage();
            publish();
            return SaveSubmission.rejected(this, bindingEpoch, hostBinding, documentId, blocked);
        }
        final WtiSaveReceipt syntaxError = validateSyntaxForSave();
        if (syntaxError != null) {
            this.lastSaveReceipt = syntaxError;
            this.statusMessage = syntaxError.getMessage();
            publish();
            return SaveSubmission.rejected(this, bindingEpoch, hostBinding, documentId, syntaxError);
        }
        final long expectedEpoch = this.bindingEpoch;
        final Object expectedHostBinding = this.hostBinding;
        final String expectedDocId = this.documentId;
        final WtiSaveTarget expectedDefaultTarget = this.defaultSaveTarget;
        final long previousLatestSubmissionSeq = this.latestSubmissionSeq;
        final String boundRevision = expectedRevision != null ? expectedRevision : this.hostRevision;
        final String pendingStatus = pendingSaveStatusMessage(expectedDocId);
        final SaveSubmission submission = allocatePendingSubmission(boundRevision, pendingStatus);
        final WtiSaveReceipt abortReceipt = checkPendingSubmissionBeforeDispatch(
                submission,
                expectedEpoch,
                expectedHostBinding,
                expectedDocId,
                expectedDefaultTarget,
                null,
                null);
        if (abortReceipt != null) {
            return abortPendingSubmissionBeforeDispatch(
                    submission,
                    expectedEpoch,
                    expectedHostBinding,
                    expectedDocId,
                    previousLatestSubmissionSeq,
                    pendingStatus,
                    abortReceipt);
        }
        return submission;
    }

    /// Submits a save against the configured default save target, supporting both synchronous
    /// standalone targets and asynchronous host targets.
    public SaveSubmission submitSave() {
        return submitSave(null, null);
    }

    /// Submits a save against {@code target} (or {@link #defaultSaveTarget} when null).
    ///
    /// Synchronous targets settle immediately. Asynchronous targets receive a bound
    /// {@link SaveSubmission} carrying the host-owned CAS revision and leave the session
    /// dirty until explicitly acknowledged on the UI/session thread.
    public SaveSubmission submitSave(WtiSaveTarget target) {
        return submitSave(target, null);
    }

    /// Submits a save against {@code target} (or {@link #defaultSaveTarget} when null) with an
    /// explicit host-owned CAS revision override when non-null.
    public SaveSubmission submitSave(WtiSaveTarget target, String expectedRevision) {
        final WtiSaveReceipt blocked = checkSaveAllowed();
        if (blocked != null) {
            this.lastSaveReceipt = blocked;
            this.statusMessage = blocked.getMessage();
            publish();
            return SaveSubmission.rejected(this, bindingEpoch, hostBinding, documentId, blocked);
        }
        final WtiSaveTarget active = target != null ? target : defaultSaveTarget;
        if (active == null) {
            final WtiSaveReceipt err = WtiSaveReceipt.ioError("No save target configured");
            this.lastSaveReceipt = err;
            this.statusMessage = err.getMessage();
            publish();
            return SaveSubmission.rejected(this, bindingEpoch, hostBinding, documentId, err);
        }
        if (!active.isAsynchronous()) {
            final String submittedDocId = this.documentId;
            final String submittedSource = this.source;
            final String expectedRev = resolveSyncExpectedRevision(expectedRevision);
            final boolean hostOwnedRevision = expectedRevision != null || !this.hostRevision.isEmpty();
            final byte[] submittedBytes = submittedSource.getBytes(StandardCharsets.UTF_8);
            final byte[] baselineDiskBytes = this.lastKnownDiskBytes == null
                    ? null
                    : Arrays.copyOf(this.lastKnownDiskBytes, this.lastKnownDiskBytes.length);
            final WtiSaveReceipt receipt = persist(active, expectedRev, hostOwnedRevision);
            if (receipt.getStatus() == WtiSaveReceipt.Status.INVALID_SYNTAX) {
                return SaveSubmission.rejected(this, bindingEpoch, hostBinding, submittedDocId, receipt);
            }
            return SaveSubmission.completedSync(
                    this,
                    bindingEpoch,
                    hostBinding,
                    this.latestSubmissionSeq,
                    submittedDocId,
                    expectedRev,
                    submittedSource,
                    submittedBytes,
                    baselineDiskBytes,
                    receipt);
        }
        final WtiSaveReceipt syntaxError = validateSyntaxForSave();
        if (syntaxError != null) {
            this.lastSaveReceipt = syntaxError;
            this.statusMessage = syntaxError.getMessage();
            publish();
            return SaveSubmission.rejected(this, bindingEpoch, hostBinding, documentId, syntaxError);
        }
        final long expectedEpoch = this.bindingEpoch;
        final Object expectedHostBinding = this.hostBinding;
        final String expectedDocId = this.documentId;
        final WtiSaveTarget expectedDefaultTarget = this.defaultSaveTarget;
        final long previousLatestSubmissionSeq = this.latestSubmissionSeq;
        final String boundRevision = expectedRevision != null ? expectedRevision : this.hostRevision;
        final String pendingStatus = pendingSaveStatusMessage(expectedDocId);
        final SaveSubmission submission = allocatePendingSubmission(boundRevision, pendingStatus);
        final WtiSaveReceipt abortReceipt = checkPendingSubmissionBeforeDispatch(
                submission,
                expectedEpoch,
                expectedHostBinding,
                expectedDocId,
                expectedDefaultTarget,
                target,
                active);
        if (abortReceipt != null) {
            return abortPendingSubmissionBeforeDispatch(
                    submission,
                    expectedEpoch,
                    expectedHostBinding,
                    expectedDocId,
                    previousLatestSubmissionSeq,
                    pendingStatus,
                    abortReceipt);
        }
        try {
            active.submitAsync(submission);
        } catch (RuntimeException ex) {
            final String detail = ex.getMessage();
            final String message = (detail == null || detail.isEmpty())
                    ? "Save submission failed"
                    : "Save submission failed: " + detail;
            if (!submission.isSettled()) {
                acknowledgeSave(submission, WtiSaveReceipt.ioError(message), null);
            }
        }
        return submission;
    }

    /// Settles a bound asynchronous {@link SaveSubmission} on the UI/session thread.
    ///
    /// Ignores tokens belonging to another editor, stale binding/document, or superseded/settled
    /// submissions without mutating state. Keeps dirty on failure, preserves any visible latest
    /// failure when an older request's success arrives later, and advances only the proven
    /// persisted baseline without marking a newer draft clean or overwriting it.
    public SaveAckResult acknowledgeSave(SaveSubmission submission, WtiSaveReceipt receipt) {
        return acknowledgeSave(submission, receipt, null);
    }

    /// Settles a bound asynchronous {@link SaveSubmission} on the UI/session thread with an
    /// explicit host-owned CAS revision ({@code acknowledgedRevision}) when distinct from
    /// {@link WtiSaveReceipt#getShortRevisionId()}.
    public SaveAckResult acknowledgeSave(
            SaveSubmission submission,
            WtiSaveReceipt receipt,
            String acknowledgedRevision) {
        if (submission == null || !submission.belongsTo(this)) {
            return SaveAckResult.staleBinding("Ignored save acknowledgment for another editor.");
        }
        if (!submission.submitted) {
            return SaveAckResult.staleBinding("Ignored acknowledgment for an unsubmitted save.");
        }
        if (submission.settled) {
            return SaveAckResult.staleBinding("Ignored duplicate save acknowledgment.");
        }
        if (submission.bindingEpoch != this.bindingEpoch || !submission.documentId.equals(this.documentId)) {
            submission.settled = true;
            return SaveAckResult.staleBinding(
                    "Ignored stale save acknowledgment for another binding or document.");
        }
        if (submission.submissionSeq <= this.highestAckedSubmissionSeq) {
            submission.settled = true;
            this.pendingSubmissions.remove(submission);
            return SaveAckResult.staleBinding("Ignored superseded save acknowledgment.");
        }

        final WtiSaveReceipt effectiveReceipt = receipt != null
                ? receipt
                : WtiSaveReceipt.ioError("Save failed: missing host acknowledgment receipt.");

        if (!effectiveReceipt.isSuccess()) {
            submission.settled = true;
            this.pendingSubmissions.remove(submission);
            if (submission.submissionSeq < this.latestSubmissionSeq) {
                return SaveAckResult.staleBinding(
                        "Ignored failure for save submission superseded by a newer submission.");
            }
            this.latestFailedSubmissionSeq = submission.submissionSeq;
            this.lastSaveReceipt = effectiveReceipt;
            this.statusMessage = effectiveReceipt.getMessage();
            publish();
            return SaveAckResult.failed(effectiveReceipt);
        }

        submission.settled = true;
        this.pendingSubmissions.remove(submission);
        this.highestAckedSubmissionSeq = submission.submissionSeq;
        pruneSupersededPendingSubmissions();
        this.savedSource = submission.source;
        this.lastKnownDiskBytes = Arrays.copyOf(submission.utf8Bytes, submission.utf8Bytes.length);
        if (acknowledgedRevision != null) {
            this.hostRevision = acknowledgedRevision;
        } else {
            final String receiptRevision = effectiveReceipt.getShortRevisionId();
            if (receiptRevision != null && !receiptRevision.isEmpty()) {
                this.hostRevision = receiptRevision;
            }
        }

        // If a newer submission already failed and remains the visible outcome, advance the
        // proven persisted baseline above without erasing the visible latest failure receipt/status.
        final boolean newerFailureVisible = this.latestFailedSubmissionSeq > submission.submissionSeq
                && this.lastSaveReceipt != null
                && !this.lastSaveReceipt.isSuccess();
        if (newerFailureVisible) {
            if (this.source.equals(submission.source)) {
                this.undoStack.markSavePoint();
            }
            publish();
            return SaveAckResult.staleContent(
                    effectiveReceipt,
                    buildOlderRevisionAckStatus(effectiveReceipt, true));
        }

        if (this.source.equals(submission.source)) {
            this.undoStack.markSavePoint();
            this.lastSaveReceipt = effectiveReceipt;
            this.statusMessage = effectiveReceipt.getMessage();
            publish();
            return SaveAckResult.applied(effectiveReceipt);
        }

        this.lastSaveReceipt = null;
        this.statusMessage = buildOlderRevisionAckStatus(effectiveReceipt, false);
        publish();
        return SaveAckResult.staleContent(effectiveReceipt, this.statusMessage);
    }

    public SaveAckResult failSave(SaveSubmission submission, String message) {
        return acknowledgeSave(submission, WtiSaveReceipt.ioError(message), null);
    }

    private WtiSaveReceipt persist(WtiSaveTarget target, String expectedRev, boolean hostOwnedRevision) {
        final WtiSaveTarget active = target != null ? target : defaultSaveTarget;
        if (active == null) {
            final WtiSaveReceipt err = WtiSaveReceipt.ioError("No save target configured");
            this.lastSaveReceipt = err;
            statusMessage = err.getMessage();
            publish();
            return err;
        }
        if (active.isAsynchronous()) {
            final WtiSaveReceipt err = WtiSaveReceipt.ioError(
                    "Asynchronous save target requires submitSave(...) with explicit host acknowledgment.");
            this.lastSaveReceipt = err;
            statusMessage = err.getMessage();
            publish();
            return err;
        }
        final WtiSaveReceipt syntaxError = validateSyntaxForSave();
        if (syntaxError != null) {
            this.lastSaveReceipt = syntaxError;
            statusMessage = syntaxError.getMessage();
            publish();
            return syntaxError;
        }
        final byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        final WtiSaveReceipt receipt = active.save(documentId, expectedRev, bytes, lastKnownDiskBytes);
        final WtiSaveReceipt effectiveReceipt = receipt != null
                ? receipt
                : WtiSaveReceipt.ioError("Save target returned no receipt");
        this.lastSaveReceipt = effectiveReceipt;
        final long seq = ++this.nextSubmissionSeq;
        this.latestSubmissionSeq = seq;
        if (effectiveReceipt.isSuccess()) {
            this.highestAckedSubmissionSeq = seq;
            this.latestFailedSubmissionSeq = 0L;
            this.pendingSubmissions.clear();
            this.savedSource = source;
            this.lastKnownDiskBytes = Arrays.copyOf(bytes, bytes.length);
            if (hostOwnedRevision) {
                final String receiptRev = effectiveReceipt.getShortRevisionId();
                if (receiptRev != null && !receiptRev.isEmpty()) {
                    this.hostRevision = receiptRev;
                }
            }
            this.undoStack.markSavePoint();
        } else {
            this.latestFailedSubmissionSeq = seq;
        }
        this.statusMessage = effectiveReceipt.getMessage();
        publish();
        return effectiveReceipt;
    }

    private SaveSubmission allocatePendingSubmission(String expectedRevision, String pendingStatus) {
        final byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        final long seq = ++this.nextSubmissionSeq;
        this.latestSubmissionSeq = seq;
        final SaveSubmission submission = SaveSubmission.pending(
                this,
                this.bindingEpoch,
                this.hostBinding,
                seq,
                this.documentId,
                expectedRevision,
                this.source,
                bytes,
                this.lastKnownDiskBytes);
        this.pendingSubmissions.add(submission);
        this.lastSaveReceipt = null;
        this.statusMessage = pendingStatus;
        publish();
        return submission;
    }

    /// Rechecks captured token ownership, binding epoch/pending identity, effective read-only
    /// state, and dispatch context immediately after {@link #allocatePendingSubmission} publishes
    /// synchronously to listeners and before any async save target is invoked.
    private WtiSaveReceipt checkPendingSubmissionBeforeDispatch(
            SaveSubmission submission,
            long expectedEpoch,
            Object expectedHostBinding,
            String expectedDocId,
            WtiSaveTarget expectedDefaultTarget,
            WtiSaveTarget explicitTarget,
            WtiSaveTarget activeTarget) {
        final boolean tokenValid = submission != null
                && submission.belongsTo(this)
                && submission.submitted
                && !submission.settled
                && submission.bindingEpoch == expectedEpoch
                && Objects.equals(submission.hostBinding, expectedHostBinding)
                && submission.documentId.equals(expectedDocId);
        final boolean sameBindingAndDoc = this.bindingEpoch == expectedEpoch
                && Objects.equals(this.hostBinding, expectedHostBinding)
                && this.documentId.equals(expectedDocId);
        final boolean sameTargetContext = this.defaultSaveTarget == expectedDefaultTarget
                && (activeTarget == null
                        || ((explicitTarget != null || this.defaultSaveTarget == activeTarget)
                                && activeTarget.isAsynchronous()));
        final boolean stillPendingLatest = tokenValid
                && sameBindingAndDoc
                && isSubmissionActive(submission)
                && containsPendingSubmissionIdentity(submission)
                && submission.submissionSeq == this.latestSubmissionSeq;

        if (!sameBindingAndDoc || !sameTargetContext) {
            if (this.bindingAwaitingLoad) {
                return bindingAwaitingLoadSaveReceipt();
            }
            return WtiSaveReceipt.conflict(
                    "Save not dispatched: session binding, document, or save target changed before dispatch.",
                    "");
        }
        final WtiSaveReceipt blocked = checkSaveAllowed();
        if (blocked != null) {
            return blocked;
        }
        if (!stillPendingLatest) {
            return WtiSaveReceipt.conflict(
                    "Save not dispatched: pending save token was invalidated or superseded before dispatch.",
                    "");
        }
        return null;
    }

    /// Cleans up a pending submission that was invalidated during synchronous listener publication
    /// before dispatch, leaving any already-dispatched in-flight writes and any newly bound
    /// document state intact.
    private SaveSubmission abortPendingSubmissionBeforeDispatch(
            SaveSubmission submission,
            long expectedEpoch,
            Object expectedHostBinding,
            String expectedDocId,
            long previousLatestSubmissionSeq,
            String pendingStatus,
            WtiSaveReceipt abortReceipt) {
        if (submission != null) {
            submission.settled = true;
            removePendingSubmissionIdentity(submission);
        }
        final boolean sameEpoch = this.bindingEpoch == expectedEpoch;
        final boolean sameBindingAndDoc = sameEpoch
                && Objects.equals(this.hostBinding, expectedHostBinding)
                && this.documentId.equals(expectedDocId);
        if (sameEpoch && submission != null && this.latestSubmissionSeq == submission.submissionSeq) {
            this.latestSubmissionSeq = previousLatestSubmissionSeq;
        }
        if (sameBindingAndDoc && abortReceipt.getStatus() == WtiSaveReceipt.Status.READ_ONLY) {
            // Read-only lock changed before dispatch on the same binding/document: surface the
            // refusal receipt without invalidating any earlier already-dispatched writes.
            this.lastSaveReceipt = abortReceipt;
            this.statusMessage = abortReceipt.getMessage();
            publish();
        } else if (Objects.equals(this.hostBinding, expectedHostBinding)
                && this.documentId.equals(expectedDocId)
                && !this.bindingAwaitingLoad
                && this.pendingSubmissions.isEmpty()
                && pendingStatus.equals(this.statusMessage)) {
            // Only the target/dispatch context changed without a document load or active sibling
            // save: clear the stale "Saving ..." banner without poisoning a new target's receipt.
            this.statusMessage = abortReceipt.getMessage();
            publish();
        }
        return SaveSubmission.rejected(
                this,
                expectedEpoch,
                expectedHostBinding,
                expectedDocId,
                abortReceipt);
    }

    private boolean containsPendingSubmissionIdentity(SaveSubmission submission) {
        for (int i = 0; i < pendingSubmissions.size(); i++) {
            if (pendingSubmissions.get(i) == submission) {
                return true;
            }
        }
        return false;
    }

    private void removePendingSubmissionIdentity(SaveSubmission submission) {
        for (int i = pendingSubmissions.size() - 1; i >= 0; i--) {
            if (pendingSubmissions.get(i) == submission) {
                pendingSubmissions.remove(i);
            }
        }
    }

    private static String pendingSaveStatusMessage(String docId) {
        return "Saving " + docId + "...";
    }

    private String resolveSyncExpectedRevision(String explicitExpectedRevision) {
        if (explicitExpectedRevision != null) {
            return explicitExpectedRevision;
        }
        if (!this.hostRevision.isEmpty()) {
            return this.hostRevision;
        }
        return "v" + this.version;
    }

    private WtiSaveReceipt checkSaveAllowed() {
        if (hostReadOnly) {
            return readOnlySaveReceipt();
        }
        if (bindingAwaitingLoad) {
            return bindingAwaitingLoadSaveReceipt();
        }
        if (localReadOnly) {
            return readOnlySaveReceipt();
        }
        return null;
    }

    private WtiSaveReceipt validateSyntaxForSave() {
        final WtiDocResult check = strictSource.parse("save-check", source);
        if (!check.isSuccess()) {
            final String msg = "Save blocked: " + check.getFailure().getMessage()
                    + " at " + check.getFailure().getLine() + ":" + check.getFailure().getColumn();
            return WtiSaveReceipt.invalid(msg);
        }
        return null;
    }

    private void advanceBindingEpoch() {
        this.bindingEpoch++;
        this.latestSubmissionSeq = 0L;
        this.highestAckedSubmissionSeq = 0L;
        this.latestFailedSubmissionSeq = 0L;
        this.pendingSubmissions.clear();
    }

    private boolean isSubmissionActive(SaveSubmission submission) {
        return submission != null
                && submission.belongsTo(this)
                && submission.submitted
                && !submission.settled
                && submission.bindingEpoch == this.bindingEpoch
                && Objects.equals(submission.hostBinding, this.hostBinding)
                && submission.documentId.equals(this.documentId)
                && submission.submissionSeq > this.highestAckedSubmissionSeq;
    }

    private void pruneSupersededPendingSubmissions() {
        for (int i = pendingSubmissions.size() - 1; i >= 0; i--) {
            final SaveSubmission pending = pendingSubmissions.get(i);
            if (pending.submissionSeq <= this.highestAckedSubmissionSeq) {
                pendingSubmissions.remove(i);
            }
        }
    }

    private static String buildOlderRevisionAckStatus(WtiSaveReceipt receipt, boolean preservingNewerFailure) {
        final String rev = receipt.getShortRevisionId();
        final String suffix = preservingNewerFailure
                ? "; latest save failure preserved"
                : "; newer edits remain unsaved";
        if (rev != null && !rev.isEmpty()) {
            return "Saved earlier revision (" + rev + ")" + suffix;
        }
        return "Saved earlier revision" + suffix;
    }

    private static String bindingAwaitingLoadMessage() {
        return "Host binding changed \u2014 load matching document before editing or saving";
    }

    private static WtiSaveReceipt bindingAwaitingLoadSaveReceipt() {
        return WtiSaveReceipt.conflict(
                "Save blocked: host binding changed; load matching document before saving.",
                "");
    }

    private String hostReadOnlyMessage() {
        return hostReadOnlyReason.isEmpty()
                ? "Read-only (locked by host)"
                : "Read-only (locked by host: " + hostReadOnlyReason + ")";
    }

    private WtiSaveReceipt readOnlySaveReceipt() {
        if (hostReadOnly) {
            return new WtiSaveReceipt(
                    WtiSaveReceipt.Status.READ_ONLY,
                    hostReadOnlyMessage(),
                    "",
                    "",
                    0);
        }
        return WtiSaveReceipt.readOnly();
    }

    public SaveResult save(WtiDocumentStore store) {
        return new SaveResult(save(new LocalStoreWtiSaveTarget(store)));
    }

    // ---- internal editing / reparse / snapshot publication ----

    private boolean guardWritable() {
        if (hostReadOnly) {
            statusMessage = hostReadOnlyMessage();
            publish();
            return false;
        }
        if (bindingAwaitingLoad) {
            statusMessage = bindingAwaitingLoadMessage();
            publish();
            return false;
        }
        if (localReadOnly) {
            statusMessage = "Read-only card \u2014 press Ctrl+Shift+R or click Lock to edit";
            publish();
            return false;
        }
        return true;
    }

    private boolean guardClosedEmbedDeletion(int start, int end, boolean explicitSelection) {
        if (embedTracker.deletionWouldCutClosedEmbed(start, end, explicitSelection)) {
            statusMessage = "Closed section: open it to edit inside, or select the entire section and press Delete.";
            publish();
            return false;
        }
        return true;
    }

    private boolean executePlan(WtiDocumentTransform.EditPlan plan) {
        if (plan == null || !guardClosedEmbedSplice(plan.getEdit(), false)) {
            return false;
        }
        commitPlan(plan);
        return true;
    }

    private void commitPlan(WtiDocumentTransform.EditPlan plan) {
        commitEdit(plan.getEdit(), plan.getNewCaret(), plan.getEditKind(), plan.isStructural());
        if (!plan.getStatusMessage().isEmpty()) {
            statusMessage = plan.getStatusMessage();
            publish();
        }
    }

    private boolean executeCitationPlan(WtiCitationController.ActionPlan plan) {
        if (plan == null) {
            return false;
        }
        if (plan.edit != null && !applyEdit(plan.edit, plan.newCaret, plan.editKind, plan.structural)) {
            return false;
        }
        citationController.applyPostPlanState(plan);
        if (!plan.statusMessage.isEmpty()) {
            statusMessage = plan.statusMessage;
        }
        publish();
        return true;
    }

    private void morphIntoSectionEditor(WtiParserContextHelper.EmbedOpenerMatch opener) {
        final TextEdit edit = new TextEdit(caretOffset, caretOffset, "{}");
        if (!prepareInput(edit)) {
            return;
        }
        recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        linkController.clear();
        embedTracker.clearJustExited();
        final int newCaret = caretOffset + 1;
        applySpliceAndReparse(edit, newCaret, true);
        embedTracker.openAndFocusEnclosing(parseResult, newCaret);
        statusMessage = "Opened " + opener.getVariant().getBadge()
                + " section \u2014 type } to exit bottom, { to exit top";
        bumpStructureAndPublish();
    }

    private void exitActiveEmbed(long embedId, JustExitedSide side) {
        final SyntaxNode embedNode = embedTracker.getEmbed(embedId);
        if (embedNode == null) {
            embedTracker.collapse(embedId);
            publish();
            return;
        }
        if (!isReadOnly()) {
            recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        }
        linkController.clear();
        embedTracker.markExited(embedId, side);
        final int targetOffset = side == JustExitedSide.BEFORE_TOP
                ? embedNode.offset()
                : embedNode.endOffset();
        caretOffset = WtiParserContextHelper.clampToCodePointBoundary(source, targetOffset, true);
        selectionAnchor = caretOffset;
        statusMessage = side == JustExitedSide.BEFORE_TOP
                ? "Exited top \u2014 Right/Down to re-enter, keep typing to collapse"
                : "Exited bottom \u2014 Left/Up to re-enter, keep typing to collapse";
        bumpStructureAndPublish();
    }

    private boolean tryUnwindEmptyEmbed() {
        final long activeId = embedTracker.activeEmbedId();
        if (activeId <= 0) {
            return false;
        }
        final SyntaxNode embedNode = embedTracker.getEmbed(activeId);
        final TextSpan body = WtiParserContextHelper.embedBodySpan(embedNode);
        if (embedNode == null || body == null || body.start() != body.end()
                || caretOffset != body.start() || embedNode.firstChildToken(SyntaxKind.RBRACE) == null) {
            return false;
        }
        final SyntaxToken lbrace = embedNode.firstChildToken(SyntaxKind.LBRACE);
        final SyntaxToken rbrace = embedNode.firstChildToken(SyntaxKind.RBRACE);
        if (lbrace == null || rbrace == null) {
            return false;
        }
        final TextEdit edit = TextEdit.delete(lbrace.offset(), rbrace.endOffset());
        if (!guardClosedEmbedSplice(edit, false)) {
            return true; // Handled by the guard; do not fall back to deleting one brace.
        }
        recordUndo(WtiLiveUndoStack.EditKind.STRUCTURAL);
        embedTracker.collapse(activeId);
        applySpliceAndReparse(edit, lbrace.offset(), true);
        statusMessage = "Unwound empty section";
        bumpStructureAndPublish();
        return true;
    }

    private void recordUndo(WtiLiveUndoStack.EditKind kind) {
        undoStack.recordBeforeEdit(captureUndoFrame(kind), kind, embedTracker.activeEmbedId());
    }

    /// Evaluate the final set of closed sections without consuming the user's re-entry point.
    private boolean prepareInput(TextEdit edit) {
        if (!guardClosedEmbedSplice(edit, true)) {
            return false;
        }
        closePendingSection();
        return true;
    }

    private void closePendingSection() {
        final long closingId = embedTracker.pendingClosure(caretOffset);
        if (closingId > 0) {
            embedTracker.collapse(closingId);
            structureEpoch++;
        }
    }

    /// Only direct input or deletion of the exact selection may consume whole closed
    /// sections. A transform can cover the same range without being a direct edit.
    private boolean guardClosedEmbedSplice(TextEdit edit, boolean directInput) {
        final boolean explicitSelection = directInput && caretOffset != selectionAnchor
                && edit.start() == Math.min(caretOffset, selectionAnchor)
                && edit.end() == Math.max(caretOffset, selectionAnchor);
        if (!guardClosedEmbedDeletion(edit.start(), edit.end(), explicitSelection)) {
            return false;
        }
        if (!embedTracker.preservesClosedEmbeds(Collections.singletonList(edit), explicitSelection,
                embedTracker.pendingClosure(caretOffset),
                () -> WtiParser.parse(edit.applyTo(source)))) {
            statusMessage = "Closed section: this nearby edit would change its structure. No changes made.";
            publish();
            return false;
        }
        return true;
    }

    private boolean applyEdit(TextEdit edit, int newCaret, WtiLiveUndoStack.EditKind editKind, boolean structural) {
        if (!guardClosedEmbedSplice(edit, false)) {
            return false;
        }
        commitEdit(edit, newCaret, editKind, structural);
        return true;
    }

    /// Called only once the exact edit has been accepted and any pending closure applied.
    private void commitEdit(TextEdit edit, int newCaret, WtiLiveUndoStack.EditKind editKind, boolean structural) {
        recordUndo(editKind);
        applySpliceAndReparse(edit, newCaret, structural);
        if (editKind == WtiLiveUndoStack.EditKind.DELETE_RUN) {
            linkController.updateAfterDeletion(edit, parseResult);
        }
        if (structural) {
            bumpStructureAndPublish();
        } else {
            publish();
        }
    }

    // Low-level commit for preflighted text edits and intentional structural commands.
    private void applySpliceAndReparse(TextEdit edit, int newCaret, boolean forceStructureBump) {
        final ParseResult oldResult = this.parseResult;
        final String newSource = edit.applyTo(this.source);
        final Reparser.Reparse reparse = Reparser.reparse(oldResult, edit);
        this.source = newSource;
        this.parseResult = reparse.result();
        this.caretOffset = WtiParserContextHelper.clampToCodePointBoundary(newSource, newCaret, true);
        this.selectionAnchor = this.caretOffset;
        if (embedTracker.trackAndReindex(reparse, this.parseResult, this.caretOffset) || forceStructureBump) {
            structureEpoch++;
        }
    }

    private WtiLiveUndoStack.UndoFrame captureUndoFrame(WtiLiveUndoStack.EditKind kind) {
        return new WtiLiveUndoStack.UndoFrame(
                source,
                caretOffset,
                selectionAnchor,
                embedTracker.snapshotOpenIds(),
                embedTracker.snapshotFocusIds(),
                embedTracker.getJustExitedEmbedId(),
                embedTracker.getJustExitedSide(),
                kind,
                embedTracker.activeEmbedId(),
                embedTracker.getIdsByEmbed().values());
    }

    private void restoreUndoFrame(WtiLiveUndoStack.UndoFrame frame) {
        this.source = frame.getSource();
        this.parseResult = WtiParser.parse(this.source);
        this.caretOffset = WtiParserContextHelper.clampToCodePointBoundary(this.source, frame.getCaretOffset(), true);
        this.selectionAnchor = WtiParserContextHelper.clampToCodePointBoundary(
                this.source, frame.getSelectionAnchor(), true);
        embedTracker.restoreFromUndo(
                this.parseResult,
                frame.getEmbedIdsInSourceOrder(),
                frame.getOpenEmbedIds(),
                frame.getFocusStackIds(),
                frame.getJustExitedEmbedId(),
                frame.getJustExitedSide());
        linkController.clear();
        citationController.clear();
    }

    private void bumpStructureAndPublish() {
        structureEpoch++;
        publish();
    }

    private void publish() {
        linkController.clearIfStructureChanged();
        version++;
        final LineIndex lineIndex = parseResult.lines();
        final int clampedCaret = Math.max(0, Math.min(caretOffset, source.length()));
        final int line = lineIndex.line(clampedCaret) + 1;
        final int col = lineIndex.column(clampedCaret) + 1;

        final List<Diagnostic> diagnostics = parseResult.diagnostics();
        final BlockNode rootBlock = WtiBlockTreeProjector.buildRoot(
                parseResult,
                embedTracker.getIdsByEmbed(),
                embedTracker.getOpenEmbedIds(),
                embedTracker.activeEmbedId(),
                embedTracker.getJustExitedEmbedId(),
                embedTracker.getJustExitedSide(),
                diagnostics);
        final List<InlineLinkSpan> linkSpans = WtiBlockTreeProjector.collectLinkSpans(parseResult.root());
        final List<InlineStyleSpan> styleSpans = WtiBlockTreeProjector.collectStyleSpans(parseResult.root());
        final String activeDocPath = embedTracker.buildCanonicalDocPath(documentId, parseResult);
        final List<WtiPinHealthScanner.PinIssue> pinIssues =
                WtiPinHealthScanner.scan(parseResult.root(), citationController.getProvider());

        final boolean dirty = !source.equals(savedSource);
        final boolean behindSave = undoStack.isBehindSavePoint();
        String effectiveStatus = statusMessage;
        if (behindSave && dirty && !effectiveStatus.contains("behind save")) {
            effectiveStatus = "Undo behind save point \u00b7 " + effectiveStatus;
        }

        this.currentSnapshot = new DocumentSnapshot(
                version,
                structureEpoch,
                source,
                caretOffset,
                selectionAnchor,
                line,
                col,
                dirty,
                isReadOnly(),
                behindSave,
                lastSaveReceipt,
                undoStack.canUndo(),
                undoStack.canRedo(),
                embedTracker.activeEmbedId(),
                embedTracker.getJustExitedEmbedId(),
                embedTracker.getJustExitedSide(),
                embedTracker.buildFocusTrail(),
                rootBlock,
                linkSpans,
                styleSpans,
                diagnostics,
                linkController.toSnapshot(),
                citationController.toSnapshot(),
                activeDocPath,
                pinIssues,
                effectiveStatus);

        for (int i = 0; i < listeners.size(); i++) {
            listeners.get(i).onSnapshotChanged(this.currentSnapshot);
        }
    }

}
