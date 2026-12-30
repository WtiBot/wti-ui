package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.parse.WtiParser;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;
import de.mocra.cy.lang.syntax.TextSpan;

import java.util.List;

/// Pure-Java-8 parser-context helpers over the vendored lossless r2 {@link ParseResult}.
///
/// Centralizes UTF-16 surrogate-pair safety, backslash escape parity, parser-context brace
/// checks, embed opener recognition, and embed body span extraction so the editing session
/// agrees with {@link WtiParser} instead of maintaining a divergent heuristic.
public final class WtiParserContextHelper {

    /// Matched {@code [label]->} / {@code (label)<-} header immediately before a typed {@code &#123;}.
    public static final class EmbedOpenerMatch {

        private final int headerStart;
        private final int headerEnd;
        private final int labelStart;
        private final int labelEnd;
        private final String rawLabel;
        private final String arrow;
        private final WtiEmbedVariant variant;

        public EmbedOpenerMatch(
                int headerStart,
                int headerEnd,
                int labelStart,
                int labelEnd,
                String rawLabel,
                String arrow,
                WtiEmbedVariant variant) {
            this.headerStart = headerStart;
            this.headerEnd = headerEnd;
            this.labelStart = labelStart;
            this.labelEnd = labelEnd;
            this.rawLabel = rawLabel;
            this.arrow = arrow;
            this.variant = variant;
        }

        public int getHeaderStart() {
            return headerStart;
        }

        public int getHeaderEnd() {
            return headerEnd;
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

        public String getArrow() {
            return arrow;
        }

        public WtiEmbedVariant getVariant() {
            return variant;
        }
    }

    private WtiParserContextHelper() {
    }

    /// Clamps `offset` into `[0, source.length()]` without landing inside a UTF-16 surrogate pair.
    public static int clampToCodePointBoundary(String source, int offset, boolean preferBackward) {
        if (source == null || source.isEmpty()) {
            return 0;
        }
        int clamped = Math.max(0, Math.min(offset, source.length()));
        if (clamped > 0 && clamped < source.length()
                && Character.isHighSurrogate(source.charAt(clamped - 1))
                && Character.isLowSurrogate(source.charAt(clamped))) {
            clamped = preferBackward ? clamped - 1 : clamped + 1;
        }
        return clamped;
    }

    /// Moves `offset` one Unicode code point left or right, never splitting surrogate pairs.
    public static int stepCodePoint(String source, int offset, int delta) {
        final int safe = clampToCodePointBoundary(source, offset, delta <= 0);
        if (delta < 0) {
            return safe == 0 ? 0 : Character.offsetByCodePoints(source, safe, -1);
        }
        if (delta > 0) {
            return safe >= source.length() ? source.length() : Character.offsetByCodePoints(source, safe, 1);
        }
        return safe;
    }

    /// Returns true when the character at `offset` is escaped by an odd run of preceding backslashes.
    public static boolean isEscapedByBackslashes(String source, int offset) {
        if (source == null || offset <= 0 || offset > source.length()) {
            return false;
        }
        int count = 0;
        int i = offset - 1;
        while (i >= 0 && source.charAt(i) == '\\') {
            count++;
            i--;
        }
        return (count & 1) == 1;
    }

    /// True when typing a brace at `offset` stays literal based on r2 parser context
    /// (odd backslash escape parity, or inside code span, fenced code block, or quote).
    public static boolean isBraceLiteralAt(ParseResult result, int offset, char braceChar) {
        if (result == null) {
            return false;
        }
        final String source = result.source();
        if (isEscapedByBackslashes(source, offset)) {
            return true;
        }
        final int probe = offset > 0 ? Math.min(offset - 1, source.length() - 1) : 0;
        if (source.isEmpty()) {
            return false;
        }
        final List<SyntaxNode> ancestors = result.root().ancestorsAtOrEnd(probe);
        for (int i = ancestors.size() - 1; i >= 0; i--) {
            final SyntaxNode node = ancestors.get(i);
            final SyntaxKind kind = node.kind();
            if (kind == SyntaxKind.CODE_BLOCK) {
                return offset > node.offset() && offset <= node.endOffset();
            }
            if (kind == SyntaxKind.CODE) {
                // Inside a closed code span (before closing backtick), braces are literal.
                if (isInsideClosedSpan(node, offset)) {
                    return true;
                }
                // Inside an unclosed code span, match WtiParser: `{` is literal; `}` still closes body unless escaped.
                if (braceChar == '{' && offset > node.offset()) {
                    return true;
                }
            }
            if (kind == SyntaxKind.QUOTE) {
                if (isInsideClosedSpan(node, offset)) {
                    return true;
                }
                // Per r2 default 3 (WtiParser.parseTripleQuote / parseQuote), an unclosed quote
                // inside an embed body yields to an unescaped `}`.
                if (braceChar == '{' && offset > node.offset()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isInsideClosedSpan(SyntaxNode spanNode, int offset) {
        final List<SyntaxElement> children = spanNode.children();
        if (children.size() < 2) {
            return false;
        }
        final SyntaxElement first = children.get(0);
        final SyntaxElement last = children.get(children.size() - 1);
        final boolean closed = first.kind() == last.kind() && first.offset() != last.offset();
        return closed && offset > first.endOffset() - 1 && offset <= last.offset();
    }

    /// True when `offset` is inside a code span, code block, or quote where `[label]` should not trigger.
    public static boolean isInLiteralContext(ParseResult result, int offset) {
        if (result == null || result.source().isEmpty()) {
            return false;
        }
        final int probe = Math.max(0, Math.min(offset, result.source().length() - 1));
        final List<SyntaxNode> ancestors = result.root().ancestorsAtOrEnd(probe);
        for (int i = 0; i < ancestors.size(); i++) {
            final SyntaxKind k = ancestors.get(i).kind();
            if (k == SyntaxKind.CODE || k == SyntaxKind.CODE_BLOCK || k == SyntaxKind.QUOTE) {
                return true;
            }
        }
        return false;
    }

    /// Returns the {@link SyntaxKind#LINK} node whose closing delimiter ends exactly at `caretOffset`.
    public static SyntaxNode findLinkEndingAt(ParseResult result, int caretOffset) {
        if (result == null || caretOffset <= 0 || isInLiteralContext(result, caretOffset - 1)) {
            return null;
        }
        final List<SyntaxNode> ancestors = result.root().ancestorsAtOrEnd(caretOffset);
        for (int i = ancestors.size() - 1; i >= 0; i--) {
            final SyntaxNode n = ancestors.get(i);
            if (n.kind() == SyntaxKind.LINK && n.endOffset() == caretOffset
                    && n.firstChildToken(SyntaxKind.RBRACKET) != null) {
                return n;
            }
        }
        return null;
    }

    /// Finds a {@link SyntaxKind#LINK} or {@link SyntaxKind#EMBED} whose header covers `caretOffset`.
    public static SyntaxNode findLinkOrEmbedAtCaret(ParseResult result, int caretOffset) {
        if (result == null) {
            return null;
        }
        final String source = result.source();
        final int[] probes = caretOffset > 0
                ? new int[]{Math.min(caretOffset, Math.max(0, source.length() - 1)), caretOffset - 1}
                : new int[]{0};
        if (source.isEmpty()) {
            return null;
        }
        for (int p = 0; p < probes.length; p++) {
            final List<SyntaxNode> ancestors = result.root().ancestorsAtOrEnd(probes[p]);
            for (int i = ancestors.size() - 1; i >= 0; i--) {
                final SyntaxNode n = ancestors.get(i);
                if (n.kind() == SyntaxKind.LINK
                        && n.firstChildToken(SyntaxKind.LBRACKET) != null
                        && caretOffset >= n.offset() && caretOffset <= n.endOffset()) {
                    return n;
                }
                if (n.kind() == SyntaxKind.EMBED) {
                    final SyntaxToken lbrace = n.firstChildToken(SyntaxKind.LBRACE);
                    if (lbrace != null && caretOffset >= n.offset() && caretOffset <= lbrace.endOffset()) {
                        return n;
                    }
                }
            }
        }
        return null;
    }

    /// Recognizes `[label]<ws?><arrow><ws?>` or `(label)<ws?><arrow><ws?>` ending right at `caretOffset`
    /// (for arrows `->`, `<-`, `+>`, `<+`), outside literal contexts and within {@link WtiParser#MAX_EMBED_DEPTH}.
    public static EmbedOpenerMatch findEmbedOpenerBeforeBrace(
            ParseResult result,
            String source,
            int caretOffset) {
        if (result == null || source == null || caretOffset < 4) {
            return null;
        }
        if (isEscapedByBackslashes(source, caretOffset)) {
            return null;
        }
        if (isInLiteralContext(result, caretOffset - 1)) {
            return null;
        }
        if (embedDepthAt(result, caretOffset) >= WtiParser.MAX_EMBED_DEPTH) {
            return null;
        }
        int end = caretOffset;
        while (end > 0 && (source.charAt(end - 1) == ' ' || source.charAt(end - 1) == '\t')) {
            end--;
        }
        if (end < 2) {
            return null;
        }
        final String arrow = source.substring(end - 2, end);
        if (!"->".equals(arrow) && !"<-".equals(arrow) && !"+>".equals(arrow) && !"<+".equals(arrow)) {
            return null;
        }
        int closePos = end - 2;
        while (closePos > 0 && (source.charAt(closePos - 1) == ' ' || source.charAt(closePos - 1) == '\t')) {
            closePos--;
        }
        if (closePos <= 0) {
            return null;
        }
        final char closeChar = source.charAt(closePos - 1);
        final boolean inline;
        final char openChar;
        if (closeChar == ']') {
            inline = false;
            openChar = '[';
        } else if (closeChar == ')') {
            inline = true;
            openChar = '(';
        } else {
            return null;
        }
        if (isEscapedByBackslashes(source, closePos - 1)) {
            return null;
        }
        final int openPos = findMatchingLabelOpen(source, closePos - 1, openChar, closeChar);
        if (openPos < 0) {
            return null;
        }
        if (isEscapedByBackslashes(source, openPos)) {
            return null;
        }
        final String rawLabel = source.substring(openPos + 1, closePos - 1);
        final WtiEmbedVariant variant = WtiEmbedVariant.fromDelimiters(inline, arrow);
        return new EmbedOpenerMatch(
                openPos,
                caretOffset,
                openPos + 1,
                closePos - 1,
                rawLabel,
                arrow,
                variant);
    }

    private static int findMatchingLabelOpen(String source, int closeIndex, char openChar, char closeChar) {
        int depth = 1;
        for (int i = closeIndex - 1; i >= 0; i--) {
            final char c = source.charAt(i);
            if (c == '\n' || c == '\r') {
                return -1;
            }
            if (isEscapedByBackslashes(source, i)) {
                continue;
            }
            if (c == closeChar) {
                depth++;
            } else if (c == openChar) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    /// Returns the number of enclosing {@link SyntaxKind#EMBED} nodes at `offset`.
    public static int embedDepthAt(ParseResult result, int offset) {
        if (result == null || result.source().isEmpty()) {
            return 0;
        }
        final int probe = Math.max(0, Math.min(offset, result.source().length() - 1));
        int depth = 0;
        final List<SyntaxNode> ancestors = result.root().ancestorsAtOrEnd(probe);
        for (int i = 0; i < ancestors.size(); i++) {
            if (ancestors.get(i).kind() == SyntaxKind.EMBED) {
                depth++;
            }
        }
        return depth;
    }

    /// Returns the innermost {@link SyntaxKind#EMBED} whose body span contains `offset`.
    public static SyntaxNode findEnclosingEmbedForBody(ParseResult result, int offset) {
        if (result == null || result.source().isEmpty()) {
            return null;
        }
        final int probe = Math.max(0, Math.min(offset, result.source().length() - 1));
        final List<SyntaxNode> ancestors = result.root().ancestorsAtOrEnd(probe);
        for (int i = ancestors.size() - 1; i >= 0; i--) {
            final SyntaxNode n = ancestors.get(i);
            if (n.kind() == SyntaxKind.EMBED) {
                final TextSpan body = embedBodySpan(n);
                if (body != null && offset >= body.start() && offset <= body.end()) {
                    return n;
                }
            }
        }
        return null;
    }

    /// Returns the exact `[after LBRACE, before RBRACE)` body span of an {@link SyntaxKind#EMBED} node.
    public static TextSpan embedBodySpan(SyntaxNode embedNode) {
        if (embedNode == null || embedNode.kind() != SyntaxKind.EMBED) {
            return null;
        }
        final SyntaxToken lbrace = embedNode.firstChildToken(SyntaxKind.LBRACE);
        if (lbrace == null) {
            return null;
        }
        final SyntaxToken rbrace = embedNode.firstChildToken(SyntaxKind.RBRACE);
        final int start = lbrace.endOffset();
        final int end = rbrace != null ? rbrace.offset() : embedNode.endOffset();
        if (end < start) {
            return new TextSpan(start, start);
        }
        return new TextSpan(start, end);
    }

    /// Returns the exact `[labelStart, labelEnd)` span of a LINK or EMBED node's label text.
    public static TextSpan labelSpan(SyntaxNode node) {
        if (node == null) {
            return null;
        }
        final SyntaxNode label = node.firstChildNode(SyntaxKind.LABEL);
        return label == null ? null : label.span();
    }

    /// Returns the raw label text of a LINK or EMBED node, preserving escapes and spacing.
    public static String rawLabelText(SyntaxNode node) {
        final TextSpan span = labelSpan(node);
        if (span == null) {
            return "";
        }
        final SyntaxNode label = node.firstChildNode(SyntaxKind.LABEL);
        return label == null ? "" : label.text();
    }

    /// Infers the {@link WtiEmbedVariant} for an r2 {@link SyntaxKind#EMBED} node.
    public static WtiEmbedVariant variantOf(SyntaxNode embedNode) {
        if (embedNode == null || embedNode.kind() != SyntaxKind.EMBED) {
            return WtiEmbedVariant.SEPARATE_LARGE;
        }
        final boolean inline = embedNode.firstChildToken(SyntaxKind.LPAREN) != null;
        final SyntaxToken arrowTok = embedNode.firstChildToken(SyntaxKind.ARROW);
        final String arrow = arrowTok == null ? "->" : arrowTok.text();
        return WtiEmbedVariant.fromDelimiters(inline, arrow);
    }

    /// Detects the dominant line ending in `source`, defaulting to `\n`.
    public static String detectPreferredLineEnding(String source) {
        if (source == null || source.isEmpty()) {
            return "\n";
        }
        int crlf = 0;
        int lf = 0;
        for (int i = 0; i < source.length(); i++) {
            final char c = source.charAt(i);
            if (c == '\r' && i + 1 < source.length() && source.charAt(i + 1) == '\n') {
                crlf++;
                i++;
            } else if (c == '\n') {
                lf++;
            }
        }
        return crlf > lf ? "\r\n" : "\n";
    }
}
