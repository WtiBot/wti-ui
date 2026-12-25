package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.syntax.Diagnostic;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Immutable projected snapshot consumed by the dynamic Scene2D structured editor surface.
///
/// Built from the single authoritative lossless r2 {@code ParseResult} plus the session's
/// open embed IDs, active focus stack, and optional lingering {@code JUST_EXITED} state.
public final class WtiEditorBlockTree {

    public enum JustExitedSide {
        AFTER_BOTTOM,
        BEFORE_TOP
    }

    public enum LinkIntentMode {
        AMBIENT,
        POPOVER_ENGAGED,
        INLINE_TARGET
    }

    /// Active link-editor intent anchored to a `[label]` link or embed header in source.
    public static final class LinkIntentSnapshot {

        private final LinkIntentMode mode;
        private final int nodeStart;
        private final int nodeEnd;
        private final int labelStart;
        private final int labelEnd;
        private final String rawLabel;
        private final String queryText;
        private final long queryRevision;
        private final int selectedSuggestionIndex;
        private final boolean existingEmbed;
        private final long embedId;
        private final List<WtiLinkSuggestion> suggestions;

        public LinkIntentSnapshot(
                LinkIntentMode mode,
                int nodeStart,
                int nodeEnd,
                int labelStart,
                int labelEnd,
                String rawLabel,
                String queryText,
                long queryRevision,
                int selectedSuggestionIndex,
                boolean existingEmbed,
                long embedId,
                List<WtiLinkSuggestion> suggestions) {
            this.mode = mode;
            this.nodeStart = nodeStart;
            this.nodeEnd = nodeEnd;
            this.labelStart = labelStart;
            this.labelEnd = labelEnd;
            this.rawLabel = rawLabel == null ? "" : rawLabel;
            this.queryText = queryText == null ? "" : queryText;
            this.queryRevision = queryRevision;
            this.selectedSuggestionIndex = selectedSuggestionIndex;
            this.existingEmbed = existingEmbed;
            this.embedId = embedId;
            this.suggestions = suggestions == null
                    ? Collections.<WtiLinkSuggestion>emptyList()
                    : Collections.unmodifiableList(new ArrayList<WtiLinkSuggestion>(suggestions));
        }

        public LinkIntentMode getMode() {
            return mode;
        }

        public int getNodeStart() {
            return nodeStart;
        }

        public int getNodeEnd() {
            return nodeEnd;
        }

        public int getLabelStart() {
            return labelStart;
        }

        public int getLabelEnd() {
            return labelEnd;
        }

        public String getRawLabel() {
            return rawLabel;
        }

        public String getQueryText() {
            return queryText;
        }

        public long getQueryRevision() {
            return queryRevision;
        }

        public int getSelectedSuggestionIndex() {
            return selectedSuggestionIndex;
        }

        public boolean isExistingEmbed() {
            return existingEmbed;
        }

        public long getEmbedId() {
            return embedId;
        }

        public List<WtiLinkSuggestion> getSuggestions() {
            return suggestions;
        }
    }

    /// One contiguous slice inside a {@link BlockNode}.
    public static final class SliceItem {

        public enum Kind {
            EDITABLE_TEXT,
            EMBED_ANCHOR
        }

        private final Kind kind;
        private final String blockKey;
        private final int startOffset;
        private final int endOffset;
        private final EmbedEntry embed;

        public static SliceItem text(String blockKey, int startOffset, int endOffset) {
            return new SliceItem(Kind.EDITABLE_TEXT, blockKey, startOffset, endOffset, null);
        }

        public static SliceItem embed(EmbedEntry embed) {
            return new SliceItem(
                    Kind.EMBED_ANCHOR,
                    "embed:" + embed.getEmbedId(),
                    embed.getFullStart(),
                    embed.getFullEnd(),
                    embed);
        }

        private SliceItem(
                Kind kind,
                String blockKey,
                int startOffset,
                int endOffset,
                EmbedEntry embed) {
            this.kind = kind;
            this.blockKey = blockKey;
            this.startOffset = startOffset;
            this.endOffset = endOffset;
            this.embed = embed;
        }

        public Kind getKind() {
            return kind;
        }

        public String getBlockKey() {
            return blockKey;
        }

        public int getStartOffset() {
            return startOffset;
        }

        public int getEndOffset() {
            return endOffset;
        }

        public EmbedEntry getEmbed() {
            return embed;
        }
    }

    /// Projected view of one r2 {@code SyntaxKind.EMBED} occurrence.
    public static final class EmbedEntry {

        private final long embedId;
        private final int depth;
        private final int fullStart;
        private final int fullEnd;
        private final int bodyStart;
        private final int bodyEnd;
        private final String rawLabel;
        private final WtiEmbedVariant variant;
        private final boolean closed;
        private final boolean expanded;
        private final boolean focused;
        private final boolean justExited;
        private final JustExitedSide justExitedSide;
        private final boolean hasDiagnostics;
        private final BlockNode bodyBlock;

        public EmbedEntry(
                long embedId,
                int depth,
                int fullStart,
                int fullEnd,
                int bodyStart,
                int bodyEnd,
                String rawLabel,
                WtiEmbedVariant variant,
                boolean closed,
                boolean expanded,
                boolean focused,
                boolean justExited,
                JustExitedSide justExitedSide,
                boolean hasDiagnostics,
                BlockNode bodyBlock) {
            this.embedId = embedId;
            this.depth = depth;
            this.fullStart = fullStart;
            this.fullEnd = fullEnd;
            this.bodyStart = bodyStart;
            this.bodyEnd = bodyEnd;
            this.rawLabel = rawLabel == null ? "" : rawLabel;
            this.variant = variant == null ? WtiEmbedVariant.SEPARATE_LARGE : variant;
            this.closed = closed;
            this.expanded = expanded;
            this.focused = focused;
            this.justExited = justExited;
            this.justExitedSide = justExitedSide;
            this.hasDiagnostics = hasDiagnostics;
            this.bodyBlock = bodyBlock;
        }

        public long getEmbedId() {
            return embedId;
        }

        public int getDepth() {
            return depth;
        }

        public int getFullStart() {
            return fullStart;
        }

        public int getFullEnd() {
            return fullEnd;
        }

        public int getBodyStart() {
            return bodyStart;
        }

        public int getBodyEnd() {
            return bodyEnd;
        }

        public String getRawLabel() {
            return rawLabel;
        }

        public WtiEmbedVariant getVariant() {
            return variant;
        }

        public boolean isClosed() {
            return closed;
        }

        public boolean isExpanded() {
            return expanded;
        }

        public boolean isFocused() {
            return focused;
        }

        public boolean isJustExited() {
            return justExited;
        }

        public JustExitedSide getJustExitedSide() {
            return justExitedSide;
        }

        public boolean hasDiagnostics() {
            return hasDiagnostics;
        }

        public BlockNode getBodyBlock() {
            return bodyBlock;
        }
    }

    /// Recursive block node representing either the root document or an expanded embed body.
    public static final class BlockNode {

        private final String blockId;
        private final long ownerEmbedId;
        private final int startOffset;
        private final int endOffset;
        private final List<SliceItem> slices;

        public BlockNode(
                String blockId,
                long ownerEmbedId,
                int startOffset,
                int endOffset,
                List<SliceItem> slices) {
            this.blockId = blockId;
            this.ownerEmbedId = ownerEmbedId;
            this.startOffset = startOffset;
            this.endOffset = endOffset;
            this.slices = Collections.unmodifiableList(new ArrayList<SliceItem>(slices));
        }

        public String getBlockId() {
            return blockId;
        }

        public long getOwnerEmbedId() {
            return ownerEmbedId;
        }

        public int getStartOffset() {
            return startOffset;
        }

        public int getEndOffset() {
            return endOffset;
        }

        public List<SliceItem> getSlices() {
            return slices;
        }
    }

    /// Highlight span for a `[label]` link inside an editable text block.
    public static final class InlineLinkSpan {

        private final int startOffset;
        private final int endOffset;
        private final boolean external;

        public InlineLinkSpan(int startOffset, int endOffset, boolean external) {
            this.startOffset = startOffset;
            this.endOffset = endOffset;
            this.external = external;
        }

        public int getStartOffset() {
            return startOffset;
        }

        public int getEndOffset() {
            return endOffset;
        }

        public boolean isExternal() {
            return external;
        }
    }

    /// Zero-width-drift visual style span derived from r2 tokens for inline painting.
    public static final class InlineStyleSpan {

        public enum Kind {
            LINK,
            EXTERNAL_URL,
            CODE,
            REFERENCE,
            CITATION_QUOTE,
            HEADING,
            FORMAT_MARK,
            BOLD,
            ITALIC,
            STRIKE
        }

        private final Kind kind;
        private final int startOffset;
        private final int endOffset;

        public InlineStyleSpan(Kind kind, int startOffset, int endOffset) {
            this.kind = kind;
            this.startOffset = startOffset;
            this.endOffset = endOffset;
        }

        public Kind getKind() {
            return kind;
        }

        public int getStartOffset() {
            return startOffset;
        }

        public int getEndOffset() {
            return endOffset;
        }
    }

    /// One ancestor entry shown in the quiet nested section breadcrumb bar.
    public static final class BreadcrumbEntry {

        private final long embedId;
        private final String rawLabel;
        private final WtiEmbedVariant variant;

        public BreadcrumbEntry(long embedId, String rawLabel, WtiEmbedVariant variant) {
            this.embedId = embedId;
            this.rawLabel = rawLabel == null ? "" : rawLabel;
            this.variant = variant == null ? WtiEmbedVariant.SEPARATE_LARGE : variant;
        }

        public long getEmbedId() {
            return embedId;
        }

        public String getRawLabel() {
            return rawLabel;
        }

        public WtiEmbedVariant getVariant() {
            return variant;
        }
    }

    /// Complete immutable snapshot published by {@link WtiLiveEditorSession} after each operation.
    public static final class DocumentSnapshot {

        private final long version;
        private final long structureEpoch;
        private final String source;
        private final int caretOffset;
        private final int selectionAnchor;
        private final int caretLine;
        private final int caretColumn;
        private final boolean dirty;
        private final boolean readOnly;
        private final boolean behindSavePoint;
        private final WtiSaveReceipt lastSaveReceipt;
        private final boolean canUndo;
        private final boolean canRedo;
        private final long activeEmbedId;
        private final long justExitedEmbedId;
        private final JustExitedSide justExitedSide;
        private final List<BreadcrumbEntry> focusTrail;
        private final BlockNode rootBlock;
        private final List<InlineLinkSpan> linkSpans;
        private final List<InlineStyleSpan> styleSpans;
        private final List<Diagnostic> diagnostics;
        private final LinkIntentSnapshot linkIntent;
        private final WtiCitationIntentSnapshot citationIntent;
        private final String activeDocPath;
        private final List<WtiPinHealthScanner.PinIssue> pinIssues;
        private final String statusMessage;

        public DocumentSnapshot(
                long version,
                long structureEpoch,
                String source,
                int caretOffset,
                int selectionAnchor,
                int caretLine,
                int caretColumn,
                boolean dirty,
                boolean readOnly,
                boolean behindSavePoint,
                WtiSaveReceipt lastSaveReceipt,
                boolean canUndo,
                boolean canRedo,
                long activeEmbedId,
                long justExitedEmbedId,
                JustExitedSide justExitedSide,
                List<BreadcrumbEntry> focusTrail,
                BlockNode rootBlock,
                List<InlineLinkSpan> linkSpans,
                List<InlineStyleSpan> styleSpans,
                List<Diagnostic> diagnostics,
                LinkIntentSnapshot linkIntent,
                String statusMessage) {
            this(
                    version,
                    structureEpoch,
                    source,
                    caretOffset,
                    selectionAnchor,
                    caretLine,
                    caretColumn,
                    dirty,
                    readOnly,
                    behindSavePoint,
                    lastSaveReceipt,
                    canUndo,
                    canRedo,
                    activeEmbedId,
                    justExitedEmbedId,
                    justExitedSide,
                    focusTrail,
                    rootBlock,
                    linkSpans,
                    styleSpans,
                    diagnostics,
                    linkIntent,
                    null,
                    statusMessage);
        }

        public DocumentSnapshot(
                long version,
                long structureEpoch,
                String source,
                int caretOffset,
                int selectionAnchor,
                int caretLine,
                int caretColumn,
                boolean dirty,
                boolean readOnly,
                boolean behindSavePoint,
                WtiSaveReceipt lastSaveReceipt,
                boolean canUndo,
                boolean canRedo,
                long activeEmbedId,
                long justExitedEmbedId,
                JustExitedSide justExitedSide,
                List<BreadcrumbEntry> focusTrail,
                BlockNode rootBlock,
                List<InlineLinkSpan> linkSpans,
                List<InlineStyleSpan> styleSpans,
                List<Diagnostic> diagnostics,
                LinkIntentSnapshot linkIntent,
                WtiCitationIntentSnapshot citationIntent,
                String statusMessage) {
            this(
                    version, structureEpoch, source, caretOffset, selectionAnchor,
                    caretLine, caretColumn, dirty, readOnly, behindSavePoint,
                    lastSaveReceipt, canUndo, canRedo, activeEmbedId, justExitedEmbedId,
                    justExitedSide, focusTrail, rootBlock, linkSpans, styleSpans,
                    diagnostics, linkIntent, citationIntent, "", null, statusMessage);
        }

        public DocumentSnapshot(
                long version,
                long structureEpoch,
                String source,
                int caretOffset,
                int selectionAnchor,
                int caretLine,
                int caretColumn,
                boolean dirty,
                boolean readOnly,
                boolean behindSavePoint,
                WtiSaveReceipt lastSaveReceipt,
                boolean canUndo,
                boolean canRedo,
                long activeEmbedId,
                long justExitedEmbedId,
                JustExitedSide justExitedSide,
                List<BreadcrumbEntry> focusTrail,
                BlockNode rootBlock,
                List<InlineLinkSpan> linkSpans,
                List<InlineStyleSpan> styleSpans,
                List<Diagnostic> diagnostics,
                LinkIntentSnapshot linkIntent,
                WtiCitationIntentSnapshot citationIntent,
                String activeDocPath,
                List<WtiPinHealthScanner.PinIssue> pinIssues,
                String statusMessage) {
            this.version = version;
            this.structureEpoch = structureEpoch;
            this.source = source == null ? "" : source;
            this.caretOffset = caretOffset;
            this.selectionAnchor = selectionAnchor;
            this.caretLine = caretLine;
            this.caretColumn = caretColumn;
            this.dirty = dirty;
            this.readOnly = readOnly;
            this.behindSavePoint = behindSavePoint;
            this.lastSaveReceipt = lastSaveReceipt;
            this.canUndo = canUndo;
            this.canRedo = canRedo;
            this.activeEmbedId = activeEmbedId;
            this.justExitedEmbedId = justExitedEmbedId;
            this.justExitedSide = justExitedSide;
            this.focusTrail = focusTrail == null
                    ? Collections.<BreadcrumbEntry>emptyList()
                    : Collections.unmodifiableList(new ArrayList<BreadcrumbEntry>(focusTrail));
            this.rootBlock = rootBlock;
            this.linkSpans = linkSpans == null
                    ? Collections.<InlineLinkSpan>emptyList()
                    : Collections.unmodifiableList(new ArrayList<InlineLinkSpan>(linkSpans));
            this.styleSpans = styleSpans == null
                    ? Collections.<InlineStyleSpan>emptyList()
                    : Collections.unmodifiableList(new ArrayList<InlineStyleSpan>(styleSpans));
            this.diagnostics = diagnostics == null
                    ? Collections.<Diagnostic>emptyList()
                    : Collections.unmodifiableList(new ArrayList<Diagnostic>(diagnostics));
            this.linkIntent = linkIntent;
            this.citationIntent = citationIntent;
            this.activeDocPath = activeDocPath == null ? "" : activeDocPath;
            this.pinIssues = pinIssues == null
                    ? Collections.<WtiPinHealthScanner.PinIssue>emptyList()
                    : Collections.unmodifiableList(new ArrayList<WtiPinHealthScanner.PinIssue>(pinIssues));
            this.statusMessage = statusMessage == null ? "" : statusMessage;
        }

        public long getVersion() {
            return version;
        }

        public long getStructureEpoch() {
            return structureEpoch;
        }

        public String getSource() {
            return source;
        }

        public int getCaretOffset() {
            return caretOffset;
        }

        public int getSelectionAnchor() {
            return selectionAnchor;
        }

        public int getSelectionStart() {
            return Math.min(caretOffset, selectionAnchor);
        }

        public int getSelectionEnd() {
            return Math.max(caretOffset, selectionAnchor);
        }

        public boolean hasSelection() {
            return caretOffset != selectionAnchor;
        }

        public int getCaretLine() {
            return caretLine;
        }

        public int getCaretColumn() {
            return caretColumn;
        }

        public boolean isDirty() {
            return dirty;
        }

        public boolean isReadOnly() {
            return readOnly;
        }

        public boolean isBehindSavePoint() {
            return behindSavePoint;
        }

        public WtiSaveReceipt getLastSaveReceipt() {
            return lastSaveReceipt;
        }

        public boolean canUndo() {
            return canUndo;
        }

        public boolean canRedo() {
            return canRedo;
        }

        public long getActiveEmbedId() {
            return activeEmbedId;
        }

        public long getJustExitedEmbedId() {
            return justExitedEmbedId;
        }

        public JustExitedSide getJustExitedSide() {
            return justExitedSide;
        }

        public List<BreadcrumbEntry> getFocusTrail() {
            return focusTrail;
        }

        public BlockNode getRootBlock() {
            return rootBlock;
        }

        public List<InlineLinkSpan> getLinkSpans() {
            return linkSpans;
        }

        public List<InlineStyleSpan> getStyleSpans() {
            return styleSpans;
        }

        public List<Diagnostic> getDiagnostics() {
            return diagnostics;
        }

        public LinkIntentSnapshot getLinkIntent() {
            return linkIntent;
        }

        public WtiCitationIntentSnapshot getCitationIntent() {
            return citationIntent;
        }

        public String getActiveDocPath() {
            return activeDocPath;
        }

        public List<WtiPinHealthScanner.PinIssue> getPinIssues() {
            return pinIssues;
        }

        public String getStatusMessage() {
            return statusMessage;
        }
    }

    private WtiEditorBlockTree() {
    }
}
