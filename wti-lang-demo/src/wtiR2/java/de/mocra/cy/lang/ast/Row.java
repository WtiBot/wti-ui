package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.FormatIndex;
import de.mocra.cy.lang.parse.FormatKind;
import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;
import de.mocra.cy.lang.syntax.TextSpan;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/// One source line, with any embed bodies, code or quotes that start on it.
public final class Row extends Node {

    Row(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    /** The bullet mark ({@code *}, {@code **}, {@code #} ...) when the row is a bullet, else null. */
    public String bullet() {
        final SyntaxNode b = syntax.firstChildNode(SyntaxKind.BULLET);
        return b == null ? null : tokensOf(b, SyntaxKind.BULLET_MARK);
    }

    /** True for a row that is only {@code ...}: the rest of the section is folded away. */
    public boolean isFold() {
        return syntax.firstChildNode(SyntaxKind.FOLD) != null;
    }

    /** Structures in this row, in order (no plain text). */
    public List<Node> items() {
        final List<Node> out = new ArrayList<>();
        for (SyntaxNode n : syntax.childNodes()) {
            final Node v = inline(result, n);
            if (v != null) {
                out.add(v);
            }
        }
        return out;
    }

    Node firstItem() {
        for (SyntaxNode n : syntax.childNodes()) {
            if (n.kind() == SyntaxKind.TEXT && !n.text().trim().isEmpty()) {
                return null;
            }
            final Node v = inline(result, n);
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    /// Everything in the row in reading order: runs of text, split where formats change,
    /// and structures. Leading and trailing whitespace of the row is left out.
    public List<Inline> content() {
        final FormatIndex formats = result.formats();
        final List<Inline> out = new ArrayList<>();
        StringBuilder text = null;
        Map<FormatKind, Integer> current = null;
        int start = -1;
        int end = -1;
        for (SyntaxElement e : syntax.children()) {
            if (e.kind() == SyntaxKind.TEXT) {
                for (SyntaxToken t : ((SyntaxNode) e).tokens()) {
                    final String piece = visible(t, formats);
                    if (piece == null) {
                        continue;
                    }
                    final Map<FormatKind, Integer> f = formats.formatsAt(t.offset());
                    if (text != null && !f.equals(current)) {
                        out.add(new Run(text.toString(), current, new TextSpan(start, end)));
                        text = null;
                    }
                    if (text == null) {
                        text = new StringBuilder();
                        current = f;
                        start = t.offset();
                    }
                    text.append(piece);
                    end = t.endOffset();
                }
            } else if (e instanceof SyntaxNode) {
                final Node v = inline(result, (SyntaxNode) e);
                if (v instanceof Inline) {
                    if (text != null) {
                        out.add(new Run(text.toString(), current, new TextSpan(start, end)));
                        text = null;
                    }
                    out.add((Inline) v);
                }
            }
        }
        if (text != null) {
            out.add(new Run(text.toString(), current, new TextSpan(start, end)));
        }
        trimEdges(out);
        return out;
    }

    /** Visible text of the row's runs only, structures left out. */
    public String text() {
        final StringBuilder b = new StringBuilder();
        for (Inline i : content()) {
            if (i instanceof Run) {
                b.append(((Run) i).text());
            }
        }
        return b.toString();
    }

    private static String visible(SyntaxToken t, FormatIndex formats) {
        switch (t.kind()) {
            case ESCAPE:
                return t.text().substring(1);
            case FORMAT_RUN:
                return formats.role(t) == FormatIndex.Role.LITERAL ? t.text() : null;
            default:
                return t.text();
        }
    }

    private static void trimEdges(List<Inline> out) {
        if (!out.isEmpty() && out.get(0) instanceof Run) {
            final Run r = (Run) out.get(0);
            final String t = ltrim(r.text());
            if (t.isEmpty()) {
                out.remove(0);
            } else if (t.length() != r.text().length()) {
                out.set(0, new Run(t, r.formats(), r.span()));
            }
        }
        if (!out.isEmpty() && out.get(out.size() - 1) instanceof Run) {
            final Run r = (Run) out.get(out.size() - 1);
            final String t = rtrim(r.text());
            if (t.isEmpty()) {
                out.remove(out.size() - 1);
            } else if (t.length() != r.text().length()) {
                out.set(out.size() - 1, new Run(t, r.formats(), r.span()));
            }
        }
    }

    private static String ltrim(String s) {
        int i = 0;
        while (i < s.length() && (s.charAt(i) == ' ' || s.charAt(i) == '\t')) {
            i++;
        }
        return s.substring(i);
    }

    private static String rtrim(String s) {
        int i = s.length();
        while (i > 0 && (s.charAt(i - 1) == ' ' || s.charAt(i - 1) == '\t')) {
            i--;
        }
        return s.substring(0, i);
    }
}
