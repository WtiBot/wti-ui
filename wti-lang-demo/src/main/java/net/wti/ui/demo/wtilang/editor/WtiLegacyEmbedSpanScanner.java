package net.wti.ui.demo.wtilang.editor;

import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocInline;
import net.wti.ui.components.wti.doc.WtiDocPath;
import net.wti.ui.components.wti.doc.WtiDocRow;
import net.wti.ui.components.wti.doc.WtiDocSection;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/// Character-by-character embed-span scanner for the pinned legacy `Wti.jjt` dialect.
///
/// Maps every {@link WtiDocEmbed} in a parsed {@link WtiDoc} 1:1 to exact UTF-16 `outerSpan`
/// and `bodySpan` offsets without ever searching for body text. Respects legacy lexer rules for
/// backtick code spans, single/empty/triple quotes, `/command .../` spans, external links,
/// standalone `[link]`/`[label](id)` spans, `\`+`}` escapes, arrow quirks (including
/// whitespace before `->` and `+>`/`<+`), label-splitting quirks (`\]`/`\)`), empty embeds,
/// and arbitrarily nested embeds.
///
/// Fails closed with {@link WtiRegionLookupResult.Status#STALE_REVISION},
/// {@link WtiRegionLookupResult.Status#UNMAPPED}, or
/// {@link WtiRegionLookupResult.Status#AMBIGUOUS} on any null/empty input, revision mismatch,
/// unclosed delimiter, stray `}`, surrogate-pair split, or AST/source mismatch.
public final class WtiLegacyEmbedSpanScanner implements WtiRegionLocator {

    /// Locates every editable embed body in `document` against exact verbatim `sourceText`.
    ///
    /// @param documentId logical document identifier used as the {@link WtiDocPath} key
    /// @param revision   exact revision string expected to equal `document.getRevision()`
    /// @param sourceText exact verbatim source text
    /// @param document   parsed document for `revision`
    /// @return typed lookup result containing regions in document/AST pre-order on success
    @Override
    public WtiRegionLookupResult locate(
            String documentId,
            String revision,
            String sourceText,
            WtiDoc document) {
        if (documentId == null || documentId.isEmpty()) {
            return WtiRegionLookupResult.unmapped("documentId must not be null or empty");
        }
        if (revision == null) {
            return WtiRegionLookupResult.unmapped("revision must not be null");
        }
        if (sourceText == null) {
            return WtiRegionLookupResult.unmapped("sourceText must not be null");
        }
        if (document == null) {
            return WtiRegionLookupResult.unmapped("document must not be null");
        }
        if (!revision.equals(document.getRevision())) {
            return WtiRegionLookupResult.staleRevision(
                    "Expected revision '" + revision + "' but document is at '" + document.getRevision() + "'");
        }

        final ScanOutcome scanOutcome = scan(sourceText);
        if (scanOutcome.error != null) {
            return WtiRegionLookupResult.unmapped(scanOutcome.error);
        }

        final EmbedPathTree pathTree = new EmbedPathTree(document);
        final List<WtiDocEmbed> rootEmbeds = pathTree.childEmbeds(document);
        final List<WtiEditableRegion> regions = new ArrayList<WtiEditableRegion>();
        final WtiRegionLookupResult mismatch = mapLevel(
                documentId,
                revision,
                sourceText,
                document,
                pathTree,
                "root",
                scanOutcome.roots,
                rootEmbeds,
                regions);
        if (mismatch != null) {
            return mismatch;
        }
        return WtiRegionLookupResult.resolved(regions);
    }

    /// Walks `source` once in legacy `Wti.jjt` lexical order, building the nested embed tree.
    private static ScanOutcome scan(String source) {
        final int length = source.length();
        final Deque<ScannedEmbed> stack = new ArrayDeque<ScannedEmbed>();
        final List<ScannedEmbed> roots = new ArrayList<ScannedEmbed>();
        int index = 0;

        while (index < length) {
            final char current = source.charAt(index);
            if (current == '`') {
                final int codeEnd = skipCodeSpan(source, index);
                if (codeEnd < 0) {
                    return ScanOutcome.error("Unclosed backtick code span starting at offset " + index);
                }
                index = codeEnd;
                continue;
            }
            if (current == '"') {
                final int quoteEnd = skipQuotedSpan(source, index);
                if (quoteEnd < 0) {
                    return ScanOutcome.error("Unclosed quoted span starting at offset " + index);
                }
                index = quoteEnd;
                continue;
            }
            if (current == '/' && index + 1 < length && isIdStart(source.charAt(index + 1))) {
                index = skipCommandSpan(source, index);
                continue;
            }
            if (current >= 'a' && current <= 'z'
                    && (index == 0 || !isIdPart(source.charAt(index - 1)))) {
                final int externalLinkEnd = matchExternalLinkEnd(source, index);
                if (externalLinkEnd >= 0) {
                    index = externalLinkEnd;
                    continue;
                }
            }
            if (current == '\\') {
                if (index + 1 < length) {
                    final char escaped = source.charAt(index + 1);
                    // In Wti.jjt, PHRASE absorbs `\}` so it does not close an embed body, while
                    // `\\` leaves a following `}` free to terminate the block via ID/END_BLOCK_BODY.
                    // `\` does NOT escape `(`, `[`, `"`, `` ` ``, or `/` in DEFAULT mode.
                    if (escaped == '}' || escaped == '\\') {
                        index += 2;
                        continue;
                    }
                }
                index++;
                continue;
            }
            if (current == '[') {
                final int linkEnd = matchDelimitedLabelEnd(source, index, '[', ']');
                if (linkEnd >= 0) {
                    final int openBraceIndex = matchArrowOpenBrace(source, linkEnd);
                    if (openBraceIndex >= 0) {
                        final ScannedEmbed embed = createScannedEmbed(source, index, openBraceIndex, false);
                        if (embed == null) {
                            return ScanOutcome.error("Could not parse separate embed header at offset " + index);
                        }
                        attachEmbed(stack, roots, embed);
                        index = openBraceIndex + 1;
                        continue;
                    }
                    final int noteEnd = matchDelimitedLabelEnd(source, linkEnd, '(', ')');
                    index = noteEnd >= 0 ? noteEnd : linkEnd;
                    continue;
                }
                index++;
                continue;
            }
            if (current == '(') {
                final int noteEnd = matchDelimitedLabelEnd(source, index, '(', ')');
                if (noteEnd >= 0) {
                    final int openBraceIndex = matchArrowOpenBrace(source, noteEnd);
                    if (openBraceIndex >= 0) {
                        final ScannedEmbed embed = createScannedEmbed(source, index, openBraceIndex, true);
                        if (embed == null) {
                            return ScanOutcome.error("Could not parse inline embed header at offset " + index);
                        }
                        attachEmbed(stack, roots, embed);
                        index = openBraceIndex + 1;
                        continue;
                    }
                }
                // `#NOTE` is private in Wti.jjt and is not a standalone token outside LINK_FULL
                // or NOTE_LINK, so advance by one char to allow inner commands or embeds.
                index++;
                continue;
            }
            if (current == '}') {
                if (stack.isEmpty()) {
                    return ScanOutcome.error("Unmatched '}' at offset " + index);
                }
                final ScannedEmbed closed = stack.pop();
                closed.bodyEnd = index;
                closed.outerEnd = index + 1;
                index++;
                continue;
            }
            index++;
        }

        if (!stack.isEmpty()) {
            final ScannedEmbed unclosed = stack.peek();
            return ScanOutcome.error(
                    "Unclosed embed '" + unclosed.label + "' opened at offset " + unclosed.outerStart);
        }
        return ScanOutcome.ok(roots);
    }

    private static void attachEmbed(
            Deque<ScannedEmbed> stack,
            List<ScannedEmbed> roots,
            ScannedEmbed embed) {
        if (stack.isEmpty()) {
            roots.add(embed);
        } else {
            stack.peek().children.add(embed);
        }
        stack.push(embed);
    }

    /// Replicates `Wti.jjt`'s `NestedAst` label/small extraction exactly, including the
    /// whitespace-before-arrow and unescaped-split (`\]` / `\)`) quirks.
    private static ScannedEmbed createScannedEmbed(
            String source,
            int outerStart,
            int openBraceIndex,
            boolean inline) {
        final String header = source.substring(outerStart, openBraceIndex + 1).trim();
        if (header.length() < 2) {
            return null;
        }
        final String delimiterRegex = inline ? "[\\)]" : "[\\]]";
        final String[] parts = header.substring(1).split(delimiterRegex);
        if (parts.length < 2) {
            return null;
        }
        final String label = parts[0];
        final boolean small = !parts[1].startsWith("->");
        return new ScannedEmbed(outerStart, openBraceIndex + 1, label, inline, small);
    }

    /// Recursively verifies 1:1 structural parity between scanned embeds and `WtiDocEmbed` nodes.
    private static WtiRegionLookupResult mapLevel(
            String documentId,
            String revision,
            String sourceText,
            WtiDoc document,
            EmbedPathTree pathTree,
            String scope,
            List<ScannedEmbed> scannedEmbeds,
            List<WtiDocEmbed> astEmbeds,
            List<WtiEditableRegion> outRegions) {
        if (scannedEmbeds.size() != astEmbeds.size()) {
            return WtiRegionLookupResult.ambiguous(
                    "Embed count mismatch at " + scope
                            + ": scanned " + scannedEmbeds.size()
                            + ", document has " + astEmbeds.size());
        }

        for (int i = 0; i < scannedEmbeds.size(); i++) {
            final ScannedEmbed scanned = scannedEmbeds.get(i);
            final WtiDocEmbed astEmbed = astEmbeds.get(i);

            if (scanned.inline != astEmbed.isInline()) {
                return WtiRegionLookupResult.ambiguous(
                        "Inline flag mismatch at " + astEmbed.getAddress()
                                + ": scanned inline=" + scanned.inline
                                + ", document inline=" + astEmbed.isInline());
            }
            if (scanned.small != astEmbed.isSmall()) {
                return WtiRegionLookupResult.ambiguous(
                        "Small flag mismatch at " + astEmbed.getAddress()
                                + ": scanned small=" + scanned.small
                                + ", document small=" + astEmbed.isSmall());
            }
            if (!scanned.label.equals(astEmbed.getLabel())) {
                return WtiRegionLookupResult.ambiguous(
                        "Embed label mismatch at " + astEmbed.getAddress()
                                + ": scanned '" + scanned.label
                                + "', document '" + astEmbed.getLabel() + "'");
            }

            final WtiRegionLookupResult spanError = verifyDelimiters(sourceText, scanned, astEmbed.getAddress());
            if (spanError != null) {
                return spanError;
            }

            final WtiSourceSpan outerSpan;
            final WtiSourceSpan bodySpan;
            final String bodyText;
            try {
                outerSpan = new WtiSourceSpan(scanned.outerStart, scanned.outerEnd);
                bodySpan = new WtiSourceSpan(scanned.bodyStart, scanned.bodyEnd);
                outerSpan.validateAgainst(sourceText);
                bodySpan.validateAgainst(sourceText);
                bodyText = bodySpan.extract(sourceText);
            } catch (IllegalArgumentException e) {
                return WtiRegionLookupResult.unmapped(
                        "Invalid span at " + astEmbed.getAddress() + ": " + e.getMessage());
            }

            if (bodySpan.getLength() == 0 && !astEmbed.getBody().isEmpty()) {
                return WtiRegionLookupResult.ambiguous(
                        "Empty body span conflicts with non-empty AST body at " + astEmbed.getAddress());
            }

            final WtiDocPath docPath;
            try {
                docPath = WtiDocPath.of(documentId, document, astEmbed, pathTree);
            } catch (IllegalArgumentException e) {
                return WtiRegionLookupResult.unmapped(
                        "Cannot build WtiDocPath at " + astEmbed.getAddress() + ": " + e.getMessage());
            }
            if (docPath == null) {
                return WtiRegionLookupResult.unmapped(
                        "Embed at " + astEmbed.getAddress() + " is missing from WtiDocPath tree");
            }

            outRegions.add(new WtiEditableRegion(
                    documentId,
                    revision,
                    astEmbed.getAddress(),
                    docPath,
                    astEmbed.getLabel(),
                    scanned.inline,
                    scanned.small,
                    outerSpan,
                    bodySpan,
                    bodyText));

            final List<WtiDocEmbed> childAstEmbeds = pathTree.childEmbeds(astEmbed);
            final WtiRegionLookupResult childError = mapLevel(
                    documentId,
                    revision,
                    sourceText,
                    document,
                    pathTree,
                    astEmbed.getAddress(),
                    scanned.children,
                    childAstEmbeds,
                    outRegions);
            if (childError != null) {
                return childError;
            }
        }
        return null;
    }

    private static WtiRegionLookupResult verifyDelimiters(
            String sourceText,
            ScannedEmbed scanned,
            String address) {
        final int length = sourceText.length();
        final char expectedOpen = scanned.inline ? '(' : '[';
        if (scanned.outerStart < 0 || scanned.outerStart >= length
                || sourceText.charAt(scanned.outerStart) != expectedOpen) {
            return WtiRegionLookupResult.unmapped(
                    "Opening delimiter mismatch at " + address);
        }
        if (scanned.bodyStart <= 0 || scanned.bodyStart > length
                || sourceText.charAt(scanned.bodyStart - 1) != '{') {
            return WtiRegionLookupResult.unmapped(
                    "Missing '{' immediately before bodyStart at " + address);
        }
        if (scanned.bodyEnd < scanned.bodyStart || scanned.bodyEnd >= length
                || sourceText.charAt(scanned.bodyEnd) != '}') {
            return WtiRegionLookupResult.unmapped(
                    "Missing '}' at bodyEnd at " + address);
        }
        if (scanned.outerEnd != scanned.bodyEnd + 1) {
            return WtiRegionLookupResult.unmapped(
                    "Outer span does not end immediately after '}' at " + address);
        }
        return null;
    }

    /// Skips a single-backtick `<CODE>` span per `Wti.jjt`, returning `-1` when unclosed.
    private static int skipCodeSpan(String source, int start) {
        final int length = source.length();
        int index = start + 1;
        while (index < length) {
            final char current = source.charAt(index);
            if (current == '`') {
                return index + 1;
            }
            if (current == '\\' && index + 1 < length && source.charAt(index + 1) == '`') {
                index += 2;
                continue;
            }
            if (current == '\r' || current == '\n') {
                index = consumeOneNewline(source, index);
                index = skipHorizontalWhitespace(source, index);
                if (index >= length) {
                    return -1;
                }
                final char after = source.charAt(index);
                if (after == '\r' || after == '\n') {
                    // A blank line terminates an unclosed code span in Wti.jjt.
                    return -1;
                }
                continue;
            }
            index++;
        }
        return -1;
    }

    /// Skips `EMPTY_QUOTES`, `QUOTED`, or `TRIPLE_QUOTES` per `Wti.jjt`, returning `-1` when unclosed.
    private static int skipQuotedSpan(String source, int start) {
        final int length = source.length();
        if (start + 2 < length
                && source.charAt(start + 1) == '"'
                && source.charAt(start + 2) == '"') {
            int index = start + 3;
            while (index < length) {
                if (index + 2 < length
                        && source.charAt(index) == '"'
                        && source.charAt(index + 1) == '"'
                        && source.charAt(index + 2) == '"') {
                    return index + 3;
                }
                index++;
            }
            return -1;
        }

        if (start + 1 < length && source.charAt(start + 1) == '"') {
            // EMPTY_QUOTES in Wti.jjt requires a trailing non-quote character.
            return start + 2 < length ? start + 2 : -1;
        }

        int index = start + 1;
        while (index < length) {
            final char current = source.charAt(index);
            if (current == '"') {
                return index + 1;
            }
            if (current == '\\' && index + 1 < length && source.charAt(index + 1) == '"') {
                index += 2;
                continue;
            }
            if (current == '\r' || current == '\n') {
                index = consumeOneNewline(source, index);
                index = skipHorizontalWhitespace(source, index);
                if (index >= length) {
                    return -1;
                }
                final char after = source.charAt(index);
                if (after == '\r' || after == '\n' || after == '"') {
                    // QUOTED cannot span a blank line or close on a floating quote after newline.
                    return -1;
                }
                continue;
            }
            index++;
        }
        return -1;
    }

    /// Skips `<START_COMMAND>` and its `<CommandCollectMode>` body up to `/`, newline, or EOF.
    private static int skipCommandSpan(String source, int start) {
        final int length = source.length();
        int index = start + 2;
        while (index < length && isIdPart(source.charAt(index))) {
            index++;
        }
        while (index < length) {
            final char current = source.charAt(index);
            if (current == '/') {
                index++;
                if (index < length && (source.charAt(index) == '\r' || source.charAt(index) == '\n')) {
                    index = consumeOneNewline(source, index);
                }
                return index;
            }
            if (current == '\r' || current == '\n') {
                return consumeOneNewline(source, index);
            }
            index++;
        }
        return length;
    }

    /// Matches `<EXTERNAL_LINK>`: `[a-z]+://[^\s]+`, returning end index or `-1`.
    private static int matchExternalLinkEnd(String source, int start) {
        final int length = source.length();
        int index = start;
        while (index < length) {
            final char current = source.charAt(index);
            if (current >= 'a' && current <= 'z') {
                index++;
            } else {
                break;
            }
        }
        if (index == start || index + 3 >= length) {
            return -1;
        }
        if (source.charAt(index) != ':'
                || source.charAt(index + 1) != '/'
                || source.charAt(index + 2) != '/') {
            return -1;
        }
        index += 3;
        final int afterScheme = index;
        while (index < length) {
            final char current = source.charAt(index);
            if (current == ' ' || current == '\t' || current == '\r' || current == '\n') {
                break;
            }
            index++;
        }
        return index > afterScheme ? index : -1;
    }

    /// Matches a non-empty `<LINK>` (`[...]`) or `#NOTE` (`(...)`) label per `Wti.jjt`.
    private static int matchDelimitedLabelEnd(String source, int start, char open, char close) {
        final int length = source.length();
        if (start >= length || source.charAt(start) != open) {
            return -1;
        }
        int index = start + 1;
        boolean hasContent = false;
        while (index < length) {
            final char current = source.charAt(index);
            if (current == close) {
                return hasContent ? index + 1 : -1;
            }
            if (current == open) {
                return -1;
            }
            if (current == '\\' && index + 1 < length) {
                final char next = source.charAt(index + 1);
                if (next == open || next == close) {
                    index += 2;
                    hasContent = true;
                    continue;
                }
            }
            if (current == '\r' || current == '\n') {
                index = consumeOneNewline(source, index);
                index = skipHorizontalWhitespace(source, index);
                if (index >= length) {
                    return -1;
                }
                final char after = source.charAt(index);
                if (after == open || after == close || after == '\r' || after == '\n') {
                    return -1;
                }
                index++;
                hasContent = true;
                continue;
            }
            index++;
            hasContent = true;
        }
        return -1;
    }

    /// Matches `<ARROW><LBRACE>` immediately after a link/note label, returning `{` index or `-1`.
    private static int matchArrowOpenBrace(String source, int start) {
        final int length = source.length();
        int index = skipHorizontalWhitespace(source, start);
        if (index + 2 > length) {
            return -1;
        }
        final char first = source.charAt(index);
        final char second = source.charAt(index + 1);
        final boolean isArrow = (first == '<' && (second == '-' || second == '+'))
                || ((first == '-' || first == '+') && second == '>');
        if (!isArrow) {
            return -1;
        }
        index = skipHorizontalWhitespace(source, index + 2);
        if (index < length && source.charAt(index) == '{') {
            return index;
        }
        return -1;
    }

    private static int consumeOneNewline(String source, int index) {
        final char current = source.charAt(index);
        if (current == '\r' && index + 1 < source.length() && source.charAt(index + 1) == '\n') {
            return index + 2;
        }
        return index + 1;
    }

    private static int skipHorizontalWhitespace(String source, int start) {
        final int length = source.length();
        int index = start;
        while (index < length) {
            final char current = source.charAt(index);
            if (current == ' ' || current == '\t') {
                index++;
            } else {
                break;
            }
        }
        return index;
    }

    private static boolean isIdStart(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '\\';
    }

    private static boolean isIdPart(char c) {
        return isIdStart(c) || c == '.';
    }

    /// Raw embed structure collected during the single source scan.
    private static final class ScannedEmbed {
        private final int outerStart;
        private final int bodyStart;
        private final String label;
        private final boolean inline;
        private final boolean small;
        private final List<ScannedEmbed> children = new ArrayList<ScannedEmbed>();
        private int bodyEnd = -1;
        private int outerEnd = -1;

        private ScannedEmbed(int outerStart, int bodyStart, String label, boolean inline, boolean small) {
            this.outerStart = outerStart;
            this.bodyStart = bodyStart;
            this.label = label;
            this.inline = inline;
            this.small = small;
        }
    }

    /// Internal result of scanning raw source text before AST correlation.
    private static final class ScanOutcome {
        private final List<ScannedEmbed> roots;
        private final String error;

        private ScanOutcome(List<ScannedEmbed> roots, String error) {
            this.roots = roots;
            this.error = error;
        }

        private static ScanOutcome ok(List<ScannedEmbed> roots) {
            return new ScanOutcome(roots, null);
        }

        private static ScanOutcome error(String error) {
            return new ScanOutcome(Collections.<ScannedEmbed>emptyList(), error);
        }
    }

    /// Projects a {@link WtiDoc}'s nested {@link WtiDocEmbed} nodes into {@link WtiDocPath.Tree}
    /// using reference identity so duplicate sibling labels resolve to distinct `~1`/`~2` paths.
    private static final class EmbedPathTree implements WtiDocPath.Tree<Object> {
        private final Map<Object, List<WtiDocEmbed>> childrenByNode =
                new IdentityHashMap<Object, List<WtiDocEmbed>>();

        private EmbedPathTree(WtiDoc document) {
            indexNode(document, document.getSections());
        }

        @Override
        public String label(Object node) {
            if (node instanceof WtiDocEmbed) {
                return ((WtiDocEmbed) node).getLabel();
            }
            return "";
        }

        @Override
        public List<Object> children(Object node) {
            final List<WtiDocEmbed> embeds = childrenByNode.get(node);
            if (embeds == null || embeds.isEmpty()) {
                return Collections.emptyList();
            }
            return new ArrayList<Object>(embeds);
        }

        private List<WtiDocEmbed> childEmbeds(Object node) {
            final List<WtiDocEmbed> embeds = childrenByNode.get(node);
            if (embeds == null) {
                return Collections.emptyList();
            }
            return embeds;
        }

        private void indexNode(Object owner, List<WtiDocSection> sections) {
            final List<WtiDocEmbed> embeds = new ArrayList<WtiDocEmbed>();
            if (sections != null) {
                for (int s = 0; s < sections.size(); s++) {
                    final List<WtiDocRow> rows = sections.get(s).getRows();
                    for (int r = 0; r < rows.size(); r++) {
                        final List<WtiDocInline> items = rows.get(r).getItems();
                        for (int i = 0; i < items.size(); i++) {
                            final WtiDocInline item = items.get(i);
                            if (item instanceof WtiDocEmbed) {
                                final WtiDocEmbed embed = (WtiDocEmbed) item;
                                embeds.add(embed);
                                indexNode(embed, embed.getBody());
                            }
                        }
                    }
                }
            }
            childrenByNode.put(owner, embeds);
        }
    }
}
