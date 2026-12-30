package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;

/// {@code [text]} (the text is also the target), {@code [text](target)}, or an external
/// address such as {@code https://example.com}.
public final class Link extends Node implements Inline {

    Link(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    public boolean isExternal() {
        return syntax.firstChildToken(SyntaxKind.URL) != null;
    }

    public String text() {
        final SyntaxToken url = syntax.firstChildToken(SyntaxKind.URL);
        return url != null ? url.text() : unescaped(syntax.firstChildNode(SyntaxKind.LABEL));
    }

    public String target() {
        final SyntaxNode target = syntax.firstChildNode(SyntaxKind.LINK_TARGET);
        return target == null ? text() : unescaped(target.firstChildNode(SyntaxKind.LABEL));
    }
}
