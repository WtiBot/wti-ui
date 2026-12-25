package de.mocra.cy.lang.parse;

import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.GreenElement;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;
import de.mocra.cy.lang.syntax.TextSpan;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/// Resolves every format run in a document into opening marks, closing marks and
/// literal text, and records the resulting {@link FormatSpan}s.
///
/// The rules (see {@code lang/SYNTAX.md}, "Formatting"):
/// - A run can open when the character after it is not whitespace and the character
///   before it is whitespace, the start of the text, or one of {@code . " ` @ # ( ) [ ] &#123; &#125; < > / \}.
///   {@code =} (center) can only open at the start of a row.
/// - A run can close when the character before it is not whitespace and the character
///   after it is whitespace, the end of the text, or one of {@code . , ; : ! ? ' " ) ] &#125;}.
/// - A run closes when it can and every one of its characters matches an open mark of
///   the same character in this section (innermost first); otherwise it opens if it can;
///   otherwise it is literal text and stays in the text.
/// - A format scope is one section. A mark still open when its section ends stays in
///   effect to the section's end, with a {@link Diagnostic.Code#FORMAT_NOT_CLOSED} warning.
/// - Embed bodies are sections of their own; labels, links, code and quotes hold no formats.
///
/// Alignment is different: {@code /center}, {@code /left}, {@code /right} and
/// {@code /justify} set the alignment of everything after them in the document, across
/// sections and embed bodies, until the next alignment command (as the old parser did).
///
/// Results are kept per top-level section, relative to its start, and keyed by its green
/// node; after an incremental re-parse, sections that were reused keep their results.
public final class FormatIndex {

    public enum Role { OPEN, CLOSE, LITERAL }

    /** Formats of one top-level child, with offsets relative to its start. */
    static final class Part {
        final Map<Integer, Role> roles = new HashMap<>();
        final List<FormatSpan> spans = new ArrayList<>();
        final List<Diagnostic> diagnostics = new ArrayList<>();
        /** {offset, FormatKind ordinal} of alignment commands. */
        final List<int[]> alignments = new ArrayList<>();
        /** Every section in this part, nested ones included. */
        final List<TextSpan> sections = new ArrayList<>();
        /** Span boundary events for {@link FormatCursor}, built on first use. */
        private int[] events;

        /// Where each span starts and stops counting, sorted by relative offset: triples of
        /// {offset, span index, +1 or -1}. Keep the span's owning section so that
        /// {@link FormatCursor} can mask outer marks while inside an embed.
        int[] events() {
            int[] e = events;
            if (e == null) {
                final List<int[]> list = new ArrayList<>();
                for (int i = 0; i < spans.size(); i++) {
                    final FormatSpan span = spans.get(i);
                    final TextSpan content = span.content();
                    final int lo = Math.max(content.start(), span.section().start());
                    final int hi = Math.min(content.end(), span.section().end());
                    if (lo < hi) {
                        list.add(new int[]{lo, i, 1});
                        list.add(new int[]{hi, i, -1});
                    }
                }
                list.sort((a, b) -> Integer.compare(a[0], b[0]));
                e = new int[list.size() * 3];
                for (int i = 0; i < list.size(); i++) {
                    System.arraycopy(list.get(i), 0, e, i * 3, 3);
                }
                events = e;
            }
            return e;
        }
    }

    private final GreenElement[] greens;
    private final Part[] parts;
    private final int[] starts;
    private final List<int[]> alignments = new ArrayList<>();
    private List<FormatSpan> allSpans;

    private FormatIndex(GreenElement[] greens, Part[] parts, int[] starts) {
        this.greens = greens;
        this.parts = parts;
        this.starts = starts;
        for (int i = 0; i < parts.length; i++) {
            for (int[] a : parts[i].alignments) {
                alignments.add(new int[]{a[0] + starts[i], a[1]});
            }
        }
    }

    static FormatIndex build(String source, SyntaxNode root, FormatIndex previous) {
        final Map<GreenElement, Part> reuse = new IdentityHashMap<>();
        if (previous != null) {
            for (int i = 0; i < previous.greens.length; i++) {
                reuse.put(previous.greens[i], previous.parts[i]);
            }
        }
        final List<SyntaxElement> kids = root.children();
        final GreenElement[] greens = new GreenElement[kids.size()];
        final Part[] parts = new Part[kids.size()];
        final int[] starts = new int[kids.size()];
        for (int i = 0; i < kids.size(); i++) {
            final SyntaxElement child = kids.get(i);
            greens[i] = child.green();
            starts[i] = child.offset();
            Part part = reuse.get(child.green());
            if (part == null) {
                part = new Part();
                if (child instanceof SyntaxNode) {
                    new Resolver(source, child.offset(), part).visit((SyntaxNode) child);
                    // A parent can have marks both before and after an embedded body.
                    // Order the completed part once, after all descendants contributed.
                    part.spans.sort((a, b) -> Integer.compare(a.openOffset(), b.openOffset()));
                }
            }
            parts[i] = part;
        }
        return new FormatIndex(greens, parts, starts);
    }

    int partAt(int offset) {
        int i = Arrays.binarySearch(starts, offset);
        if (i < 0) {
            i = -i - 2;
        }
        return Math.max(0, Math.min(i, parts.length - 1));
    }

    /// A cursor that walks the document forward and answers {@link #formatsAt} and
    /// {@link #roleAt} in amortized constant time per step; see {@link FormatCursor}.
    public FormatCursor cursor() {
        return new FormatCursor(this);
    }

    Part[] parts() {
        return parts;
    }

    int[] starts() {
        return starts;
    }

    /** {absolute offset, FormatKind ordinal} of every alignment command, in document order. */
    List<int[]> alignments() {
        return alignments;
    }

    /** Role of the format run token starting at {@code offset}, or null when there is none. */
    public Role roleAt(int offset) {
        if (parts.length == 0) {
            return null;
        }
        final int i = partAt(offset);
        return parts[i].roles.get(offset - starts[i]);
    }

    public Role role(SyntaxToken formatRun) {
        return roleAt(formatRun.offset());
    }

    public List<FormatSpan> spans() {
        if (allSpans == null) {
            final List<FormatSpan> out = new ArrayList<>();
            for (int i = 0; i < parts.length; i++) {
                for (FormatSpan s : parts[i].spans) {
                    out.add(s.shift(starts[i]));
                }
            }
            allSpans = Collections.unmodifiableList(out);
        }
        return allSpans;
    }

    List<Diagnostic> diagnostics() {
        final List<Diagnostic> out = new ArrayList<>();
        for (int i = 0; i < parts.length; i++) {
            for (Diagnostic d : parts[i].diagnostics) {
                out.add(new Diagnostic(d.code(), new TextSpan(d.span().start() + starts[i], d.span().end() + starts[i])));
            }
        }
        return out;
    }

    /** How many marks of each kind are in effect at {@code offset} (empty map for none). */
    public Map<FormatKind, Integer> formatsAt(int offset) {
        final Map<FormatKind, Integer> out = new EnumMap<>(FormatKind.class);
        FormatKind align = null;
        for (int[] a : alignments) {
            if (a[0] > offset) {
                break;
            }
            align = FormatKind.values()[a[1]];
        }
        if (align != null) {
            out.put(align, 1);
        }
        if (parts.length == 0) {
            return out;
        }
        final int i = partAt(offset);
        final int rel = offset - starts[i];
        // Formats belong to the innermost section holding the offset: an embed body's
        // text doesn't take the formats of the section around the embed.
        TextSpan innermost = null;
        for (TextSpan section : parts[i].sections) {
            if (section.contains(rel) && (innermost == null || section.start() > innermost.start()
                || (section.start() == innermost.start() && section.length() < innermost.length()))) {
                innermost = section;
            }
        }
        for (FormatSpan span : parts[i].spans) {
            if (span.content().contains(rel) && span.section().equals(innermost)) {
                out.merge(span.kind(), 1, Integer::sum);
            }
        }
        return out;
    }

    /// Resolves one top-level child; offsets are stored relative to {@code base}.
    private static final class Resolver {
        private final String s;
        private final int base;
        private final Part part;

        Resolver(String source, int base, Part part) {
            this.s = source;
            this.base = base;
            this.part = part;
        }

        void visit(SyntaxNode node) {
            if (node.kind() == SyntaxKind.SECTION) {
                resolveSection(node);
            } else if (node.kind() == SyntaxKind.COMMAND) {
                final SyntaxToken name = node.firstChildToken(SyntaxKind.COMMAND_NAME);
                final FormatKind align = name == null ? null : alignment(name.text());
                if (align != null) {
                    part.alignments.add(new int[]{node.offset() - base, align.ordinal()});
                }
            }
            for (SyntaxNode child : node.childNodes()) {
                visit(child);
            }
        }

        private void resolveSection(SyntaxNode section) {
            final List<SyntaxToken> runs = new ArrayList<>();
            collectRuns(section, runs);
            final TextSpan sectionSpan = new TextSpan(section.offset() - base, section.endOffset() - base);
            part.sections.add(sectionSpan);
            final List<Open> stack = new ArrayList<>();
            for (SyntaxToken run : runs) {
                final int start = run.offset();
                final int end = run.endOffset();
                final char before = start == 0 ? '\n' : s.charAt(start - 1);
                final char after = end >= s.length() ? '\n' : s.charAt(end);
                final String text = run.text();
                final boolean rowStart = isRowStart(run);
                final boolean canOpen = !isSpace(after) && end < s.length()
                    && (isSpace(before) || rowStart || opensAfter(before))
                    && (text.indexOf('=') < 0 || rowStart);
                final boolean canClose = !isSpace(before) && !rowStart
                    && (isSpace(after) || end >= s.length() || closesBefore(after));
                if (canClose && closesAll(stack, text)) {
                    for (int i = 0; i < text.length(); i++) {
                        final Open o = removeInnermost(stack, text.charAt(i));
                        part.spans.add(new FormatSpan(FormatKind.of(o.mark), o.offset - base, start + i - base,
                            start + i - base, sectionSpan));
                    }
                    part.roles.put(start - base, Role.CLOSE);
                } else if (canOpen) {
                    for (int i = 0; i < text.length(); i++) {
                        stack.add(new Open(text.charAt(i), start + i));
                    }
                    part.roles.put(start - base, Role.OPEN);
                } else {
                    part.roles.put(start - base, Role.LITERAL);
                }
            }
            if (!stack.isEmpty()) {
                final int sectionEnd = contentEnd(section) - base;
                for (Open o : stack) {
                    part.spans.add(new FormatSpan(FormatKind.of(o.mark), o.offset - base, -1, sectionEnd, sectionSpan));
                    part.diagnostics.add(new Diagnostic(Diagnostic.Code.FORMAT_NOT_CLOSED,
                        new TextSpan(o.offset - base, o.offset - base + 1)));
                }
            }
        }
    }

    private static final class Open {
        final char mark;
        final int offset;

        Open(char mark, int offset) {
            this.mark = mark;
            this.offset = offset;
        }
    }

    /** Format runs of this section, not those inside nested embed bodies. */
    private static void collectRuns(SyntaxNode node, List<SyntaxToken> out) {
        for (SyntaxElement e : node.children()) {
            if (e instanceof SyntaxToken) {
                if (e.kind() == SyntaxKind.FORMAT_RUN) {
                    out.add((SyntaxToken) e);
                }
            } else if (e.kind() != SyntaxKind.EMBED_BODY) {
                collectRuns((SyntaxNode) e, out);
            }
        }
    }

    private static boolean closesAll(List<Open> stack, String run) {
        final List<Open> copy = new ArrayList<>(stack);
        for (int i = 0; i < run.length(); i++) {
            if (removeInnermost(copy, run.charAt(i)) == null) {
                return false;
            }
        }
        return true;
    }

    private static Open removeInnermost(List<Open> stack, char mark) {
        for (int i = stack.size() - 1; i >= 0; i--) {
            if (stack.get(i).mark == mark) {
                return stack.remove(i);
            }
        }
        return null;
    }

    /** True when the run is the first thing on its row, after indentation and bullet. */
    private static boolean isRowStart(SyntaxToken run) {
        final SyntaxNode text = run.parent();
        if (text == null || text.kind() != SyntaxKind.TEXT || run.indexInParent() != 0) {
            return false;
        }
        final SyntaxNode row = text.parent();
        if (row == null || row.kind() != SyntaxKind.ROW) {
            return false;
        }
        for (SyntaxElement e : row.children()) {
            if (e.indexInParent() >= text.indexInParent()) {
                break;
            }
            if (e.kind() != SyntaxKind.WS && e.kind() != SyntaxKind.BULLET) {
                return false;
            }
        }
        return true;
    }

    private static int contentEnd(SyntaxNode section) {
        final List<SyntaxToken> tokens = section.tokens();
        int end = section.endOffset();
        for (int i = tokens.size() - 1; i >= 0; i--) {
            final SyntaxKind k = tokens.get(i).kind();
            if (k != SyntaxKind.NEWLINE && k != SyntaxKind.WS) {
                break;
            }
            end = tokens.get(i).offset();
        }
        return end;
    }

    private static FormatKind alignment(String command) {
        switch (command) {
            case "center":
                return FormatKind.CENTER;
            case "left":
                return FormatKind.LEFT;
            case "right":
                return FormatKind.RIGHT;
            case "justify":
                return FormatKind.JUSTIFY;
            default:
                return null;
        }
    }

    private static boolean isSpace(char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    private static boolean opensAfter(char c) {
        return ".\"`@#()[]{}<>/\\".indexOf(c) >= 0;
    }

    private static boolean closesBefore(char c) {
        return ".,;:!?'\")]}".indexOf(c) >= 0;
    }
}
