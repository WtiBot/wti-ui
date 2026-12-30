package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;

/// {@code "quote"} or {@code """quote"""}.
public final class Quote extends Node implements Inline {

    Quote(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    public boolean isTriple() {
        return syntax.firstChildToken(SyntaxKind.QUOTE_MARK).text().length() == 3;
    }

    public String text() {
        final StringBuilder b = new StringBuilder();
        for (SyntaxElement e : syntax.children()) {
            if (e.kind() == SyntaxKind.QUOTE_TEXT || e.kind() == SyntaxKind.NEWLINE) {
                b.append(e.text());
            } else if (e.kind() == SyntaxKind.ESCAPE) {
                b.append(e.text().charAt(1)); // in a body: a literal brace or backslash
            }
        }
        return isTriple() ? b.toString() : unescape(b.toString(), '"');
    }

    public boolean isClosed() {
        int marks = 0;
        for (SyntaxElement e : syntax.children()) {
            if (e.kind() == SyntaxKind.QUOTE_MARK) {
                marks++;
            }
        }
        return marks == 2;
    }
}
