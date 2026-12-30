package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;

/// {@code @name}, or {@code @name: [link] "quote"} (qualified; link and quote optional).
public final class Reference extends Node implements Inline {

    Reference(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    public String identifier() {
        return syntax.firstChildToken(SyntaxKind.IDENT).text();
    }

    public boolean isQualified() {
        return syntax.firstChildToken(SyntaxKind.COLON) != null;
    }

    public Link link() {
        final SyntaxNode n = syntax.firstChildNode(SyntaxKind.LINK);
        return n == null ? null : new Link(result, n);
    }

    public Quote quote() {
        final SyntaxNode n = syntax.firstChildNode(SyntaxKind.QUOTE);
        return n == null ? null : new Quote(result, n);
    }
}
