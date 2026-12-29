package de.mocra.cy.lang.editor;

import de.mocra.cy.lang.parse.FormatIndex;
import de.mocra.cy.lang.parse.FormatKind;
import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.GreenNode;
import de.mocra.cy.lang.syntax.LineIndex;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/// Highlighting: one entry per meaningful token, never crossing a line, in source order.
/// {@link #encodeLsp()} gives the Language Server Protocol's relative integer encoding
/// (UTF-16 columns) for the legend in {@link #TYPES} and {@link #MODIFIERS}.
public final class SemanticTokens {

    /** Token types, in legend order. */
    public static final List<String> TYPES = Collections.unmodifiableList(java.util.Arrays.asList(
        "text", "formatMark", "bullet", "embedLabel", "embedPunctuation", "link", "reference",
        "command", "parameter", "code", "string", "escape", "error"));

    /** Token modifiers, in legend order (bit i is MODIFIERS.get(i)). */
    public static final List<String> MODIFIERS = Collections.unmodifiableList(java.util.Arrays.asList(
        "bold", "italic", "bigger", "smaller", "underline", "unclosed"));

    /** One highlighted token. */
    public static final class Entry {
        public final int offset;
        public final int length;
        public final int line;
        public final int column;
        public final int type;
        public final int modifiers;

        Entry(int offset, int length, int line, int column, int type, int modifiers) {
            this.offset = offset;
            this.length = length;
            this.line = line;
            this.column = column;
            this.type = type;
            this.modifiers = modifiers;
        }

        @Override
        public String toString() {
            return line + ":" + column + "+" + length + " " + TYPES.get(type) + (modifiers == 0 ? "" : " m" + modifiers);
        }
    }

    private final List<Entry> entries;

    private SemanticTokens(List<Entry> entries) {
        this.entries = Collections.unmodifiableList(entries);
    }

    public List<Entry> entries() {
        return entries;
    }

    public static SemanticTokens of(ParseResult r) {
        final List<Entry> out = new ArrayList<>();
        final LineIndex lines = r.lines();
        final FormatIndex formats = r.formats();
        for (SyntaxToken t : r.root().tokens()) {
            final String type = typeOf(t, formats);
            if (type == null) {
                continue;
            }
            int modifiers = 0;
            if (inUnclosed(t)) {
                modifiers |= 1 << MODIFIERS.indexOf("unclosed");
            }
            if (type.equals("text") || type.equals("formatMark")) {
                final Map<FormatKind, Integer> f = formats.formatsAt(t.offset());
                for (Map.Entry<FormatKind, Integer> e : f.entrySet()) {
                    final int bit = MODIFIERS.indexOf(e.getKey().name().toLowerCase(java.util.Locale.ROOT));
                    if (bit >= 0) {
                        modifiers |= 1 << bit;
                    }
                }
                if (type.equals("text") && modifiers == 0) {
                    continue; // plain text needs no highlighting
                }
            }
            out.add(new Entry(t.offset(), t.text().length(), lines.line(t.offset()), lines.column(t.offset()),
                TYPES.indexOf(type), modifiers));
        }
        return new SemanticTokens(out);
    }

    /** The LSP encoding: for each token, deltaLine, deltaStart, length, type, modifiers. */
    public int[] encodeLsp() {
        final int[] data = new int[entries.size() * 5];
        int prevLine = 0;
        int prevColumn = 0;
        for (int i = 0; i < entries.size(); i++) {
            final Entry e = entries.get(i);
            data[i * 5] = e.line - prevLine;
            data[i * 5 + 1] = e.line == prevLine ? e.column - prevColumn : e.column;
            data[i * 5 + 2] = e.length;
            data[i * 5 + 3] = e.type;
            data[i * 5 + 4] = e.modifiers;
            prevLine = e.line;
            prevColumn = e.column;
        }
        return data;
    }

    private static String typeOf(SyntaxToken t, FormatIndex formats) {
        final SyntaxNode p = t.parent();
        final SyntaxKind parent = p == null ? null : p.kind();
        switch (t.kind()) {
            case WS:
            case NEWLINE:
                return null;
            case FORMAT_RUN:
                return formats.role(t) == FormatIndex.Role.LITERAL ? "text" : "formatMark";
            case BULLET_MARK:
                return "bullet";
            case ARG:
                return "parameter";
            case ESCAPE:
                return "escape";
            case URL:
                return "link";
            default:
                break;
        }
        if (parent == SyntaxKind.ERROR) {
            return "error";
        }
        if (parent == SyntaxKind.LABEL) {
            final SyntaxNode owner = p.parent();
            return owner != null && owner.kind() == SyntaxKind.EMBED ? "embedLabel" : "link";
        }
        if (parent == SyntaxKind.EMBED) {
            return "embedPunctuation";
        }
        if (parent == SyntaxKind.LINK || parent == SyntaxKind.LINK_TARGET) {
            return "link";
        }
        if (parent == SyntaxKind.REFERENCE) {
            return "reference";
        }
        if (parent == SyntaxKind.COMMAND) {
            return "command";
        }
        if (parent == SyntaxKind.CODE || parent == SyntaxKind.CODE_BLOCK) {
            return "code";
        }
        if (parent == SyntaxKind.QUOTE) {
            return "string";
        }
        if (parent == SyntaxKind.TEXT) {
            return "text";
        }
        return null;
    }

    /// A closed code span or quote ends with its closing mark, which is not its opening one.
    /// Constant time, like {@link #blockClosed}.
    private static boolean endsWithSecondMark(SyntaxNode span, SyntaxKind mark) {
        final GreenNode g = span.green();
        final int last = g.childCount() - 1;
        return last > 0 && g.child(last).kind() == mark;
    }

    /// A closed code block ends with its closing fence, or with that fence and trailing
    /// whitespace. Checked in constant time, since this runs for every token in the block.
    private static boolean blockClosed(SyntaxNode block) {
        final GreenNode g = block.green(); // SyntaxNode.child(i) walks i siblings; the green node doesn't
        final int last = g.childCount() - 1;
        final int fence = g.child(last).kind() == SyntaxKind.WS ? last - 1 : last;
        return fence > 0 && g.child(fence).kind() == SyntaxKind.FENCE;
    }

    /** True inside an embed, code span or quote that the document left open. */
    private static boolean inUnclosed(SyntaxToken t) {
        for (SyntaxNode n = t.parent(); n != null; n = n.parent()) {
            switch (n.kind()) {
                case EMBED:
                    if (n.firstChildToken(SyntaxKind.RBRACE) == null) {
                        return true;
                    }
                    break;
                case CODE:
                    if (!endsWithSecondMark(n, SyntaxKind.BACKTICK)) {
                        return true;
                    }
                    break;
                case CODE_BLOCK:
                    if (!blockClosed(n)) {
                        return true;
                    }
                    break;
                case QUOTE:
                    if (!endsWithSecondMark(n, SyntaxKind.QUOTE_MARK)) {
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        return false;
    }
}
