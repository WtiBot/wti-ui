package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.parse.TextEdit;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.TextSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentMode;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentSnapshot;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Owns the link-editor intent state machine (`[label]` ambient intent, inline `(target)`
/// completion, and engaged popover query/selection) with stale-result revision dropping.
final class WtiLinkIntentController {

    interface AsyncHost {
        String getSource();

        long getStructureEpoch();

        void onAsyncResultsUpdated();
    }

    static final class ApplyPlan {
        final boolean changeExistingEmbedVariant;
        final long existingEmbedId;
        final WtiEmbedVariant variant;
        final boolean convertedToNewEmbed;
        final TextEdit edit;
        final int newCaret;
        final String statusMessage;

        private ApplyPlan(
                boolean changeExistingEmbedVariant,
                long existingEmbedId,
                WtiEmbedVariant variant,
                boolean convertedToNewEmbed,
                TextEdit edit,
                int newCaret,
                String statusMessage) {
            this.changeExistingEmbedVariant = changeExistingEmbedVariant;
            this.existingEmbedId = existingEmbedId;
            this.variant = variant;
            this.convertedToNewEmbed = convertedToNewEmbed;
            this.edit = edit;
            this.newCaret = newCaret;
            this.statusMessage = statusMessage;
        }
    }

    private final AsyncHost asyncHost;
    private WtiLinkTargetProvider targetProvider;

    private LinkIntentMode mode;
    private int nodeStart = -1;
    private String parsedText = "";
    private String continuation = "";
    private int labelStart = -1;
    private int labelEnd = -1;
    private String rawLabel = "";
    private String queryText = "";
    private boolean existingEmbed;
    private long embedId = -1L;
    private long activationEpoch;
    private int inlineSelectedIndex;
    private volatile SuggestionQuery latestQuery = new SuggestionQuery(0);

    /// Keep replies on their originating request, even if the provider finishes after a new query.
    private static final class SuggestionQuery {
        final long revision;
        volatile List<WtiLinkSuggestion> rows = Collections.emptyList();

        SuggestionQuery(long revision) {
            this.revision = revision;
        }
    }

    WtiLinkIntentController(WtiLinkTargetProvider targetProvider, AsyncHost asyncHost) {
        this.targetProvider = targetProvider;
        this.asyncHost = asyncHost;
    }

    void setTargetProvider(WtiLinkTargetProvider targetProvider) {
        if (this.targetProvider == targetProvider) {
            return;
        }
        this.targetProvider = targetProvider;
        if (isActive()) {
            issueQuery();
            asyncHost.onAsyncResultsUpdated();
        }
    }

    boolean isActive() {
        return mode != null && activationEpoch == asyncHost.getStructureEpoch();
    }

    /// Retire stale offsets and pending replies before publishing a changed structure.
    void clearIfStructureChanged() {
        if (mode != null && !isActive()) {
            clear();
        }
    }

    boolean isPopoverEngaged() {
        return mode == LinkIntentMode.POPOVER_ENGAGED;
    }

    boolean isAmbientOrInline() {
        return mode == LinkIntentMode.AMBIENT || mode == LinkIntentMode.INLINE_TARGET;
    }

    boolean isInlineTarget() {
        return mode == LinkIntentMode.INLINE_TARGET;
    }

    int getLabelStart() {
        return labelStart;
    }

    void activate(SyntaxNode node, LinkIntentMode newMode, long nodeEmbedId, String query) {
        final TextSpan labelSpan = WtiParserContextHelper.labelSpan(node);
        // Query updates and Tab engagement keep the original node's epoch.
        this.activationEpoch = asyncHost.getStructureEpoch();
        this.mode = newMode;
        this.nodeStart = node.offset();
        this.parsedText = node.text();
        this.continuation = "";
        this.labelStart = labelSpan == null ? node.offset() : labelSpan.start();
        this.labelEnd = labelSpan == null ? node.endOffset() : labelSpan.end();
        this.rawLabel = WtiParserContextHelper.rawLabelText(node);
        this.queryText = query == null ? "" : query;
        this.existingEmbed = node.kind() == SyntaxKind.EMBED;
        this.embedId = existingEmbed ? nodeEmbedId : -1L;
        issueQuery();
    }

    void clear() {
        // A reopened editor may have no provider to issue a fresh query.
        latestQuery = new SuggestionQuery(latestQuery.revision + 1);
        mode = null;
        nodeStart = -1;
        parsedText = "";
        continuation = "";
        labelStart = -1;
        labelEnd = -1;
        rawLabel = "";
        queryText = "";
        existingEmbed = false;
        embedId = -1L;
        inlineSelectedIndex = 0;
    }

    private int replacementEnd() {
        return nodeStart + parsedText.length() + continuation.length();
    }

    /// The parser owns the original node. Only the unfinished target or arrow typed
    /// contiguously after it belongs to the picker, even after Tab changes the mode.
    boolean clearIfRangeChanged(ParseResult result) {
        if (mode == null) {
            return false;
        }
        final SyntaxNode node = WtiParserContextHelper.findLinkOrEmbedAtCaret(result, nodeStart);
        if (isActive() && node != null && node.kind() == (existingEmbed ? SyntaxKind.EMBED : SyntaxKind.LINK)
                && node.offset() == nodeStart && node.endOffset() == nodeStart + parsedText.length()
                && result.source().startsWith(parsedText, nodeStart)
                && result.source().startsWith(continuation, node.endOffset())) {
            return false;
        }
        clear();
        return true;
    }

    boolean clearIfCaretMovedOutside(int caretOffset) {
        if (mode != null && (caretOffset < nodeStart || caretOffset > replacementEnd() + 8)) {
            clear();
            return true;
        }
        return false;
    }

    boolean stepInlineSuggestion(int delta) {
        final List<WtiLinkSuggestion> latestSuggestions = latestQuery.rows;
        if (mode != LinkIntentMode.INLINE_TARGET || latestSuggestions.isEmpty()) {
            return false;
        }
        inlineSelectedIndex = (inlineSelectedIndex + delta + latestSuggestions.size()) % latestSuggestions.size();
        return true;
    }

    WtiLinkSuggestion selectedInlineSuggestion() {
        final List<WtiLinkSuggestion> latestSuggestions = latestQuery.rows;
        if (mode != LinkIntentMode.INLINE_TARGET || latestSuggestions.isEmpty()) {
            return null;
        }
        final int idx = Math.max(0, Math.min(inlineSelectedIndex, latestSuggestions.size() - 1));
        return latestSuggestions.get(idx);
    }

    boolean engageFromTab() {
        if (!isAmbientOrInline()) {
            return false;
        }
        mode = LinkIntentMode.POPOVER_ENGAGED;
        issueQuery();
        return true;
    }

    boolean engageCurrent() {
        if (mode == null) {
            return false;
        }
        mode = LinkIntentMode.POPOVER_ENGAGED;
        issueQuery();
        return true;
    }

    void updatePopoverQuery(String query) {
        if (mode != LinkIntentMode.POPOVER_ENGAGED) {
            return;
        }
        this.queryText = query == null ? "" : query;
        issueQuery();
    }

    /// Updates intent state after typing `ch`; returns a non-null status message when handled.
    String updateAfterTypedChar(
            char ch,
            boolean prevIntentInline,
            int oldLabelStart,
            ParseResult parseResult,
            String source,
            int caretOffset) {
        if (ch == ']') {
            final SyntaxNode link = WtiParserContextHelper.findLinkEndingAt(parseResult, caretOffset);
            if (link != null) {
                activate(link, LinkIntentMode.AMBIENT, -1L, "");
                return "Link created \u2014 keep typing ->{ or prose, or Tab / Ctrl+Space for options";
            }
        }
        final boolean appended = caretOffset == replacementEnd() + 1;
        if (ch == '(' && mode == LinkIntentMode.AMBIENT && appended) {
            mode = LinkIntentMode.INLINE_TARGET;
            queryText = "";
            continuation += ch;
            issueQuery();
            return "Link target \u2014 type target, then ) or Enter (Esc to dismiss)";
        }
        if (prevIntentInline) {
            if (ch == ')') {
                clear();
                return "Link target committed";
            }
            if (isInlineTarget() && appended) {
                continuation += ch;
                queryText += ch;
                issueQuery();
                return "";
            }
        }
        if (mode == LinkIntentMode.AMBIENT) {
            if (appended && isAllowedArrowContinuationChar(ch) && isTrailingAfterLabelClose(source, caretOffset)) {
                continuation += ch;
                return "";
            }
            clear();
            return "";
        }
        if (oldLabelStart >= 0 && mode != null) {
            clear();
        }
        return null;
    }

    /// Deleting even well beyond the label can balance parentheses and extend the link.
    void updateAfterDeletion(TextEdit edit, ParseResult parseResult) {
        if (mode == null) {
            return;
        }
        if (edit.start() >= replacementEnd()) {
            clearIfRangeChanged(parseResult);
            return;
        }
        final int parsedEnd = nodeStart + parsedText.length();
        if (!isInlineTarget() || edit.end() != replacementEnd() || edit.start() < parsedEnd) {
            clear();
            return;
        }
        continuation = continuation.substring(0, edit.start() - parsedEnd);
        if (clearIfRangeChanged(parseResult)) {
            return;
        }
        if (continuation.isEmpty()) {
            mode = LinkIntentMode.AMBIENT;
            queryText = "";
        } else {
            final int qStart = continuation.indexOf('(');
            if (qStart < 0) {
                clear();
                return;
            }
            queryText = continuation.substring(qStart + 1);
        }
        issueQuery();
    }

    ApplyPlan planApplySuggestion(WtiLinkSuggestion suggestion) {
        if (suggestion == null || !isActive()) {
            return null;
        }
        // A provider may replace all rows without changing the query.
        final SuggestionQuery query = targetProvider == null ? null : latestQuery;
        if (!suggestion.isFrom(query) || (query != null && !query.rows.contains(suggestion))) {
            return null;
        }
        if (suggestion.getKind() == WtiLinkSuggestion.Kind.EMBED_VARIANT) {
            final WtiEmbedVariant variant = suggestion.getEmbedVariant();
            if (variant == null) {
                return null;
            }
            if (existingEmbed && embedId > 0) {
                final long targetEmbed = embedId;
                return new ApplyPlan(true, targetEmbed, variant, false, null, -1, "");
            }
            final String label = rawLabel;
            final String replacement = variant.getOpenDelim() + label + variant.getCloseDelim()
                    + variant.getArrow() + "{}";
            final int bodyCaret = nodeStart + replacement.length() - 1;
            return new ApplyPlan(
                    false,
                    -1L,
                    variant,
                    true,
                    new TextEdit(nodeStart, replacementEnd(), replacement),
                    bodyCaret,
                    "Converted to " + variant.getBadge() + " section \u2014 type } to exit");
        }
        final String target = suggestion.getTargetText();
        final String replacement = "[" + rawLabel + "](" + target + ")";
        final int after = nodeStart + replacement.length();
        final String msg = suggestion.isUnavailable()
                ? "Target unavailable: " + suggestion.getAvailabilityReason()
                : "Linked to " + target;
        return new ApplyPlan(false, -1L, null, false, new TextEdit(nodeStart, replacementEnd(), replacement), after, msg);
    }

    LinkIntentSnapshot toSnapshot() {
        if (mode == null) {
            return null;
        }
        final SuggestionQuery query = latestQuery;
        return new LinkIntentSnapshot(
                mode,
                nodeStart,
                replacementEnd(),
                labelStart,
                labelEnd,
                rawLabel,
                queryText,
                query.revision,
                inlineSelectedIndex,
                existingEmbed,
                embedId,
                query.rows);
    }

    static String extractExistingLinkTarget(SyntaxNode linkNode) {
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

    private void issueQuery() {
        final SuggestionQuery request = new SuggestionQuery(latestQuery.revision + 1);
        latestQuery = request;
        inlineSelectedIndex = 0;
        if (targetProvider == null || mode == null) {
            return;
        }
        final String label = rawLabel;
        final String query = queryText;
        final String docSource = asyncHost.getSource();
        targetProvider.query(request.revision, label, query, docSource, new WtiLinkTargetProvider.Callback() {
            @Override
            public void onResults(long queryRevision, List<WtiLinkSuggestion> suggestions) {
                if (request != latestQuery || queryRevision != request.revision || !isActive()) {
                    return;
                }
                final List<WtiLinkSuggestion> rows = new ArrayList<>();
                if (suggestions != null) {
                    for (WtiLinkSuggestion suggestion : suggestions) {
                        rows.add(suggestion.forQuery(request));
                    }
                }
                request.rows = Collections.unmodifiableList(rows);
                asyncHost.onAsyncResultsUpdated();
            }
        });
    }

    private static boolean isAllowedArrowContinuationChar(char ch) {
        return ch == ' ' || ch == '\t' || ch == '-' || ch == '<' || ch == '>' || ch == '+';
    }

    private boolean isTrailingAfterLabelClose(String source, int caretOffset) {
        if (labelEnd < 0 || caretOffset <= labelEnd) {
            return false;
        }
        final int rbracket = source.indexOf(']', labelEnd);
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
}
