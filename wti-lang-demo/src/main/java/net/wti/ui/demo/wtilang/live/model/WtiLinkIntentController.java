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
    private int nodeEnd = -1;
    private int labelStart = -1;
    private int labelEnd = -1;
    private String rawLabel = "";
    private String queryText = "";
    private boolean existingEmbed;
    private long embedId = -1L;
    private long latestQueryRevision;
    private int inlineSelectedIndex;
    private List<WtiLinkSuggestion> latestSuggestions = Collections.emptyList();

    WtiLinkIntentController(WtiLinkTargetProvider targetProvider, AsyncHost asyncHost) {
        this.targetProvider = targetProvider;
        this.asyncHost = asyncHost;
    }

    void setTargetProvider(WtiLinkTargetProvider targetProvider) {
        this.targetProvider = targetProvider;
    }

    boolean isActive() {
        return mode != null;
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
        this.mode = newMode;
        this.nodeStart = node.offset();
        this.nodeEnd = node.endOffset();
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
        latestQueryRevision++;
        mode = null;
        nodeStart = -1;
        nodeEnd = -1;
        labelStart = -1;
        labelEnd = -1;
        rawLabel = "";
        queryText = "";
        existingEmbed = false;
        embedId = -1L;
        inlineSelectedIndex = 0;
        latestSuggestions = Collections.emptyList();
    }

    boolean clearIfCaretMovedOutside(int caretOffset) {
        if (mode != null && (caretOffset < nodeStart || caretOffset > nodeEnd + 8)) {
            clear();
            return true;
        }
        return false;
    }

    boolean stepInlineSuggestion(int delta) {
        if (mode != LinkIntentMode.INLINE_TARGET || latestSuggestions.isEmpty()) {
            return false;
        }
        inlineSelectedIndex = (inlineSelectedIndex + delta + latestSuggestions.size()) % latestSuggestions.size();
        return true;
    }

    WtiLinkSuggestion selectedInlineSuggestion() {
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
        if (ch == '(' && mode == LinkIntentMode.AMBIENT && caretOffset == nodeEnd + 1) {
            mode = LinkIntentMode.INLINE_TARGET;
            queryText = "";
            nodeEnd = caretOffset;
            issueQuery();
            return "Link target \u2014 type target, then ) or Enter (Esc to dismiss)";
        }
        if (prevIntentInline) {
            if (ch == ')') {
                clear();
                return "Link target committed";
            }
            if (caretOffset > nodeEnd) {
                nodeEnd = caretOffset;
                final int qStart = source.indexOf('(', labelEnd);
                if (qStart >= 0 && qStart < caretOffset) {
                    queryText = source.substring(qStart + 1, caretOffset);
                    issueQuery();
                } else {
                    clear();
                }
                return "";
            }
        }
        if (mode == LinkIntentMode.AMBIENT) {
            if (isAllowedArrowContinuationChar(ch) && isTrailingAfterLabelClose(source, caretOffset)) {
                nodeEnd = caretOffset;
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

    boolean updateAfterBackspace(char deletedChar, String source, int caretOffset) {
        if (mode != LinkIntentMode.INLINE_TARGET) {
            return false;
        }
        if (deletedChar == '(' || caretOffset <= labelEnd + 1) {
            mode = LinkIntentMode.AMBIENT;
            queryText = "";
            nodeEnd = Math.min(source.length(), labelEnd + 1);
            return true;
        }
        final int qStart = source.indexOf('(', labelEnd);
        if (qStart >= 0 && qStart < caretOffset) {
            nodeEnd = caretOffset;
            queryText = source.substring(qStart + 1, caretOffset);
            issueQuery();
        } else {
            clear();
        }
        return true;
    }

    ApplyPlan planApplySuggestion(WtiLinkSuggestion suggestion, String source) {
        if (suggestion == null || mode == null) {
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
            final int start = Math.max(0, Math.min(nodeStart, source.length()));
            final int end = Math.max(start, Math.min(nodeEnd, source.length()));
            final int bodyCaret = start + replacement.length() - 1;
            return new ApplyPlan(
                    false,
                    -1L,
                    variant,
                    true,
                    new TextEdit(start, end, replacement),
                    bodyCaret,
                    "Converted to " + variant.getBadge() + " section \u2014 type } to exit");
        }
        final String target = suggestion.getTargetText();
        final String replacement = "[" + rawLabel + "](" + target + ")";
        final int start = Math.max(0, Math.min(nodeStart, source.length()));
        final int end = Math.max(start, Math.min(nodeEnd, source.length()));
        final int after = start + replacement.length();
        final String msg = suggestion.isUnavailable()
                ? "Target unavailable: " + suggestion.getAvailabilityReason()
                : "Linked to " + target;
        return new ApplyPlan(false, -1L, null, false, new TextEdit(start, end, replacement), after, msg);
    }

    LinkIntentSnapshot toSnapshot() {
        if (mode == null) {
            return null;
        }
        return new LinkIntentSnapshot(
                mode,
                nodeStart,
                nodeEnd,
                labelStart,
                labelEnd,
                rawLabel,
                queryText,
                latestQueryRevision,
                inlineSelectedIndex,
                existingEmbed,
                embedId,
                latestSuggestions);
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
        if (targetProvider == null || mode == null) {
            latestSuggestions = Collections.emptyList();
            return;
        }
        final long rev = ++latestQueryRevision;
        inlineSelectedIndex = 0;
        final String label = rawLabel;
        final String query = queryText;
        final String docSource = asyncHost.getSource();
        targetProvider.query(rev, label, query, docSource, new WtiLinkTargetProvider.Callback() {
            @Override
            public void onResults(long queryRevision, List<WtiLinkSuggestion> suggestions) {
                if (queryRevision != latestQueryRevision || mode == null) {
                    return;
                }
                latestSuggestions = suggestions == null
                        ? Collections.<WtiLinkSuggestion>emptyList()
                        : Collections.unmodifiableList(new ArrayList<WtiLinkSuggestion>(suggestions));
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
