package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;
import de.mocra.cy.lang.syntax.TextSpan;

/// Base of the typed views. A view is a thin wrapper over one syntax node: it adds
/// meaning (a label, a size, a target) but holds no state of its own, so the syntax tree
/// stays the single source of truth.
public abstract class Node {
    final ParseResult result;
    final SyntaxNode syntax;

    Node(ParseResult result, SyntaxNode syntax) {
        this.result = result;
        this.syntax = syntax;
    }

    public final SyntaxNode syntax() {
        return syntax;
    }

    public final TextSpan span() {
        return syntax.span();
    }

    /** The exact source text of this node. */
    public final String source() {
        return syntax.text();
    }

    /// Wraps an inline syntax node in its view, or returns null for plain text.
    static Node inline(ParseResult r, SyntaxNode n) {
        switch (n.kind()) {
            case EMBED:
                return new Embed(r, n);
            case LINK:
                return new Link(r, n);
            case REFERENCE:
                return new Reference(r, n);
            case CODE:
                return new Code(r, n);
            case CODE_BLOCK:
                return new CodeBlock(r, n);
            case QUOTE:
                return new Quote(r, n);
            case COMMAND:
                return new Command(r, n);
            case ERROR:
                return new ErrorNode(r, n);
            default:
                return null;
        }
    }

    /// Text of a label-like node with escapes resolved.
    static String unescaped(SyntaxNode n) {
        final StringBuilder b = new StringBuilder();
        for (SyntaxToken t : n.tokens()) {
            if (t.kind() == SyntaxKind.ESCAPE) {
                b.append(t.text().charAt(1));
            } else {
                b.append(t.text());
            }
        }
        return b.toString();
    }

    /** Inside code and quotes, a backslash escapes only {@code mark} and another backslash. */
    static String unescape(String text, char mark) {
        final StringBuilder b = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            final char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length() && (text.charAt(i + 1) == mark || text.charAt(i + 1) == '\\')) {
                b.append(text.charAt(++i));
            } else {
                b.append(c);
            }
        }
        return b.toString();
    }

    static String tokensOf(SyntaxNode n, SyntaxKind kind) {
        final StringBuilder b = new StringBuilder();
        for (SyntaxElement e : n.children()) {
            if (e.kind() == kind) {
                b.append(e.text());
            }
        }
        return b.toString();
    }
}
