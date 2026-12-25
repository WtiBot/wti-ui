package de.mocra.cy.lang.editor;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.LineIndex;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;

import java.util.ArrayList;
import java.util.List;

/// Lines an editor can fold: an embed from the line of its {@code &#123;} to the line of its
/// {@code &#125;}, a section of more than one line, and a quote or code block over several lines.
/// Lines are zero-based, as in the Language Server Protocol.
public final class FoldingRange {
    public enum Kind { EMBED, SECTION, QUOTE, CODE }

    private final int startLine;
    private final int endLine;
    private final Kind kind;

    FoldingRange(int startLine, int endLine, Kind kind) {
        this.startLine = startLine;
        this.endLine = endLine;
        this.kind = kind;
    }

    public int startLine() {
        return startLine;
    }

    public int endLine() {
        return endLine;
    }

    public Kind kind() {
        return kind;
    }

    @Override
    public String toString() {
        return kind + " " + startLine + "-" + endLine;
    }

    public static List<FoldingRange> of(ParseResult r) {
        final List<FoldingRange> out = new ArrayList<>();
        collect(r.root(), r.lines(), out);
        return out;
    }

    private static void collect(SyntaxNode n, LineIndex lines, List<FoldingRange> out) {
        switch (n.kind()) {
            case EMBED: {
                final SyntaxToken open = n.firstChildToken(SyntaxKind.LBRACE);
                final SyntaxToken close = n.firstChildToken(SyntaxKind.RBRACE);
                final int start = lines.line(open.offset());
                final int end = close != null ? lines.line(close.offset()) : lines.line(lastVisible(n));
                if (end > start) {
                    out.add(new FoldingRange(start, end, Kind.EMBED));
                }
                break;
            }
            case SECTION:
            case QUOTE:
            case CODE_BLOCK: {
                final int start = lines.line(n.offset());
                final int end = lines.line(lastVisible(n));
                if (end > start) {
                    out.add(new FoldingRange(start, end, n.kind() == SyntaxKind.SECTION ? Kind.SECTION
                        : n.kind() == SyntaxKind.QUOTE ? Kind.QUOTE : Kind.CODE));
                }
                break;
            }
            default:
                break;
        }
        for (SyntaxNode c : n.childNodes()) {
            collect(c, lines, out);
        }
    }

    /** Offset of the last character that is not a line break or trailing space. */
    static int lastVisible(SyntaxNode n) {
        final List<SyntaxToken> tokens = n.tokens();
        for (int i = tokens.size() - 1; i >= 0; i--) {
            final SyntaxElement t = tokens.get(i);
            if (t.kind() != SyntaxKind.NEWLINE && t.kind() != SyntaxKind.WS) {
                return t.endOffset() - 1;
            }
        }
        return n.offset();
    }
}
