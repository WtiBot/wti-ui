package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;

import java.util.List;

/// Pure-Java-8 helper for r2 citation AST lookup, `@person` / `@person: query` trigger
/// detection, and lossless r2 citation formatting.
///
/// Word/sentence chunk-resizing math lives in {@link WtiCitationRangeMath}.
public final class WtiCitationHelper {

    public static final class CitationNodeInfo {
        private final int nodeStart;
        private final int nodeEnd;
        private final String authorHandle;
        private final String linkLabel;
        private final String linkTarget;
        private final String quoteText;
        private final boolean tripleQuote;
        private final boolean hasLink;
        private final boolean hasQuote;

        public CitationNodeInfo(
                int nodeStart,
                int nodeEnd,
                String authorHandle,
                String linkLabel,
                String linkTarget,
                String quoteText,
                boolean tripleQuote,
                boolean hasLink,
                boolean hasQuote) {
            this.nodeStart = nodeStart;
            this.nodeEnd = nodeEnd;
            this.authorHandle = WtiCitationStatement.normalizeHandle(authorHandle);
            this.linkLabel = linkLabel == null ? "" : linkLabel;
            this.linkTarget = linkTarget == null ? "" : linkTarget;
            this.quoteText = quoteText == null ? "" : quoteText;
            this.tripleQuote = tripleQuote;
            this.hasLink = hasLink;
            this.hasQuote = hasQuote;
        }

        public int getNodeStart() {
            return nodeStart;
        }

        public int getNodeEnd() {
            return nodeEnd;
        }

        public String getAuthorHandle() {
            return authorHandle;
        }

        public String getLinkLabel() {
            return linkLabel;
        }

        public String getLinkTarget() {
            return linkTarget;
        }

        public String getQuoteText() {
            return quoteText;
        }

        public boolean isTripleQuote() {
            return tripleQuote;
        }

        public boolean hasLink() {
            return hasLink;
        }

        public boolean hasQuote() {
            return hasQuote;
        }
    }

    public static final class MentionTrigger {
        public enum Kind {
            PERSON_PICK,
            STATEMENT_SEARCH
        }

        private final Kind kind;
        private final int triggerStart;
        private final int triggerEnd;
        private final String authorHandle;
        private final String queryText;

        public MentionTrigger(
                Kind kind,
                int triggerStart,
                int triggerEnd,
                String authorHandle,
                String queryText) {
            this.kind = kind;
            this.triggerStart = triggerStart;
            this.triggerEnd = triggerEnd;
            this.authorHandle = WtiCitationStatement.normalizeHandle(authorHandle);
            this.queryText = queryText == null ? "" : queryText;
        }

        public Kind getKind() {
            return kind;
        }

        public int getTriggerStart() {
            return triggerStart;
        }

        public int getTriggerEnd() {
            return triggerEnd;
        }

        public String getAuthorHandle() {
            return authorHandle;
        }

        public String getQueryText() {
            return queryText;
        }
    }

    private WtiCitationHelper() {
    }

    /// Finds an r2 {@link SyntaxKind#REFERENCE} node containing or adjacent to `caretOffset`.
    public static CitationNodeInfo findReferenceAtCaret(ParseResult parseResult, int caretOffset) {
        if (parseResult == null) {
            return null;
        }
        final String source = parseResult.source();
        if (source.isEmpty()) {
            return null;
        }
        final int clamped = Math.max(0, Math.min(caretOffset, source.length()));
        final int[] probes = clamped > 0 && clamped < source.length()
                ? new int[]{clamped, clamped - 1}
                : new int[]{Math.max(0, Math.min(clamped, source.length() - 1))};
        for (int p = 0; p < probes.length; p++) {
            final List<SyntaxNode> ancestors = parseResult.root().ancestorsAtOrEnd(probes[p]);
            for (int i = ancestors.size() - 1; i >= 0; i--) {
                final SyntaxNode node = ancestors.get(i);
                if (node.kind() == SyntaxKind.REFERENCE
                        && clamped >= node.offset() && clamped <= node.endOffset()) {
                    return toNodeInfo(node);
                }
            }
        }
        return null;
    }

    private static CitationNodeInfo toNodeInfo(SyntaxNode refNode) {
        final SyntaxToken identTok = refNode.firstChildToken(SyntaxKind.IDENT);
        final String author = identTok == null ? "" : identTok.text();
        final SyntaxNode linkNode = refNode.firstChildNode(SyntaxKind.LINK);
        final SyntaxNode quoteNode = refNode.firstChildNode(SyntaxKind.QUOTE);

        String linkLabel = "";
        String linkTarget = "";
        if (linkNode != null) {
            final SyntaxNode label = linkNode.firstChildNode(SyntaxKind.LABEL);
            if (label != null) {
                linkLabel = label.text();
            }
            final SyntaxNode target = linkNode.firstChildNode(SyntaxKind.LINK_TARGET);
            if (target != null) {
                final SyntaxNode tLabel = target.firstChildNode(SyntaxKind.LABEL);
                linkTarget = tLabel == null ? "" : tLabel.text();
            }
        }

        String quoteText = "";
        boolean triple = false;
        if (quoteNode != null) {
            final SyntaxToken mark = quoteNode.firstChildToken(SyntaxKind.QUOTE_MARK);
            triple = mark != null && mark.text().length() == 3;
            final StringBuilder qb = new StringBuilder();
            final List<SyntaxElement> children = quoteNode.children();
            for (int i = 0; i < children.size(); i++) {
                final SyntaxElement el = children.get(i);
                if (el.kind() == SyntaxKind.QUOTE_TEXT || el.kind() == SyntaxKind.NEWLINE) {
                    qb.append(el.text());
                } else if (el.kind() == SyntaxKind.ESCAPE && el.text().length() >= 2) {
                    qb.append(el.text().charAt(1));
                }
            }
            quoteText = qb.toString();
        }

        return new CitationNodeInfo(
                refNode.offset(),
                refNode.endOffset(),
                author,
                linkLabel,
                linkTarget,
                quoteText,
                triple,
                linkNode != null,
                quoteNode != null);
    }

    /// Detects an active `@handle` tag or `@handle: query` statement search immediately before `caretOffset`.
    public static MentionTrigger detectMentionTrigger(ParseResult parseResult, String source, int caretOffset) {
        if (source == null || source.isEmpty() || caretOffset <= 0 || caretOffset > source.length()) {
            return null;
        }
        if (isSuppressedContext(parseResult, caretOffset)) {
            return null;
        }
        int lineStart = caretOffset;
        while (lineStart > 0) {
            final char c = source.charAt(lineStart - 1);
            if (c == '\n' || c == '\r') {
                break;
            }
            lineStart--;
        }
        int atPos = -1;
        for (int i = caretOffset - 1; i >= lineStart; i--) {
            if (source.charAt(i) == '@') {
                atPos = i;
                break;
            }
        }
        if (atPos < 0) {
            return null;
        }
        if (WtiParserContextHelper.isEscapedByBackslashes(source, atPos)) {
            return null;
        }
        if (atPos > 0 && Character.isLetterOrDigit(source.charAt(atPos - 1))) {
            return null;
        }
        final String tail = source.substring(atPos + 1, caretOffset);
        final int colonIdx = tail.indexOf(':');
        if (colonIdx < 0) {
            for (int i = 0; i < tail.length(); i++) {
                final char ch = tail.charAt(i);
                if (i == 0 ? !isIdentStart(ch) : !isIdentPart(ch)) {
                    return null;
                }
            }
            return new MentionTrigger(
                    MentionTrigger.Kind.PERSON_PICK,
                    atPos,
                    caretOffset,
                    tail,
                    "");
        }
        final String handle = tail.substring(0, colonIdx);
        if (handle.isEmpty() || !isValidIdent(handle)) {
            return null;
        }
        final String afterColon = tail.substring(colonIdx + 1);
        for (int i = 0; i < afterColon.length(); i++) {
            final char ch = afterColon.charAt(i);
            if (ch == '"' || ch == '[' || ch == ']' || ch == '{' || ch == '}') {
                return null;
            }
        }
        final String query = afterColon.replaceFirst("^\\s+", "");
        return new MentionTrigger(
                MentionTrigger.Kind.STATEMENT_SEARCH,
                atPos,
                caretOffset,
                handle,
                query);
    }

    private static boolean isSuppressedContext(ParseResult parseResult, int caretOffset) {
        if (parseResult == null || parseResult.source().isEmpty()) {
            return false;
        }
        final int probe = Math.max(0, Math.min(caretOffset - 1, parseResult.source().length() - 1));
        final List<SyntaxNode> ancestors = parseResult.root().ancestorsAtOrEnd(probe);
        for (int i = 0; i < ancestors.size(); i++) {
            final SyntaxNode n = ancestors.get(i);
            final SyntaxKind k = n.kind();
            if (k == SyntaxKind.CODE || k == SyntaxKind.CODE_BLOCK
                    || k == SyntaxKind.QUOTE || k == SyntaxKind.LINK_TARGET) {
                return true;
            }
            if (k == SyntaxKind.LINK && n.firstChildToken(SyntaxKind.URL) != null) {
                return true;
            }
        }
        return false;
    }

    /// Formats a citation in native r2 `REFERENCE` syntax with safe escaping.
    public static String formatCitation(
            String authorHandle,
            String sourceLabel,
            String target,
            String quoteText,
            boolean insideEmbedBody) {
        final String cleanAuthor = WtiCitationStatement.normalizeHandle(authorHandle);
        final String safeAuthor = cleanAuthor.isEmpty() ? "author" : cleanAuthor;
        String cleanLabel = sourceLabel == null ? "source" : sourceLabel;
        cleanLabel = cleanLabel.replace("[", "").replace("]", "")
                .replace("\r", " ").replace("\n", " ").trim();
        if (cleanLabel.isEmpty()) {
            cleanLabel = "source";
        }
        String safeTarget = target == null ? "" : target;
        safeTarget = safeTarget.replace(")", "").replace("\r", "").replace("\n", "").trim();
        final String nonEmptyQuote = (quoteText == null || quoteText.isEmpty()) ? " " : quoteText;
        final boolean multiline = nonEmptyQuote.indexOf('\n') >= 0 || nonEmptyQuote.indexOf('\r') >= 0;
        final String quoted = multiline
                ? formatTripleQuote(nonEmptyQuote, insideEmbedBody)
                : formatSingleQuote(nonEmptyQuote, insideEmbedBody);
        return "@" + safeAuthor + ": [" + cleanLabel + "](" + safeTarget + ") " + quoted;
    }

    private static String formatSingleQuote(String text, boolean insideEmbedBody) {
        final StringBuilder sb = new StringBuilder(text.length() + 4);
        sb.append('"');
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\') {
                sb.append("\\\\");
            } else if (c == '"') {
                sb.append("\\\"");
            } else if (insideEmbedBody && c == '}') {
                sb.append("\\}");
            } else {
                sb.append(c);
            }
        }
        sb.append('"');
        return sb.toString();
    }

    private static String formatTripleQuote(String text, boolean insideEmbedBody) {
        final StringBuilder sb = new StringBuilder(text.length() + 8);
        sb.append("\"\"\"");
        int i = 0;
        final int n = text.length();
        while (i < n) {
            if (text.startsWith("\"\"\"", i)) {
                sb.append("\\\"\\\"\\\"");
                i += 3;
                continue;
            }
            final char c = text.charAt(i);
            if (insideEmbedBody && c == '\\') {
                int runEnd = i;
                while (runEnd < n && text.charAt(runEnd) == '\\') {
                    runEnd++;
                }
                if (runEnd < n && text.charAt(runEnd) == '}') {
                    for (int k = i; k < runEnd; k++) {
                        sb.append("\\\\");
                    }
                    sb.append("\\}");
                    i = runEnd + 1;
                    continue;
                }
                sb.append(text, i, runEnd);
                i = runEnd;
                continue;
            }
            if (insideEmbedBody && c == '}') {
                sb.append("\\}");
                i++;
                continue;
            }
            sb.append(c);
            i++;
        }
        sb.append("\"\"\"");
        return sb.toString();
    }

    private static boolean isIdentStart(char c) {
        return Character.isLetter(c) || c == '_';
    }

    private static boolean isIdentPart(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.';
    }

    private static boolean isValidIdent(String s) {
        if (s == null || s.isEmpty() || !isIdentStart(s.charAt(0))) {
            return false;
        }
        for (int i = 1; i < s.length(); i++) {
            if (!isIdentPart(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
