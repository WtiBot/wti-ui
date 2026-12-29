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

    public interface Listener {
        void onSnapshotChanged(DocumentSnapshot snapshot);
    }

    private final WtiR2DocSource strictSource = WtiR2DocSource.strictForEditing();
    private final WtiLiveUndoStack undoStack = new WtiLiveUndoStack();
    private final WtiEmbedFocusTracker embedTracker = new WtiEmbedFocusTracker();
    private final WtiLinkIntentController linkController;
    private final WtiCitationController citationController = new WtiCitationController();
    private final List<Listener> listeners = new ArrayList<Listener>();

    private WtiSaveTarget defaultSaveTarget;
    private String documentId = "";
    private String source = "";
    private String savedSource = "";
    private byte[] lastKnownDiskBytes;
    private WtiSaveReceipt lastSaveReceipt;
    private boolean readOnly;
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
        this.defaultSaveTarget = saveTarget;
    }

    public boolean isReadOnly() {
        return readOnly;
    }

    public void setReadOnly(boolean readOnly) {
        if (this.readOnly == readOnly) {
            return;
        }
        this.readOnly = readOnly;
        if (readOnly) {
            linkController.clear();
            citationController.clear();
        }
        statusMessage = readOnly ? "Read-only (Ctrl+Shift+R to edit)" : "Editing enabled";
        publish();
    }

    public void toggleReadOnly() {
        setReadOnly(!readOnly);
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
        this.documentId = documentId == null ? "untitled" : documentId;
        this.source = newSource == null ? "" : newSource;
        this.savedSource = this.source;
        this.lastKnownDiskBytes = diskBytes == null ? null : Arrays.copyOf(diskBytes, diskBytes.length);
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
        if (readOnly) {
            final WtiSaveReceipt refused = WtiSaveReceipt.readOnly();
            this.lastSaveReceipt = refused;
            statusMessage = refused.getMessage();
            publish();
            return refused;
        }
        return persist(target);
    }

    /** Internal board bootstrap: materialize only a clean seed with no existing disk baseline. */
    public WtiSaveReceipt materializeCleanSeed(WtiSaveTarget target) {
        if (target == null || lastKnownDiskBytes != null || !source.equals(savedSource)) {
            return WtiSaveReceipt.conflict("No clean unsaved seed to materialize.", "");
        }
        return persist(target);
    }

    private WtiSaveReceipt persist(WtiSaveTarget target) {
        final WtiSaveTarget active = target != null ? target : defaultSaveTarget;
        if (active == null) {
            final WtiSaveReceipt err = WtiSaveReceipt.ioError("No save target configured");
            this.lastSaveReceipt = err;
            statusMessage = err.getMessage();
            publish();
            return err;
        }
        final WtiDocResult check = strictSource.parse("save-check", source);
        if (!check.isSuccess()) {
            final String msg = "Save blocked: " + check.getFailure().getMessage()
                    + " at " + check.getFailure().getLine() + ":" + check.getFailure().getColumn();
            final WtiSaveReceipt invalid = WtiSaveReceipt.invalid(msg);
            this.lastSaveReceipt = invalid;
            statusMessage = msg;
            publish();
            return invalid;
        }
        final byte[] bytes = source.getBytes(StandardCharsets.UTF_8);
        final WtiSaveReceipt receipt = active.save(documentId, "v" + version, bytes, lastKnownDiskBytes);
        this.lastSaveReceipt = receipt;
        if (receipt.isSuccess()) {
            this.savedSource = source;
            this.lastKnownDiskBytes = Arrays.copyOf(bytes, bytes.length);
            this.undoStack.markSavePoint();
        }
        this.statusMessage = receipt.getMessage();
        publish();
        return receipt;
    }

    public SaveResult save(WtiDocumentStore store) {
        return new SaveResult(save(new LocalStoreWtiSaveTarget(store)));
    }

    // ---- internal editing / reparse / snapshot publication ----

    private boolean guardWritable() {
        if (readOnly) {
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
        if (!readOnly) {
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
                readOnly,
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
