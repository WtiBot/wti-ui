package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.parse.Reparser;
import de.mocra.cy.lang.parse.TextEdit;
import de.mocra.cy.lang.parse.WtiParser;
import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.LineIndex;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;
import de.mocra.cy.lang.syntax.TextSpan;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.BlockNode;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.BreadcrumbEntry;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineLinkSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineStyleSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.JustExitedSide;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentMode;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentSnapshot;
import net.wti.ui.demo.wtilang.r2.WtiR2DocSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// Authoritative lossless source buffer and keyboard-first editing state machine over
/// the vendored r2 parser ({@code de.mocra.cy.lang.*}, zero LibGDX dependencies).
///
/// Widgets never regenerate `.wti` source: every keystroke, popover pick, paste, or
/// `{`/`}` transition applies a minimal {@link TextEdit} splice, incrementally reparses
/// via {@link Reparser}, tracks surviving embed nodes (falling back cleanly to offset
/// matching if {@code track()} drops a node), and publishes an immutable
/// {@link DocumentSnapshot}.
public final class WtiLiveEditorSession {

    public enum Direction {
        LEFT,
        RIGHT,
        UP,
        DOWN
    }

    public static final class SaveResult {

        private final boolean saved;
        private final boolean conflict;
        private final boolean invalidSyntax;
        private final String message;

        private SaveResult(boolean saved, boolean conflict, boolean invalidSyntax, String message) {
            this.saved = saved;
            this.conflict = conflict;
            this.invalidSyntax = invalidSyntax;
            this.message = message;
        }

        public static SaveResult ok(String message) {
            return new SaveResult(true, false, false, message);
        }

        public static SaveResult conflict(String message) {
            return new SaveResult(false, true, false, message);
        }

        public static SaveResult invalid(String message) {
            return new SaveResult(false, false, true, message);
        }

        public static SaveResult ioError(String message) {
            return new SaveResult(false, false, false, message);
        }

        public boolean isSaved() {
            return saved;
        }

        public boolean isConflict() {
            return conflict;
        }

        public boolean isInvalidSyntax() {
            return invalidSyntax;
        }

        public String getMessage() {
            return message;
        }
    }

    public interface Listener {
        void onSnapshotChanged(DocumentSnapshot snapshot);
    }

    private static final long ROOT_EMBED_ID = 0L;

    private final WtiR2DocSource strictSource = WtiR2DocSource.strictForEditing();
    private final WtiLiveUndoStack undoStack = new WtiLiveUndoStack();
    private final List<Listener> listeners = new ArrayList<Listener>();

    private WtiLinkTargetProvider targetProvider;
    private WtiCitationProvider citationProvider = new InMemoryWtiCitationProvider();
    private WtiSaveTarget defaultSaveTarget;
    private String documentId = "";
    private String source = "";
    private String savedSource = "";
    private byte[] lastKnownDiskBytes;
    private WtiSaveReceipt lastSaveReceipt;
    private boolean readOnly;
    private ParseResult parseResult;

    private long nextEmbedId = 1L;
    private Map<Long, SyntaxNode> embedsById = new LinkedHashMap<Long, SyntaxNode>();
    private Map<SyntaxNode, Long> idsByEmbed = new LinkedHashMap<SyntaxNode, Long>();
    private final Set<Long> openEmbedIds = new LinkedHashSet<Long>();
    private final List<Long> focusStackIds = new ArrayList<Long>();
    private long justExitedEmbedId = -1L;
    private JustExitedSide justExitedSide;

    private int caretOffset;
    private int selectionAnchor;
    private long version = 1L;
    private long structureEpoch = 1L;
    private String statusMessage = "Ready — type [label] or ->{ to author inline";

    // Link editor intent state
    private LinkIntentMode linkIntentMode;
    private int intentNodeStart;
    private int intentNodeEnd;
    private int intentLabelStart;
    private int intentLabelEnd;
    private String intentRawLabel = "";
    private String intentQueryText = "";
    private boolean intentExistingEmbed;
    private long intentEmbedId = -1L;
    private long latestQueryRevision;
    private int inlineSelectedIndex;
    private List<WtiLinkSuggestion> latestSuggestions = Collections.emptyList();

    // Citation workflow intent state (`@person` -> statement search -> interactive chunk resizer)
    private WtiCitationIntentSnapshot.Mode citationMode;
    private int citeTriggerStart = -1;
    private int citeTriggerEnd = -1;
    private String citeAuthorHandle = "";
    private String citeQueryText = "";
    private List<WtiCitationProvider.PersonSummary> citeAuthors = Collections.emptyList();
    private List<WtiCitationProvider.StatementMatch> citeMatches = Collections.emptyList();
    private int citeSelectedIndex;
    private boolean citePopupFocused;
    private String citeSourceLabel = "";
    private WtiCitationStatement citeStatement;
    private int citeSliceStart;
    private int citeSliceEnd;
    private boolean citeRematched;
    private String citeUnavailableReason = "";

    private DocumentSnapshot currentSnapshot;

    public WtiLiveEditorSession(WtiLinkTargetProvider targetProvider) {
        this.targetProvider = targetProvider;
        loadDocument("untitled", "", null);
    }

    public void setTargetProvider(WtiLinkTargetProvider targetProvider) {
        this.targetProvider = targetProvider;
    }

    public WtiCitationProvider getCitationProvider() {
        return citationProvider;
    }

    public void setCitationProvider(WtiCitationProvider citationProvider) {
        this.citationProvider = citationProvider == null ? new InMemoryWtiCitationProvider() : citationProvider;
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
            clearLinkIntent();
            clearCitationIntent();
        }
        statusMessage = readOnly ? "Read-only (Ctrl+Shift+R to edit)" : "Editing enabled";
        publish();
    }

    public void toggleReadOnly() {
        setReadOnly(!readOnly);
    }

    /// Returns current section labels in document order for live cross-panel link autocomplete.
    public List<String> collectSectionLabels() {
        final List<String> out = new ArrayList<String>();
        for (SyntaxNode node : embedsById.values()) {
            final String label = WtiParserContextHelper.rawLabelText(node);
            if (!label.isEmpty() && !out.contains(label)) {
                out.add(label);
            }
        }
        return out;
    }

    private boolean guardWritable() {
        if (readOnly) {
            statusMessage = "Read-only card — press Ctrl+Shift+R or click Lock to edit";
            publish();
            return false;
        }
        return true;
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
        return linkIntentMode == LinkIntentMode.POPOVER_ENGAGED;
    }

    public boolean isAmbientLinkIntentActive() {
        return linkIntentMode == LinkIntentMode.AMBIENT
                || linkIntentMode == LinkIntentMode.INLINE_TARGET;
    }

    public boolean isInlineTargetMode() {
        return linkIntentMode == LinkIntentMode.INLINE_TARGET;
    }

    /// Moves the highlighted suggestion in inline target mode without stealing keyboard focus.
    public boolean stepInlineSuggestion(int delta) {
        if (linkIntentMode != LinkIntentMode.INLINE_TARGET || latestSuggestions.isEmpty()) {
            return false;
        }
        inlineSelectedIndex = (inlineSelectedIndex + delta + latestSuggestions.size()) % latestSuggestions.size();
        publish();
        return true;
    }

    /// Commits the highlighted inline target suggestion (closes `)` automatically) as one undo step.
    public boolean commitInlineSuggestion() {
        if (linkIntentMode != LinkIntentMode.INLINE_TARGET || latestSuggestions.isEmpty()) {
            return false;
        }
        final int idx = Math.max(0, Math.min(inlineSelectedIndex, latestSuggestions.size() - 1));
        applyLinkSuggestion(latestSuggestions.get(idx));
        return true;
    }

    /// Switches the currently focused Section Editor's variant (`Alt+1..4`) without leaving the body.
    public boolean changeActiveEmbedVariant(WtiEmbedVariant variant) {
        final long activeId = activeEmbedId();
        if (activeId <= 0 || variant == null) {
            return false;
        }
        changeEmbedVariant(activeId, variant);
        return true;
    }

    /// Wraps the current selection (or unwraps if already wrapped with `prefix`/`suffix`).
    public void wrapSelection(String prefix, String suffix) {
        if (!guardWritable()) {
            return;
        }
        final String p = prefix == null ? "" : prefix;
        final String s = suffix == null ? "" : suffix;
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        final String inner = source.substring(selStart, selEnd);
        if (!p.isEmpty() && !s.isEmpty()
                && inner.length() >= p.length() + s.length()
                && inner.startsWith(p) && inner.endsWith(s)) {
            final String unwrapped = inner.substring(p.length(), inner.length() - s.length());
            applyEdit(
                    new TextEdit(selStart, selEnd, unwrapped),
                    selStart + unwrapped.length(),
                    WtiLiveUndoStack.EditKind.STRUCTURAL,
                    false);
            statusMessage = "Removed formatting";
            publish();
            return;
        }
        final String replacement = p + inner + s;
        final int newCaret = selStart == selEnd
                ? selStart + p.length()
                : selStart + replacement.length();
        applyEdit(
                new TextEdit(selStart, selEnd, replacement),
                newCaret,
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false);
    }

    /// Wraps the selection as `[label]` (or inserts `[]` with caret inside) and opens ambient link intent.
    public void wrapSelectionAsLink() {
        if (!guardWritable()) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        final String inner = source.substring(selStart, selEnd);
        final String replacement = "[" + inner + "]";
        final int newCaret = selStart == selEnd
                ? selStart + 1
                : selStart + replacement.length();
        applyEdit(
                new TextEdit(selStart, selEnd, replacement),
                newCaret,
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false);
        if (selStart != selEnd) {
            final SyntaxNode link = WtiParserContextHelper.findLinkEndingAt(parseResult, caretOffset);
            if (link != null) {
                activateLinkIntent(link, LinkIntentMode.AMBIENT, "");
                statusMessage = "Link created — keep typing ->{ or Tab / Ctrl+Space for options";
                publish();
            }
        }
    }

    /// Replaces the session with a freshly loaded document, resetting undo and open state.
    public void loadDocument(String documentId, String newSource, byte[] diskBytes) {
        this.documentId = documentId == null ? "untitled" : documentId;
        this.source = newSource == null ? "" : newSource;
        this.savedSource = this.source;
        this.lastKnownDiskBytes = diskBytes == null ? null : Arrays.copyOf(diskBytes, diskBytes.length);
        this.lastSaveReceipt = null;
        this.parseResult = WtiParser.parse(this.source);
        this.undoStack.clear();
        this.nextEmbedId = 1L;
        this.openEmbedIds.clear();
        this.focusStackIds.clear();
        this.justExitedEmbedId = -1L;
        this.justExitedSide = null;
        this.caretOffset = 0;
        this.selectionAnchor = 0;
        clearLinkIntent();
        clearCitationIntent();
        reindexEmbedsFresh();
        this.statusMessage = "Loaded " + this.documentId + " (" + this.source.length() + " chars)";
        bumpStructureAndPublish();
    }

    /// Moves caret (and optionally extends selection) using UTF-16 code-point-safe clamping.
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
        syncFocusStackWithCaret();
        if (linkIntentMode != null && (safe < intentNodeStart || safe > intentNodeEnd + 8)) {
            clearLinkIntent();
        }
        if (citationMode != null && (safe < citeTriggerStart || safe > citeTriggerEnd)) {
            clearCitationIntent();
        }
        publish();
    }

    public void selectAll() {
        selectionAnchor = 0;
        caretOffset = source.length();
        undoStack.breakCoalescing();
        clearLinkIntent();
        publish();
    }

    public void selectRange(int anchor, int caret) {
        final int safeAnchor = WtiParserContextHelper.clampToCodePointBoundary(source, anchor, true);
        final int safeCaret = WtiParserContextHelper.clampToCodePointBoundary(source, caret, true);
        this.selectionAnchor = safeAnchor;
        this.caretOffset = safeCaret;
        undoStack.breakCoalescing();
        syncFocusStackWithCaret();
        clearLinkIntent();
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
        if (dir < 0) {
            setCaret(WtiWordNavigator.wordStartLeft(source, caretOffset), extendSelection);
        } else if (dir > 0) {
            setCaret(WtiWordNavigator.wordEndRight(source, caretOffset), extendSelection);
        }
    }

    public void deleteWordBackward() {
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (selStart != selEnd) {
            backspace();
            return;
        }
        final int target = WtiWordNavigator.wordStartLeft(source, caretOffset);
        if (target < caretOffset) {
            applyEdit(
                    new TextEdit(target, caretOffset, ""),
                    target,
                    WtiLiveUndoStack.EditKind.STRUCTURAL,
                    true);
        }
    }

    public void deleteWordForward() {
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (selStart != selEnd) {
            deleteForward();
            return;
        }
        final int target = WtiWordNavigator.wordEndRight(source, caretOffset);
        if (target > caretOffset) {
            applyEdit(
                    new TextEdit(caretOffset, target, ""),
                    caretOffset,
                    WtiLiveUndoStack.EditKind.STRUCTURAL,
                    true);
        }
    }

    /// Cuts the current selection, returning exact deleted text (or empty string if none).
    public String cutSelection() {
        final String selected = getSelectedText();
        if (selected.isEmpty()) {
            return "";
        }
        backspace();
        statusMessage = "Cut " + selected.length() + " chars";
        publish();
        return selected;
    }

    /// Explicit opt-in paste that escapes `{` and `}` so literal braces never affect section syntax.
    public void pasteEscapingBraces(String text) {
        if (text == null || text.isEmpty()) {
            return;
        }
        final String escaped = text.replace("{", "\\{").replace("}", "\\}");
        paste(escaped);
        statusMessage = "Pasted " + text.length() + " chars (braces escaped)";
        publish();
    }

    /// Wraps the current selection into a new open Section Editor in one atomic undoable step.
    /// Returns the newly opened embed ID (or -1 if read-only / failed).
    public long extractSelectionToSection(WtiEmbedVariant variant, String defaultLabel) {
        if (!guardWritable()) {
            return -1L;
        }
        final WtiEmbedVariant v = variant == null ? WtiEmbedVariant.SEPARATE_LARGE : variant;
        final String label = (defaultLabel == null || defaultLabel.trim().isEmpty()) ? "section" : defaultLabel.trim();
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        final String inner = source.substring(selStart, selEnd);
        final String header = v.getOpenDelim() + label + v.getCloseDelim() + v.getArrow() + "{";
        final String replacement = header + inner + "}";
        final int bodyCaret = selStart + header.length() + inner.length();

        undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                WtiLiveUndoStack.EditKind.STRUCTURAL, activeEmbedId());
        clearLinkIntent();
        justExitedEmbedId = -1L;
        justExitedSide = null;
        applySpliceAndReparse(new TextEdit(selStart, selEnd, replacement), bodyCaret, true);

        long createdId = -1L;
        final SyntaxNode embedNode = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, bodyCaret);
        if (embedNode != null) {
            final Long id = idsByEmbed.get(embedNode);
            if (id != null) {
                createdId = id.longValue();
                openEmbedIds.add(id);
                pushFocus(id);
            }
        }
        statusMessage = inner.isEmpty()
                ? "Inserted " + v.getBadge() + " section"
                : "Extracted selection to " + v.getBadge() + " section";
        bumpStructureAndPublish();
        return createdId;
    }

    /// Inserts a fresh empty Section Editor at caret and opens it immediately with focus inside.
    public void insertSectionAtCaret(WtiEmbedVariant variant, String defaultLabel) {
        final int pos = Math.min(caretOffset, selectionAnchor);
        selectionAnchor = pos;
        caretOffset = pos;
        extractSelectionToSection(variant, defaultLabel);
    }

    /// Restores the last saved snapshot as an undoable structural step (so revert itself can be undone).
    public boolean revertToSaved() {
        if (source.equals(savedSource)) {
            return false;
        }
        undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                WtiLiveUndoStack.EditKind.STRUCTURAL, activeEmbedId());
        this.source = this.savedSource;
        this.parseResult = WtiParser.parse(this.source);
        this.caretOffset = WtiParserContextHelper.clampToCodePointBoundary(this.source, this.caretOffset, true);
        this.selectionAnchor = this.caretOffset;
        this.openEmbedIds.clear();
        this.focusStackIds.clear();
        this.justExitedEmbedId = -1L;
        this.justExitedSide = null;
        clearLinkIntent();
        reindexEmbedsFresh();
        statusMessage = "Reverted to saved version";
        bumpStructureAndPublish();
        return true;
    }

    /// Exits all nested open sections back to the root document cleanly.
    public void exitToRoot() {
        if (focusStackIds.isEmpty()) {
            return;
        }
        final long outermost = focusStackIds.get(0);
        final SyntaxNode node = embedsById.get(outermost);
        focusStackIds.clear();
        justExitedEmbedId = -1L;
        justExitedSide = null;
        clearLinkIntent();
        if (node != null) {
            caretOffset = WtiParserContextHelper.clampToCodePointBoundary(source, node.endOffset(), true);
            selectionAnchor = caretOffset;
        }
        statusMessage = "Returned to document root";
        bumpStructureAndPublish();
    }

    public boolean hasLinkAtCaret() {
        return WtiParserContextHelper.findLinkOrEmbedAtCaret(parseResult, caretOffset) != null;
    }

    /// Renames an embed's label text atomically, leaving delimiters, arrow, and body untouched.
    public boolean renameEmbedLabel(long embedId, String newRawLabel) {
        if (newRawLabel == null) {
            return false;
        }
        final String trimmed = newRawLabel.replace("\r", "").replace("\n", "").trim();
        if (trimmed.isEmpty()) {
            statusMessage = "Section label cannot be empty";
            publish();
            return false;
        }
        final SyntaxNode embedNode = embedsById.get(embedId);
        final TextSpan labelSpan = WtiParserContextHelper.labelSpan(embedNode);
        if (embedNode == null || labelSpan == null) {
            return false;
        }
        final String current = source.substring(labelSpan.start(), labelSpan.end());
        if (current.equals(trimmed)) {
            return false;
        }
        final int delta = trimmed.length() - (labelSpan.end() - labelSpan.start());
        final int newCaret = caretOffset <= labelSpan.start()
                ? caretOffset
                : Math.max(labelSpan.start() + trimmed.length(), caretOffset + delta);
        undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                WtiLiveUndoStack.EditKind.STRUCTURAL, embedId);
        applySpliceAndReparse(new TextEdit(labelSpan.start(), labelSpan.end(), trimmed), newCaret, true);
        statusMessage = "Renamed section to " + trimmed;
        bumpStructureAndPublish();
        return true;
    }

    public List<WtiTextSearcher.MatchSpan> findMatches(String query, boolean caseSensitive) {
        return WtiTextSearcher.findAll(source, query, caseSensitive);
    }

    /// Selects `[start, end)` and auto-expands any collapsed enclosing embeds so the match is visible.
    public void jumpToMatch(int start, int end) {
        final int safeStart = WtiParserContextHelper.clampToCodePointBoundary(source, start, true);
        final int safeEnd = WtiParserContextHelper.clampToCodePointBoundary(source, end, false);
        boolean expandedAny = false;
        if (!source.isEmpty()) {
            final int probe = Math.max(0, Math.min(safeStart, source.length() - 1));
            final List<SyntaxNode> ancestors = parseResult.root().ancestorsAtOrEnd(probe);
            for (int i = 0; i < ancestors.size(); i++) {
                final SyntaxNode n = ancestors.get(i);
                if (n.kind() == SyntaxKind.EMBED) {
                    final Long id = idsByEmbed.get(n);
                    if (id != null && openEmbedIds.add(id)) {
                        expandedAny = true;
                    }
                }
            }
        }
        this.selectionAnchor = safeStart;
        this.caretOffset = safeEnd;
        this.justExitedEmbedId = -1L;
        this.justExitedSide = null;
        undoStack.breakCoalescing();
        syncFocusStackWithCaret();
        clearLinkIntent();
        if (expandedAny) {
            bumpStructureAndPublish();
        } else {
            publish();
        }
    }

    /// Replaces the currently selected match if it equals `query` and returns true.
    public boolean replaceSelectionIfMatches(String query, String replacement, boolean caseSensitive) {
        if (query == null || query.isEmpty()) {
            return false;
        }
        final int s = Math.min(caretOffset, selectionAnchor);
        final int e = Math.max(caretOffset, selectionAnchor);
        if (s == e) {
            return false;
        }
        final String selected = source.substring(s, e);
        final boolean matches = caseSensitive ? selected.equals(query) : selected.equalsIgnoreCase(query);
        if (!matches) {
            return false;
        }
        final String rep = replacement == null ? "" : replacement;
        applyEdit(new TextEdit(s, e, rep), s + rep.length(), WtiLiveUndoStack.EditKind.STRUCTURAL, true);
        statusMessage = "Replaced 1 match";
        publish();
        return true;
    }

    /// Replaces all non-overlapping matches in a single atomic undoable edit.
    public int replaceAllMatches(String query, String replacement, boolean caseSensitive) {
        final List<WtiTextSearcher.MatchSpan> matches = WtiTextSearcher.findAll(source, query, caseSensitive);
        if (matches.isEmpty()) {
            return 0;
        }
        final String rep = replacement == null ? "" : replacement;
        final StringBuilder sb = new StringBuilder(source.length() + matches.size() * rep.length());
        int cursor = 0;
        for (int i = 0; i < matches.size(); i++) {
            final WtiTextSearcher.MatchSpan m = matches.get(i);
            sb.append(source, cursor, m.getStart());
            sb.append(rep);
            cursor = m.getEnd();
        }
        sb.append(source, cursor, source.length());
        final String updated = sb.toString();
        undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                WtiLiveUndoStack.EditKind.STRUCTURAL, activeEmbedId());
        applySpliceAndReparse(new TextEdit(0, source.length(), updated),
                Math.min(caretOffset, updated.length()), true);
        statusMessage = "Replaced " + matches.size() + " match" + (matches.size() == 1 ? "" : "es");
        bumpStructureAndPublish();
        return matches.size();
    }

    public String getSelectedText() {
        final int start = Math.min(caretOffset, selectionAnchor);
        final int end = Math.max(caretOffset, selectionAnchor);
        return start == end ? "" : source.substring(start, end);
    }

    /// Main character-entry entry point enforcing all keyboard-first authoring rules.
    public void typeChar(char ch) {
        if (!guardWritable()) {
            return;
        }
        if (ch == '\r' || ch == '\n') {
            insertNewline();
            return;
        }
        // Ignore control chars other than tab (handled explicitly by engageLinkPopover).
        if (ch < 32 || ch == 127) {
            return;
        }

        // Lingering JUST_EXITED auto-closes once the user continues typing outside it.
        if (justExitedEmbedId > 0) {
            final long closing = justExitedEmbedId;
            if (!isCaretInsideEmbedBody(closing)) {
                openEmbedIds.remove(closing);
                justExitedEmbedId = -1L;
                justExitedSide = null;
                structureEpoch++;
            }
        }

        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);

        // 1. Typing `{`: either morph `[label]->`/`(label)<-` into a nested Section Editor,
        //    or jump out the TOP of the active Section Editor (bare unescaped `{`).
        if (ch == '{' && selStart == selEnd) {
            final WtiParserContextHelper.EmbedOpenerMatch opener =
                    WtiParserContextHelper.findEmbedOpenerBeforeBrace(parseResult, source, caretOffset);
            if (opener != null) {
                morphIntoSectionEditor(opener);
                return;
            }
            final long activeId = activeEmbedId();
            if (activeId > 0 && !WtiParserContextHelper.isBraceLiteralAt(parseResult, caretOffset, '{')) {
                exitActiveEmbed(activeId, JustExitedSide.BEFORE_TOP);
                return;
            }
        }

        // 2. Typing `}`: unescaped, non-literal `}` exits the bottom of the active Section Editor
        //    (stepping over the auto-paired closing brace without duplicating it).
        if (ch == '}' && selStart == selEnd) {
            final long activeId = activeEmbedId();
            if (activeId > 0 && !WtiParserContextHelper.isBraceLiteralAt(parseResult, caretOffset, '}')) {
                exitActiveEmbed(activeId, JustExitedSide.AFTER_BOTTOM);
                return;
            }
        }

        // 3. Apply ordinary character splice.
        final String inserted = String.valueOf(ch);
        final boolean prevIntentInline = linkIntentMode == LinkIntentMode.INLINE_TARGET;
        final int oldIntentLabelStart = intentLabelStart;
        applyEdit(
                new TextEdit(selStart, selEnd, inserted),
                selStart + inserted.length(),
                WtiLiveUndoStack.EditKind.TYPING_RUN,
                false);

        // 4. Update link intent purely from typing context (never steals focus).
        if (ch == ']') {
            final SyntaxNode link = WtiParserContextHelper.findLinkEndingAt(parseResult, caretOffset);
            if (link != null) {
                activateLinkIntent(link, LinkIntentMode.AMBIENT, "");
                statusMessage = "Link created — keep typing ->{ or prose, or Tab / Ctrl+Space for options";
                publish();
                return;
            }
        }
        if (ch == '(' && linkIntentMode == LinkIntentMode.AMBIENT && caretOffset == intentNodeEnd + 1) {
            linkIntentMode = LinkIntentMode.INLINE_TARGET;
            intentQueryText = "";
            intentNodeEnd = caretOffset;
            issueLinkQuery();
            statusMessage = "Link target — type target, then ) or Enter (Esc to dismiss)";
            publish();
            return;
        }
        if (prevIntentInline) {
            if (ch == ')') {
                clearLinkIntent();
                statusMessage = "Link target committed";
                publish();
                return;
            }
            if (caretOffset > intentNodeEnd) {
                intentNodeEnd = caretOffset;
                final int qStart = source.indexOf('(', intentLabelEnd);
                if (qStart >= 0 && qStart < caretOffset) {
                    intentQueryText = source.substring(qStart + 1, caretOffset);
                    issueLinkQuery();
                } else {
                    clearLinkIntent();
                }
                publish();
                return;
            }
        }
        // Keep ambient intent alive while typing optional whitespace or arrow chars after `]`.
        if (linkIntentMode == LinkIntentMode.AMBIENT) {
            if (isAllowedArrowContinuationChar(ch) && isTrailingAfterLabelClose()) {
                intentNodeEnd = caretOffset;
                publish();
                return;
            }
            // Prose, comma, space after prose -> dismiss silently.
            clearLinkIntent();
            publish();
            return;
        }
        if (oldIntentLabelStart >= 0 && linkIntentMode != null) {
            clearLinkIntent();
        }
        if (linkIntentMode == null && citationMode != WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            refreshCitationTrigger();
        }
    }

    private boolean isAllowedArrowContinuationChar(char ch) {
        return ch == ' ' || ch == '\t' || ch == '-' || ch == '<' || ch == '>' || ch == '+';
    }

    private boolean isTrailingAfterLabelClose() {
        if (intentLabelEnd < 0 || caretOffset <= intentLabelEnd) {
            return false;
        }
        final int rbracket = source.indexOf(']', intentLabelEnd);
        if (rbracket < 0 || rbracket >= caretOffset) {
            return false;
        }
        final String tail = source.substring(rbracket + 1, caretOffset).trim();
        return tail.isEmpty()
                || "-".equals(tail)
                || "<".equals(tail)
                || "+".equals(tail)
                || "->".equals(tail)
                || "<-".equals(tail)
                || "+>".equals(tail)
                || "<+".equals(tail);
    }

    private void morphIntoSectionEditor(WtiParserContextHelper.EmbedOpenerMatch opener) {
        undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                WtiLiveUndoStack.EditKind.STRUCTURAL, activeEmbedId());
        clearLinkIntent();
        justExitedEmbedId = -1L;
        justExitedSide = null;

        final int at = caretOffset;
        final TextEdit edit = new TextEdit(at, at, "{}");
        final int newCaret = at + 1;
        applySpliceAndReparse(edit, newCaret, true);

        final SyntaxNode embedNode = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, newCaret);
        if (embedNode != null) {
            final Long id = idsByEmbed.get(embedNode);
            if (id != null) {
                openEmbedIds.add(id);
                pushFocus(id);
                statusMessage = "Opened " + opener.getVariant().getBadge()
                        + " section — type } to exit bottom, { to exit top";
            }
        }
        bumpStructureAndPublish();
    }

    private void exitActiveEmbed(long embedId, JustExitedSide side) {
        final SyntaxNode embedNode = embedsById.get(embedId);
        if (embedNode == null) {
            popFocus(embedId);
            publish();
            return;
        }
        undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                WtiLiveUndoStack.EditKind.STRUCTURAL, embedId);
        clearLinkIntent();
        popFocus(embedId);
        justExitedEmbedId = embedId;
        justExitedSide = side;
        final int targetOffset = side == JustExitedSide.BEFORE_TOP
                ? embedNode.offset()
                : embedNode.endOffset();
        caretOffset = WtiParserContextHelper.clampToCodePointBoundary(source, targetOffset, true);
        selectionAnchor = caretOffset;
        statusMessage = side == JustExitedSide.BEFORE_TOP
                ? "Exited top — Right/Down to re-enter, keep typing to collapse"
                : "Exited bottom — Left/Up to re-enter, keep typing to collapse";
        bumpStructureAndPublish();
    }

    /// Handles Enter: opens-and-enters when caret is on a collapsed embed chip,
    /// engages popover when on a plain link, else inserts dominant line ending.
    public void insertNewline() {
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (selStart == selEnd) {
            if (linkIntentMode == LinkIntentMode.INLINE_TARGET && !latestSuggestions.isEmpty()) {
                commitInlineSuggestion();
                return;
            }
            SyntaxNode atCaret = WtiParserContextHelper.findLinkOrEmbedAtCaret(parseResult, caretOffset);
            if (atCaret == null) {
                atCaret = findCollapsedEmbedAdjacentTo(caretOffset);
            }
            if (atCaret != null && atCaret.kind() == SyntaxKind.EMBED) {
                final Long id = idsByEmbed.get(atCaret);
                if (id != null) {
                    openAndEnterEmbed(id);
                    return;
                }
            }
            if (atCaret != null && atCaret.kind() == SyntaxKind.LINK) {
                activateLinkIntent(atCaret, LinkIntentMode.POPOVER_ENGAGED, extractExistingLinkTarget(atCaret));
                statusMessage = "Link editor — type to filter, Enter to apply, Esc to cancel";
                publish();
                return;
            }
        }
        if (justExitedEmbedId > 0 && !isCaretInsideEmbedBody(justExitedEmbedId)) {
            openEmbedIds.remove(justExitedEmbedId);
            justExitedEmbedId = -1L;
            justExitedSide = null;
            structureEpoch++;
        }
        clearLinkIntent();
        final String newline = WtiParserContextHelper.detectPreferredLineEnding(source);
        applyEdit(
                new TextEdit(selStart, selEnd, newline),
                selStart + newline.length(),
                WtiLiveUndoStack.EditKind.TYPING_RUN,
                false);
    }

    /// Backspace with UTF-16 surrogate-pair safety and empty-`{|}` unwind.
    public void backspace() {
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (selStart != selEnd) {
            applyEdit(new TextEdit(selStart, selEnd, ""), selStart,
                    WtiLiveUndoStack.EditKind.DELETE_RUN, false);
            return;
        }
        if (caretOffset == 0) {
            return;
        }
        // Unwind empty `{|}` cleanly back to parent flow (`[label]->|`).
        final long activeId = activeEmbedId();
        if (activeId > 0) {
            final SyntaxNode embedNode = embedsById.get(activeId);
            final TextSpan body = WtiParserContextHelper.embedBodySpan(embedNode);
            if (embedNode != null && body != null
                    && body.start() == body.end()
                    && caretOffset == body.start()
                    && embedNode.firstChildToken(SyntaxKind.RBRACE) != null) {
                final SyntaxToken lbrace = embedNode.firstChildToken(SyntaxKind.LBRACE);
                final SyntaxToken rbrace = embedNode.firstChildToken(SyntaxKind.RBRACE);
                if (lbrace != null && rbrace != null) {
                    undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                            WtiLiveUndoStack.EditKind.STRUCTURAL, activeId);
                    openEmbedIds.remove(activeId);
                    popFocus(activeId);
                    justExitedEmbedId = -1L;
                    justExitedSide = null;
                    applySpliceAndReparse(
                            new TextEdit(lbrace.offset(), rbrace.endOffset(), ""),
                            lbrace.offset(),
                            true);
                    statusMessage = "Unwound empty section";
                    bumpStructureAndPublish();
                    return;
                }
            }
        }
        final int deleteFrom = WtiParserContextHelper.stepCodePoint(source, caretOffset, -1);
        final char deletedChar = source.charAt(deleteFrom);
        final boolean structural = deletedChar == '{' || deletedChar == '}';
        applyEdit(
                new TextEdit(deleteFrom, caretOffset, ""),
                deleteFrom,
                structural ? WtiLiveUndoStack.EditKind.STRUCTURAL : WtiLiveUndoStack.EditKind.DELETE_RUN,
                structural);
        if (linkIntentMode == LinkIntentMode.INLINE_TARGET) {
            if (deletedChar == '(' || caretOffset <= intentLabelEnd + 1) {
                linkIntentMode = LinkIntentMode.AMBIENT;
                intentQueryText = "";
                intentNodeEnd = Math.min(source.length(), intentLabelEnd + 1);
                publish();
            } else {
                final int qStart = source.indexOf('(', intentLabelEnd);
                if (qStart >= 0 && qStart < caretOffset) {
                    intentNodeEnd = caretOffset;
                    intentQueryText = source.substring(qStart + 1, caretOffset);
                    issueLinkQuery();
                    publish();
                } else {
                    clearLinkIntent();
                    publish();
                }
            }
        } else if (linkIntentMode == null) {
            refreshCitationTrigger();
        }
    }

    /// Forward delete with UTF-16 surrogate-pair safety.
    public void deleteForward() {
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        if (selStart != selEnd) {
            applyEdit(new TextEdit(selStart, selEnd, ""), selStart,
                    WtiLiveUndoStack.EditKind.DELETE_RUN, false);
            return;
        }
        if (caretOffset >= source.length()) {
            return;
        }
        final int deleteTo = WtiParserContextHelper.stepCodePoint(source, caretOffset, 1);
        final boolean structural = source.charAt(caretOffset) == '{' || source.charAt(caretOffset) == '}';
        applyEdit(
                new TextEdit(caretOffset, deleteTo, ""),
                caretOffset,
                structural ? WtiLiveUndoStack.EditKind.STRUCTURAL : WtiLiveUndoStack.EditKind.DELETE_RUN,
                structural);
    }

    /// Single atomic paste splice. When pasting a single URL onto a non-empty selection,
    /// creates `[selection](url)` automatically (Dooit PR #46 #6); use {@link #pasteRaw}
    /// for literal URL replacement. Never auto-escapes braces silently.
    public void paste(String text) {
        if (text == null || text.isEmpty() || !guardWritable()) {
            return;
        }
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        final String trimmed = text.trim();
        if (selEnd > selStart && isSingleUrl(trimmed)) {
            final String selected = source.substring(selStart, selEnd);
            if (selected.indexOf('\n') < 0 && selected.indexOf('\r') < 0) {
                final String linked = "[" + selected + "](" + trimmed + ")";
                clearLinkIntent();
                applyEdit(
                        new TextEdit(selStart, selEnd, linked),
                        selStart + linked.length(),
                        WtiLiveUndoStack.EditKind.STRUCTURAL,
                        false);
                statusMessage = "Linked selection to " + trimmed;
                publish();
                return;
            }
        }
        pasteRaw(text);
    }

    public void pasteRaw(String text) {
        if (text == null || text.isEmpty() || !guardWritable()) {
            return;
        }
        if (justExitedEmbedId > 0 && !isCaretInsideEmbedBody(justExitedEmbedId)) {
            openEmbedIds.remove(justExitedEmbedId);
            justExitedEmbedId = -1L;
            justExitedSide = null;
            structureEpoch++;
        }
        clearLinkIntent();
        final int selStart = Math.min(caretOffset, selectionAnchor);
        final int selEnd = Math.max(caretOffset, selectionAnchor);
        applyEdit(
                new TextEdit(selStart, selEnd, text),
                selStart + text.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                true);
        if (activeEmbedId() > 0 && hasMoreClosingBraces(text)) {
            statusMessage = "Pasted " + text.length()
                    + " chars (unbalanced '}' — Ctrl+Z then Right-click -> Paste Escaping Braces if unintended)";
        } else {
            statusMessage = "Pasted " + text.length() + " chars";
        }
        publish();
    }

    private static boolean hasMoreClosingBraces(String text) {
        int balance = 0;
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '{') {
                balance++;
            } else if (c == '}') {
                balance--;
                if (balance < 0) {
                    return true;
                }
            }
        }
        return false;
    }

    public static boolean isSingleUrl(String text) {
        if (text == null || text.isEmpty()) {
            return false;
        }
        if (!(text.startsWith("http://") || text.startsWith("https://") || text.startsWith("mailto:"))) {
            return false;
        }
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    /// Boundary-aware cursor movement supporting lingering `JUST_EXITED` re-entry.
    public void moveCaret(Direction direction, boolean extendSelection) {
        if (direction == null) {
            return;
        }
        // Re-enter lingering JUST_EXITED box smoothly on Left/Up (bottom) or Right/Down (top).
        if (!extendSelection && justExitedEmbedId > 0) {
            final SyntaxNode exited = embedsById.get(justExitedEmbedId);
            final TextSpan body = WtiParserContextHelper.embedBodySpan(exited);
            if (exited != null && body != null) {
                if (justExitedSide == JustExitedSide.AFTER_BOTTOM
                        && (direction == Direction.LEFT || direction == Direction.UP)
                        && caretOffset == exited.endOffset()) {
                    justExitedEmbedId = -1L;
                    justExitedSide = null;
                    openEmbedIds.add(idsByEmbed.get(exited));
                    pushFocus(idsByEmbed.get(exited));
                    caretOffset = body.end();
                    selectionAnchor = caretOffset;
                    statusMessage = "Re-entered section";
                    bumpStructureAndPublish();
                    return;
                }
                if (justExitedSide == JustExitedSide.BEFORE_TOP
                        && (direction == Direction.RIGHT || direction == Direction.DOWN)
                        && caretOffset == exited.offset()) {
                    justExitedEmbedId = -1L;
                    justExitedSide = null;
                    openEmbedIds.add(idsByEmbed.get(exited));
                    pushFocus(idsByEmbed.get(exited));
                    caretOffset = body.start();
                    selectionAnchor = caretOffset;
                    statusMessage = "Re-entered section";
                    bumpStructureAndPublish();
                    return;
                }
            }
        }
        if (direction == Direction.LEFT) {
            if (!extendSelection && tryStepAcrossExpandedEmbed(true)) {
                return;
            }
            setCaret(WtiParserContextHelper.stepCodePoint(source, caretOffset, -1), extendSelection);
        } else if (direction == Direction.RIGHT) {
            if (!extendSelection && tryStepAcrossExpandedEmbed(false)) {
                return;
            }
            setCaret(WtiParserContextHelper.stepCodePoint(source, caretOffset, 1), extendSelection);
        }
    }

    private boolean tryStepAcrossExpandedEmbed(boolean movingLeft) {
        // Step out of active open embed body at start/end edges.
        final long activeId = activeEmbedId();
        if (activeId > 0) {
            final SyntaxNode active = embedsById.get(activeId);
            final TextSpan body = WtiParserContextHelper.embedBodySpan(active);
            if (active != null && body != null) {
                if (movingLeft && caretOffset == body.start()) {
                    setCaret(active.offset(), false);
                    return true;
                }
                if (!movingLeft && caretOffset == body.end()) {
                    setCaret(active.endOffset(), false);
                    return true;
                }
            }
        }
        // Step into an expanded embed when approaching its outer edge.
        for (Long id : openEmbedIds) {
            final SyntaxNode node = embedsById.get(id);
            final TextSpan body = WtiParserContextHelper.embedBodySpan(node);
            if (node == null || body == null) {
                continue;
            }
            if (movingLeft && caretOffset == node.endOffset()) {
                setCaret(body.end(), false);
                return true;
            }
            if (!movingLeft && caretOffset == node.offset()) {
                setCaret(body.start(), false);
                return true;
            }
        }
        return false;
    }

    private SyntaxNode findCollapsedEmbedAdjacentTo(int offset) {
        for (Map.Entry<Long, SyntaxNode> e : embedsById.entrySet()) {
            if (openEmbedIds.contains(e.getKey())) {
                continue;
            }
            final SyntaxNode node = e.getValue();
            if (offset >= node.offset() && offset <= node.endOffset()) {
                return node;
            }
        }
        return null;
    }

    private static String extractExistingLinkTarget(SyntaxNode linkNode) {
        if (linkNode == null || linkNode.kind() != SyntaxKind.LINK) {
            return "";
        }
        final SyntaxNode target = linkNode.firstChildNode(SyntaxKind.LINK_TARGET);
        if (target == null) {
            return "";
        }
        final SyntaxNode label = target.firstChildNode(SyntaxKind.LABEL);
        return label == null ? "" : label.text();
    }

    /// Engages the link editor popover. `Tab` is strictly gated on active ambient intent;
    /// `Ctrl+Space` works on ambient intent or any `[link]` / embed header under caret.
    public boolean engageLinkPopover(boolean fromTab) {
        if (fromTab) {
            if (!isAmbientLinkIntentActive()) {
                return false;
            }
            linkIntentMode = LinkIntentMode.POPOVER_ENGAGED;
            issueLinkQuery();
            statusMessage = "Link editor — type to filter, Enter to apply, Esc to cancel";
            publish();
            return true;
        }
        if (linkIntentMode != null) {
            linkIntentMode = LinkIntentMode.POPOVER_ENGAGED;
            issueLinkQuery();
            statusMessage = "Link editor — type to filter, Enter to apply, Esc to cancel";
            publish();
            return true;
        }
        final SyntaxNode node = WtiParserContextHelper.findLinkOrEmbedAtCaret(parseResult, caretOffset);
        if (node == null) {
            return false;
        }
        activateLinkIntent(node, LinkIntentMode.POPOVER_ENGAGED, extractExistingLinkTarget(node));
        statusMessage = "Link editor — type to filter, Enter to apply, Esc to cancel";
        publish();
        return true;
    }

    public void updatePopoverQuery(String query) {
        if (linkIntentMode != LinkIntentMode.POPOVER_ENGAGED) {
            return;
        }
        this.intentQueryText = query == null ? "" : query;
        issueLinkQuery();
        publish();
    }

    public void dismissLinkPopover() {
        if (linkIntentMode != null) {
            clearLinkIntent();
            statusMessage = "Link editor dismissed";
            publish();
        }
    }

    /// Esc dismisses popover or citation overlay first; otherwise exits the active Section Editor cleanly.
    public boolean escape() {
        if (linkIntentMode != null) {
            dismissLinkPopover();
            return true;
        }
        if (citationMode != null) {
            dismissCitationIntent();
            return true;
        }
        final long activeId = activeEmbedId();
        if (activeId > 0) {
            exitActiveEmbed(activeId, JustExitedSide.AFTER_BOTTOM);
            return true;
        }
        return false;
    }

    // ---- live @citation workflow (delegates parsing/math to WtiCitationHelper) ----

    public boolean isCitationPickerActive() {
        return citationMode == WtiCitationIntentSnapshot.Mode.PERSON_PICK
                || citationMode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH;
    }

    public boolean isCitationResizerActive() {
        return citationMode == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK;
    }

    public WtiCitationHelper.CitationNodeInfo getCitationAtCaret() {
        return WtiCitationHelper.findReferenceAtCaret(parseResult, caretOffset);
    }

    public boolean stepCitationSuggestion(int delta) {
        if (citationMode == WtiCitationIntentSnapshot.Mode.PERSON_PICK && !citeAuthors.isEmpty()) {
            citeSelectedIndex = (citeSelectedIndex + delta + citeAuthors.size()) % citeAuthors.size();
            publish();
            return true;
        }
        if (citationMode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH && !citeMatches.isEmpty()) {
            citeSelectedIndex = (citeSelectedIndex + delta + citeMatches.size()) % citeMatches.size();
            publish();
            return true;
        }
        return false;
    }

    public boolean commitCitationSelection() {
        if (citationMode == WtiCitationIntentSnapshot.Mode.PERSON_PICK && !citeAuthors.isEmpty()) {
            return selectCitationAuthor(citeSelectedIndex);
        }
        if (citationMode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH && !citeMatches.isEmpty()) {
            return commitCitationMatch(citeSelectedIndex);
        }
        return false;
    }

    public boolean selectCitationAuthor(int index) {
        if (!guardWritable() || citationMode != WtiCitationIntentSnapshot.Mode.PERSON_PICK
                || citeAuthors.isEmpty()) {
            return false;
        }
        final int idx = Math.max(0, Math.min(index, citeAuthors.size() - 1));
        final WtiCitationProvider.PersonSummary person = citeAuthors.get(idx);
        final String replacement = "@" + person.getHandle() + ": ";
        final int start = Math.max(0, Math.min(citeTriggerStart, source.length()));
        final int end = Math.max(start, Math.min(citeTriggerEnd, source.length()));
        applyEdit(
                new TextEdit(start, end, replacement),
                start + replacement.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false);
        openStatementSearch(start, start + replacement.length(), person.getHandle(), "", false);
        statusMessage = "Cite @" + person.getHandle() + " — type words to filter statements";
        publish();
        return true;
    }

    public boolean commitCitationMatch(int index) {
        if (!guardWritable() || citationMode != WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH
                || citeMatches.isEmpty()) {
            return false;
        }
        final int idx = Math.max(0, Math.min(index, citeMatches.size() - 1));
        final WtiCitationProvider.StatementMatch match = citeMatches.get(idx);
        final WtiCitationStatement stmt = match.getStatement();
        final int s = Math.max(0, Math.min(match.getSuggestedStart(), stmt.getFullText().length()));
        final int e = Math.max(s, Math.min(match.getSuggestedEnd(), stmt.getFullText().length()));
        final int start = Math.max(0, Math.min(citeTriggerStart, source.length()));
        final int end = Math.max(start, Math.min(citeTriggerEnd, source.length()));
        final boolean insideEmbed = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, start) != null;
        final String formatted = WtiCitationHelper.formatCitation(
                stmt.getAuthorHandle(),
                stmt.getSourceLabel(),
                stmt.buildTarget(s, e),
                stmt.getFullText().substring(s, e),
                insideEmbed);
        applyEdit(
                new TextEdit(start, end, formatted),
                start + formatted.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                true);
        openResizeChunk(start, start + formatted.length(), stmt.getAuthorHandle(),
                stmt.getSourceLabel(), stmt, s, e, false, "");
        statusMessage = "Inserted @" + stmt.getAuthorHandle() + " citation — resize chunk or Enter when done";
        publish();
        return true;
    }

    public boolean engageCitationSearchFocus() {
        if (citationMode != WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            return false;
        }
        citePopupFocused = true;
        publish();
        return true;
    }

    public void updateCitationSearchQuery(String query) {
        if (citationMode != WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            return;
        }
        citeQueryText = query == null ? "" : query;
        citeMatches = citationProvider == null
                ? Collections.<WtiCitationProvider.StatementMatch>emptyList()
                : citationProvider.searchStatements(citeAuthorHandle, citeQueryText);
        citeSelectedIndex = 0;
        publish();
    }

    /// Context-aware `Ctrl+Space` / menu action: advances active citation picker, opens chunk
    /// resizer on an existing qualified citation, or starts statement search on a plain `@mention`.
    public boolean engageCitationAtCaret() {
        if (citationMode == WtiCitationIntentSnapshot.Mode.PERSON_PICK && !citeAuthors.isEmpty()) {
            final boolean ok = selectCitationAuthor(citeSelectedIndex);
            if (ok) {
                citePopupFocused = true;
                publish();
            }
            return ok;
        }
        if (citationMode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            citePopupFocused = true;
            publish();
            return true;
        }
        final WtiCitationHelper.CitationNodeInfo info = WtiCitationHelper.findReferenceAtCaret(parseResult, caretOffset);
        if (info == null) {
            return false;
        }
        if (info.hasLink() || info.hasQuote()) {
            WtiCitationStatement resolved = info.hasLink()
                    ? citationProvider.resolveByTarget(info.getLinkTarget())
                    : null;
            if (resolved == null && info.hasQuote()) {
                final List<WtiCitationProvider.StatementMatch> candidates =
                        citationProvider.searchStatements(info.getAuthorHandle(), info.getQuoteText());
                if (!candidates.isEmpty()) {
                    resolved = candidates.get(0).getStatement();
                }
            }
            if (resolved == null) {
                openResizeChunk(
                        info.getNodeStart(),
                        info.getNodeEnd(),
                        info.getAuthorHandle(),
                        info.getLinkLabel(),
                        null,
                        0,
                        0,
                        false,
                        "Original statement unavailable — citation pin preserved");
                statusMessage = "Cited source unavailable";
                publish();
                return true;
            }
            final WtiCitationHelper.InitialSlice initial =
                    WtiCitationHelper.resolveInitialSlice(resolved, info.getLinkTarget(), info.getQuoteText());
            final String label = info.getLinkLabel().isEmpty() ? resolved.getSourceLabel() : info.getLinkLabel();
            openResizeChunk(
                    info.getNodeStart(),
                    info.getNodeEnd(),
                    resolved.getAuthorHandle(),
                    label,
                    resolved,
                    initial.start,
                    initial.end,
                    initial.rematchedAfterEdit,
                    "");
            statusMessage = "Resizing @" + resolved.getAuthorHandle() + " citation";
            publish();
            return true;
        }
        // Plain `@alice` mention -> promote to statement search.
        if (!guardWritable()) {
            return false;
        }
        final String replacement = "@" + info.getAuthorHandle() + ": ";
        applyEdit(
                new TextEdit(info.getNodeStart(), info.getNodeEnd(), replacement),
                info.getNodeStart() + replacement.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false);
        openStatementSearch(info.getNodeStart(), info.getNodeStart() + replacement.length(),
                info.getAuthorHandle(), "", true);
        statusMessage = "Cite @" + info.getAuthorHandle() + " — search statements";
        publish();
        return true;
    }

    public boolean resizeActiveCitation(int newSliceStart, int newSliceEnd, boolean structuralUndo) {
        if (!guardWritable()
                || citationMode != WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK
                || citeStatement == null) {
            return false;
        }
        final String full = citeStatement.getFullText();
        if (full.isEmpty()) {
            return false;
        }
        final int s = WtiParserContextHelper.clampToCodePointBoundary(full, newSliceStart, true);
        int e = WtiParserContextHelper.clampToCodePointBoundary(full, newSliceEnd, false);
        if (e <= s) {
            e = Math.min(full.length(), WtiParserContextHelper.stepCodePoint(full, s, 1));
        }
        final int nodeStart = Math.max(0, Math.min(citeTriggerStart, source.length()));
        final int nodeEnd = Math.max(nodeStart, Math.min(citeTriggerEnd, source.length()));
        final boolean insideEmbed = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, nodeStart) != null;
        final String formatted = WtiCitationHelper.formatCitation(
                citeStatement.getAuthorHandle(),
                citeSourceLabel,
                citeStatement.buildTarget(s, e),
                full.substring(s, e),
                insideEmbed);
        applyEdit(
                new TextEdit(nodeStart, nodeEnd, formatted),
                nodeStart + formatted.length(),
                structuralUndo ? WtiLiveUndoStack.EditKind.STRUCTURAL : WtiLiveUndoStack.EditKind.TYPING_RUN,
                false);
        this.citeTriggerStart = nodeStart;
        this.citeTriggerEnd = nodeStart + formatted.length();
        this.citeSliceStart = s;
        this.citeSliceEnd = e;
        this.citeRematched = false;
        this.statusMessage = "Resized @" + citeStatement.getAuthorHandle() + " citation (" + (e - s) + " chars)";
        publish();
        return true;
    }

    public void dismissCitationIntent() {
        if (citationMode != null) {
            clearCitationIntent();
            statusMessage = "Citation closed";
            publish();
        }
    }

    private void refreshCitationTrigger() {
        if (citationProvider == null) {
            return;
        }
        final WtiCitationHelper.MentionTrigger trigger =
                WtiCitationHelper.detectMentionTrigger(parseResult, source, caretOffset);
        if (trigger == null) {
            if (citationMode == WtiCitationIntentSnapshot.Mode.PERSON_PICK
                    || citationMode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
                clearCitationIntent();
                publish();
            }
            return;
        }
        if (trigger.getKind() == WtiCitationHelper.MentionTrigger.Kind.PERSON_PICK) {
            final List<WtiCitationProvider.PersonSummary> authors =
                    citationProvider.listAuthors(trigger.getAuthorHandle());
            if (authors.isEmpty()) {
                if (citationMode != null) {
                    clearCitationIntent();
                    publish();
                }
                return;
            }
            this.citationMode = WtiCitationIntentSnapshot.Mode.PERSON_PICK;
            this.citeTriggerStart = trigger.getTriggerStart();
            this.citeTriggerEnd = trigger.getTriggerEnd();
            this.citeAuthorHandle = trigger.getAuthorHandle();
            this.citeQueryText = trigger.getAuthorHandle();
            this.citeAuthors = authors;
            this.citeMatches = Collections.emptyList();
            this.citeSelectedIndex = 0;
            this.citePopupFocused = false;
            publish();
        } else {
            openStatementSearch(
                    trigger.getTriggerStart(),
                    trigger.getTriggerEnd(),
                    trigger.getAuthorHandle(),
                    trigger.getQueryText(),
                    false);
            publish();
        }
    }

    private void openStatementSearch(
            int start,
            int end,
            String handle,
            String query,
            boolean popupFocused) {
        this.citationMode = WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH;
        this.citeTriggerStart = start;
        this.citeTriggerEnd = end;
        this.citeAuthorHandle = WtiCitationStatement.normalizeHandle(handle);
        this.citeQueryText = query == null ? "" : query;
        this.citeAuthors = Collections.emptyList();
        this.citeMatches = citationProvider == null
                ? Collections.<WtiCitationProvider.StatementMatch>emptyList()
                : citationProvider.searchStatements(this.citeAuthorHandle, this.citeQueryText);
        this.citeSelectedIndex = 0;
        this.citePopupFocused = popupFocused;
        this.citeStatement = null;
        this.citeUnavailableReason = "";
    }

    private void openResizeChunk(
            int start,
            int end,
            String handle,
            String sourceLabel,
            WtiCitationStatement statement,
            int sliceStart,
            int sliceEnd,
            boolean rematched,
            String unavailableReason) {
        this.citationMode = WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK;
        this.citeTriggerStart = start;
        this.citeTriggerEnd = end;
        this.citeAuthorHandle = WtiCitationStatement.normalizeHandle(handle);
        this.citeSourceLabel = sourceLabel == null ? "" : sourceLabel;
        this.citeStatement = statement;
        this.citeSliceStart = sliceStart;
        this.citeSliceEnd = sliceEnd;
        this.citeRematched = rematched;
        this.citeUnavailableReason = unavailableReason == null ? "" : unavailableReason;
        this.citeAuthors = Collections.emptyList();
        this.citeMatches = Collections.emptyList();
        this.citePopupFocused = true;
    }

    private void clearCitationIntent() {
        citationMode = null;
        citeTriggerStart = -1;
        citeTriggerEnd = -1;
        citeAuthorHandle = "";
        citeQueryText = "";
        citeAuthors = Collections.emptyList();
        citeMatches = Collections.emptyList();
        citeSelectedIndex = 0;
        citePopupFocused = false;
        citeSourceLabel = "";
        citeStatement = null;
        citeSliceStart = 0;
        citeSliceEnd = 0;
        citeRematched = false;
        citeUnavailableReason = "";
    }

    /// Applies a chosen suggestion from {@link WtiLinkEditorPopup} to the active link/embed.
    public void applyLinkSuggestion(WtiLinkSuggestion suggestion) {
        if (suggestion == null || linkIntentMode == null) {
            return;
        }
        if (suggestion.getKind() == WtiLinkSuggestion.Kind.EMBED_VARIANT) {
            final WtiEmbedVariant variant = suggestion.getEmbedVariant();
            if (variant == null) {
                return;
            }
            if (intentExistingEmbed && intentEmbedId > 0) {
                clearLinkIntent();
                changeEmbedVariant(intentEmbedId, variant);
                return;
            }
            // Convert `[label]` (or `[label](...)`) into the chosen embed variant with auto-paired `{}`.
            undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                    WtiLiveUndoStack.EditKind.STRUCTURAL, activeEmbedId());
            final String rawLabel = intentRawLabel;
            final String replacement = variant.getOpenDelim() + rawLabel + variant.getCloseDelim()
                    + variant.getArrow() + "{}";
            final int start = Math.max(0, Math.min(intentNodeStart, source.length()));
            final int end = Math.max(start, Math.min(intentNodeEnd, source.length()));
            final int bodyCaret = start + replacement.length() - 1;
            clearLinkIntent();
            applySpliceAndReparse(new TextEdit(start, end, replacement), bodyCaret, true);
            final SyntaxNode embedNode = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, bodyCaret);
            if (embedNode != null) {
                final Long id = idsByEmbed.get(embedNode);
                if (id != null) {
                    openEmbedIds.add(id);
                    pushFocus(id);
                }
            }
            statusMessage = "Converted to " + variant.getBadge() + " section — type } to exit";
            bumpStructureAndPublish();
            return;
        }

        // Document / anchor / external URL / reserved wti: action -> commit `[label](target)`.
        final String target = suggestion.getTargetText();
        undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                WtiLiveUndoStack.EditKind.STRUCTURAL, activeEmbedId());
        final String replacement = "[" + intentRawLabel + "](" + target + ")";
        final int start = Math.max(0, Math.min(intentNodeStart, source.length()));
        final int end = Math.max(start, Math.min(intentNodeEnd, source.length()));
        final int after = start + replacement.length();
        clearLinkIntent();
        applySpliceAndReparse(new TextEdit(start, end, replacement), after, true);
        statusMessage = suggestion.isUnavailable()
                ? "Target unavailable: " + suggestion.getAvailabilityReason()
                : "Linked to " + target;
        bumpStructureAndPublish();
    }

    /// Rewrites an existing embed's delimiters/arrow (`[...]` <-> `(...)`, `->` <-> `<-`)
    /// without touching its label or body content.
    public void changeEmbedVariant(long embedId, WtiEmbedVariant newVariant) {
        if (newVariant == null) {
            return;
        }
        final SyntaxNode embedNode = embedsById.get(embedId);
        if (embedNode == null) {
            return;
        }
        final WtiEmbedVariant current = WtiParserContextHelper.variantOf(embedNode);
        if (current == newVariant) {
            return;
        }
        final SyntaxToken lbrace = embedNode.firstChildToken(SyntaxKind.LBRACE);
        if (lbrace == null) {
            return;
        }
        final String rawLabel = WtiParserContextHelper.rawLabelText(embedNode);
        final String newHeader = newVariant.getOpenDelim() + rawLabel + newVariant.getCloseDelim()
                + newVariant.getArrow() + "{";
        final int headerStart = embedNode.offset();
        final int headerEnd = lbrace.endOffset();
        final int delta = newHeader.length() - (headerEnd - headerStart);
        final int newCaret = caretOffset <= headerStart
                ? caretOffset
                : Math.max(headerStart + newHeader.length(), caretOffset + delta);

        undoStack.recordBeforeEdit(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL),
                WtiLiveUndoStack.EditKind.STRUCTURAL, embedId);
        applySpliceAndReparse(new TextEdit(headerStart, headerEnd, newHeader), newCaret, true);
        statusMessage = "Mode set to " + newVariant.getBadge() + " (" + newVariant.formatHeader("label") + ")";
        bumpStructureAndPublish();
    }

    public void openAndEnterEmbed(long embedId) {
        final SyntaxNode embedNode = embedsById.get(embedId);
        final TextSpan body = WtiParserContextHelper.embedBodySpan(embedNode);
        if (embedNode == null || body == null) {
            return;
        }
        clearLinkIntent();
        justExitedEmbedId = -1L;
        justExitedSide = null;
        openEmbedIds.add(embedId);
        pushFocus(embedId);
        caretOffset = body.end();
        selectionAnchor = caretOffset;
        statusMessage = "Editing " + WtiParserContextHelper.variantOf(embedNode).getBadge()
                + " — type } to exit bottom, { to exit top";
        bumpStructureAndPublish();
    }

    public void collapseEmbed(long embedId) {
        final SyntaxNode embedNode = embedsById.get(embedId);
        openEmbedIds.remove(embedId);
        popFocus(embedId);
        if (justExitedEmbedId == embedId) {
            justExitedEmbedId = -1L;
            justExitedSide = null;
        }
        if (embedNode != null) {
            caretOffset = WtiParserContextHelper.clampToCodePointBoundary(source, embedNode.endOffset(), true);
            selectionAnchor = caretOffset;
        }
        statusMessage = "Section collapsed";
        bumpStructureAndPublish();
    }

    public void toggleEmbed(long embedId) {
        if (openEmbedIds.contains(embedId)) {
            collapseEmbed(embedId);
        } else {
            openAndEnterEmbed(embedId);
        }
    }

    public boolean undo() {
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
        final WtiLiveUndoStack.UndoFrame next = undoStack.redo(captureUndoFrame(WtiLiveUndoStack.EditKind.STRUCTURAL));
        if (next == null) {
            return false;
        }
        restoreUndoFrame(next);
        statusMessage = "Redo";
        bumpStructureAndPublish();
        return true;
    }

    /// Strict save gate through pluggable {@link WtiSaveTarget}, keeping undo history across saves.
    public WtiSaveReceipt save(WtiSaveTarget target) {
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
        final String rev = "v" + version;
        final WtiSaveReceipt receipt = active.save(documentId, rev, bytes, lastKnownDiskBytes);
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

    /// Backward-compatible save entry point delegating to {@link LocalStoreWtiSaveTarget}.
    public SaveResult save(WtiDocumentStore store) {
        final WtiSaveReceipt receipt = save(new LocalStoreWtiSaveTarget(store));
        switch (receipt.getStatus()) {
            case SAVED:
            case SAVED_UNPUBLISHED:
            case NOTHING_NEW:
                return SaveResult.ok(receipt.getMessage());
            case CONFLICT:
                return SaveResult.conflict(receipt.getMessage());
            case INVALID_SYNTAX:
                return SaveResult.invalid(receipt.getMessage());
            default:
                return SaveResult.ioError(receipt.getMessage());
        }
    }

    // ---- internal edit / reparse / tracking ----

    private void applyEdit(
            TextEdit edit,
            int newCaret,
            WtiLiveUndoStack.EditKind editKind,
            boolean structural) {
        undoStack.recordBeforeEdit(captureUndoFrame(editKind), editKind, activeEmbedId());
        applySpliceAndReparse(edit, newCaret, structural);
        if (structural) {
            bumpStructureAndPublish();
        } else {
            publish();
        }
    }

    private void applySpliceAndReparse(TextEdit edit, int newCaret, boolean forceStructureBump) {
        final ParseResult oldResult = this.parseResult;
        final String newSource = edit.applyTo(this.source);
        final Reparser.Reparse reparse = Reparser.reparse(oldResult, edit);
        final ParseResult newResult = reparse.result();

        final int oldEmbedCount = embedsById.size();
        final Set<Long> oldOpen = new LinkedHashSet<Long>(openEmbedIds);

        this.source = newSource;
        this.parseResult = newResult;
        this.caretOffset = WtiParserContextHelper.clampToCodePointBoundary(newSource, newCaret, true);
        this.selectionAnchor = this.caretOffset;

        trackAndReindexEmbeds(reparse, oldResult, oldOpen);

        if (forceStructureBump || oldEmbedCount != embedsById.size() || !oldOpen.equals(openEmbedIds)) {
            structureEpoch++;
        }
    }

    private void reindexEmbedsFresh() {
        embedsById = new LinkedHashMap<Long, SyntaxNode>();
        idsByEmbed = new LinkedHashMap<SyntaxNode, Long>();
        collectEmbeds(parseResult.root(), embedsById, idsByEmbed);
    }

    private void collectEmbeds(
            SyntaxNode node,
            Map<Long, SyntaxNode> byId,
            Map<SyntaxNode, Long> byNode) {
        if (node.kind() == SyntaxKind.EMBED) {
            final long id = nextEmbedId++;
            byId.put(id, node);
            byNode.put(node, id);
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (el instanceof SyntaxNode) {
                collectEmbeds((SyntaxNode) el, byId, byNode);
            }
        }
    }

    private void trackAndReindexEmbeds(
            Reparser.Reparse reparse,
            ParseResult oldResult,
            Set<Long> oldOpenIds) {
        final Map<SyntaxNode, Long> trackedNewNodeToId = new LinkedHashMap<SyntaxNode, Long>();
        final Map<Long, SyntaxNode> newById = new LinkedHashMap<Long, SyntaxNode>();

        for (Map.Entry<Long, SyntaxNode> entry : embedsById.entrySet()) {
            final Long id = entry.getKey();
            final SyntaxNode tracked = reparse.track(entry.getValue());
            if (tracked != null && tracked.kind() == SyntaxKind.EMBED && !trackedNewNodeToId.containsKey(tracked)) {
                trackedNewNodeToId.put(tracked, id);
                newById.put(id, tracked);
            }
        }

        final Map<SyntaxNode, Long> finalByNode = new LinkedHashMap<SyntaxNode, Long>();
        final Map<Long, SyntaxNode> finalById = new LinkedHashMap<Long, SyntaxNode>();
        assignTrackedOrNew(parseResult.root(), trackedNewNodeToId, finalById, finalByNode);

        this.embedsById = finalById;
        this.idsByEmbed = finalByNode;

        // Prune open/focus/justExited IDs that no longer exist in the reparsed tree.
        openEmbedIds.retainAll(finalById.keySet());
        for (int i = focusStackIds.size() - 1; i >= 0; i--) {
            if (!finalById.containsKey(focusStackIds.get(i))) {
                focusStackIds.remove(i);
            }
        }
        if (justExitedEmbedId > 0 && !finalById.containsKey(justExitedEmbedId)) {
            justExitedEmbedId = -1L;
            justExitedSide = null;
        }
        // Fallback: if tracking dropped an open embed while caret stayed inside an embed body,
        // keep that enclosing embed open so focus is never lost (Dooit #3).
        if (!oldOpenIds.isEmpty() && openEmbedIds.isEmpty()) {
            final SyntaxNode enclosing = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, caretOffset);
            if (enclosing != null) {
                final Long id = finalByNode.get(enclosing);
                if (id != null) {
                    openEmbedIds.add(id);
                    pushFocus(id);
                }
            }
        }
        syncFocusStackWithCaret();
    }

    private void assignTrackedOrNew(
            SyntaxNode node,
            Map<SyntaxNode, Long> trackedNewNodeToId,
            Map<Long, SyntaxNode> finalById,
            Map<SyntaxNode, Long> finalByNode) {
        if (node.kind() == SyntaxKind.EMBED) {
            final Long existing = trackedNewNodeToId.get(node);
            final long id = existing != null ? existing.longValue() : nextEmbedId++;
            finalById.put(id, node);
            finalByNode.put(node, id);
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (el instanceof SyntaxNode) {
                assignTrackedOrNew((SyntaxNode) el, trackedNewNodeToId, finalById, finalByNode);
            }
        }
    }

    private void syncFocusStackWithCaret() {
        focusStackIds.clear();
        if (source.isEmpty()) {
            return;
        }
        final int probe = Math.max(0, Math.min(caretOffset, source.length() - 1));
        final List<SyntaxNode> ancestors = parseResult.root().ancestorsAtOrEnd(probe);
        for (int i = 0; i < ancestors.size(); i++) {
            final SyntaxNode n = ancestors.get(i);
            if (n.kind() != SyntaxKind.EMBED) {
                continue;
            }
            final TextSpan body = WtiParserContextHelper.embedBodySpan(n);
            final Long id = idsByEmbed.get(n);
            if (id != null && body != null && openEmbedIds.contains(id)
                    && caretOffset >= body.start() && caretOffset <= body.end()) {
                focusStackIds.add(id);
            }
        }
    }

    private void pushFocus(long embedId) {
        focusStackIds.remove(embedId);
        focusStackIds.add(embedId);
    }

    private void popFocus(long embedId) {
        focusStackIds.remove(embedId);
    }

    private long activeEmbedId() {
        return focusStackIds.isEmpty() ? ROOT_EMBED_ID : focusStackIds.get(focusStackIds.size() - 1);
    }

    private boolean isCaretInsideEmbedBody(long embedId) {
        final SyntaxNode node = embedsById.get(embedId);
        final TextSpan body = WtiParserContextHelper.embedBodySpan(node);
        return body != null && caretOffset >= body.start() && caretOffset <= body.end();
    }

    private void activateLinkIntent(SyntaxNode node, LinkIntentMode mode, String query) {
        clearCitationIntent();
        final TextSpan labelSpan = WtiParserContextHelper.labelSpan(node);
        this.linkIntentMode = mode;
        this.intentNodeStart = node.offset();
        this.intentNodeEnd = node.endOffset();
        this.intentLabelStart = labelSpan == null ? node.offset() : labelSpan.start();
        this.intentLabelEnd = labelSpan == null ? node.endOffset() : labelSpan.end();
        this.intentRawLabel = WtiParserContextHelper.rawLabelText(node);
        this.intentQueryText = query == null ? "" : query;
        this.intentExistingEmbed = node.kind() == SyntaxKind.EMBED;
        final Long id = intentExistingEmbed ? idsByEmbed.get(node) : null;
        this.intentEmbedId = id == null ? -1L : id.longValue();
        issueLinkQuery();
    }

    private void clearLinkIntent() {
        linkIntentMode = null;
        intentNodeStart = -1;
        intentNodeEnd = -1;
        intentLabelStart = -1;
        intentLabelEnd = -1;
        intentRawLabel = "";
        intentQueryText = "";
        intentExistingEmbed = false;
        intentEmbedId = -1L;
        inlineSelectedIndex = 0;
        latestSuggestions = Collections.emptyList();
    }

    private void issueLinkQuery() {
        if (targetProvider == null || linkIntentMode == null) {
            latestSuggestions = Collections.emptyList();
            return;
        }
        final long rev = ++latestQueryRevision;
        inlineSelectedIndex = 0;
        final String label = intentRawLabel;
        final String query = intentQueryText;
        final String docSource = source;
        targetProvider.query(rev, label, query, docSource, new WtiLinkTargetProvider.Callback() {
            @Override
            public void onResults(long queryRevision, List<WtiLinkSuggestion> suggestions) {
                // Drop stale results from earlier queries (Dooit #8).
                if (queryRevision != latestQueryRevision || linkIntentMode == null) {
                    return;
                }
                latestSuggestions = suggestions == null
                        ? Collections.<WtiLinkSuggestion>emptyList()
                        : Collections.unmodifiableList(new ArrayList<WtiLinkSuggestion>(suggestions));
                publish();
            }
        });
    }

    private WtiLiveUndoStack.UndoFrame captureUndoFrame(WtiLiveUndoStack.EditKind kind) {
        return new WtiLiveUndoStack.UndoFrame(
                source,
                caretOffset,
                selectionAnchor,
                new ArrayList<Long>(openEmbedIds),
                new ArrayList<Long>(focusStackIds),
                justExitedEmbedId,
                justExitedSide,
                kind,
                activeEmbedId());
    }

    private void restoreUndoFrame(WtiLiveUndoStack.UndoFrame frame) {
        this.source = frame.getSource();
        this.parseResult = WtiParser.parse(this.source);
        this.caretOffset = WtiParserContextHelper.clampToCodePointBoundary(
                this.source, frame.getCaretOffset(), true);
        this.selectionAnchor = WtiParserContextHelper.clampToCodePointBoundary(
                this.source, frame.getSelectionAnchor(), true);
        this.nextEmbedId = 1L;
        reindexEmbedsFresh();
        this.openEmbedIds.clear();
        for (int i = 0; i < frame.getOpenEmbedIds().size(); i++) {
            final Long id = frame.getOpenEmbedIds().get(i);
            if (embedsById.containsKey(id)) {
                openEmbedIds.add(id);
            }
        }
        this.focusStackIds.clear();
        for (int i = 0; i < frame.getFocusStackIds().size(); i++) {
            final Long id = frame.getFocusStackIds().get(i);
            if (embedsById.containsKey(id)) {
                focusStackIds.add(id);
            }
        }
        this.justExitedEmbedId = embedsById.containsKey(frame.getJustExitedEmbedId())
                ? frame.getJustExitedEmbedId()
                : -1L;
        this.justExitedSide = this.justExitedEmbedId > 0 ? frame.getJustExitedSide() : null;
        clearLinkIntent();
        clearCitationIntent();
    }

    // ---- snapshot projection ----

    private void bumpStructureAndPublish() {
        structureEpoch++;
        publish();
    }

    private void publish() {
        version++;
        final LineIndex lineIndex = parseResult.lines();
        final int clampedCaret = Math.max(0, Math.min(caretOffset, source.length()));
        final int line = lineIndex.line(clampedCaret) + 1;
        final int col = lineIndex.column(clampedCaret) + 1;

        final List<Diagnostic> diagnostics = parseResult.diagnostics();
        final BlockNode rootBlock = WtiBlockTreeProjector.buildRoot(
                parseResult,
                idsByEmbed,
                openEmbedIds,
                activeEmbedId(),
                justExitedEmbedId,
                justExitedSide,
                diagnostics);
        final List<InlineLinkSpan> linkSpans = WtiBlockTreeProjector.collectLinkSpans(parseResult.root());
        final List<InlineStyleSpan> styleSpans = WtiBlockTreeProjector.collectStyleSpans(parseResult.root());

        final LinkIntentSnapshot intentSnapshot = linkIntentMode == null
                ? null
                : new LinkIntentSnapshot(
                        linkIntentMode,
                        intentNodeStart,
                        intentNodeEnd,
                        intentLabelStart,
                        intentLabelEnd,
                        intentRawLabel,
                        intentQueryText,
                        latestQueryRevision,
                        inlineSelectedIndex,
                        intentExistingEmbed,
                        intentEmbedId,
                        latestSuggestions);

        final List<BreadcrumbEntry> focusTrail = new ArrayList<BreadcrumbEntry>(focusStackIds.size());
        for (int i = 0; i < focusStackIds.size(); i++) {
            final Long id = focusStackIds.get(i);
            final SyntaxNode node = embedsById.get(id);
            if (node != null) {
                focusTrail.add(new BreadcrumbEntry(
                        id.longValue(),
                        WtiParserContextHelper.rawLabelText(node),
                        WtiParserContextHelper.variantOf(node)));
            }
        }

        final boolean dirty = !source.equals(savedSource);
        final boolean behindSave = undoStack.isBehindSavePoint();
        String effectiveStatus = statusMessage;
        if (behindSave && dirty && !effectiveStatus.contains("behind save")) {
            effectiveStatus = "Undo behind save point \u00b7 " + effectiveStatus;
        }

        final WtiCitationIntentSnapshot citationSnapshot;
        if (citationMode == WtiCitationIntentSnapshot.Mode.PERSON_PICK) {
            citationSnapshot = WtiCitationIntentSnapshot.personPick(
                    citeTriggerStart, citeTriggerEnd, citeQueryText, citeAuthors, citeSelectedIndex);
        } else if (citationMode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            citationSnapshot = WtiCitationIntentSnapshot.statementSearch(
                    citeTriggerStart, citeTriggerEnd, citeAuthorHandle, citeQueryText,
                    citeMatches, citeSelectedIndex, citePopupFocused);
        } else if (citationMode == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            citationSnapshot = WtiCitationIntentSnapshot.resizeChunk(
                    citeTriggerStart, citeTriggerEnd, citeAuthorHandle, citeSourceLabel,
                    citeStatement, citeSliceStart, citeSliceEnd, citeRematched, citeUnavailableReason);
        } else {
            citationSnapshot = null;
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
                activeEmbedId(),
                justExitedEmbedId,
                justExitedSide,
                focusTrail,
                rootBlock,
                linkSpans,
                styleSpans,
                diagnostics,
                intentSnapshot,
                citationSnapshot,
                effectiveStatus);

        for (int i = 0; i < listeners.size(); i++) {
            listeners.get(i).onSnapshotChanged(this.currentSnapshot);
        }
    }
}
