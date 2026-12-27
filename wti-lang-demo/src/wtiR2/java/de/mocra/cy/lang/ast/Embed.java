package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;

import java.util.List;

/// {@code [label]->{ body }} (separate: opens as its own page) or
/// {@code (label)->{ body }} (inline: opens within the text). Only the {@code ->} arrow
/// makes a large embed; {@code <-}, {@code +>} and {@code <+} make small ones.
public final class Embed extends Node implements Inline {

    Embed(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    public String label() {
        return unescaped(syntax.firstChildNode(SyntaxKind.LABEL));
    }

    public boolean isInline() {
        return syntax.firstChildToken(SyntaxKind.LPAREN) != null;
    }

    public String arrow() {
        return syntax.firstChildToken(SyntaxKind.ARROW).text();
    }

    public boolean isLarge() {
        return "->".equals(arrow());
    }

    public boolean isSmall() {
        return !isLarge();
    }

    /** False when the document ended before the body's closing brace. */
    public boolean isClosed() {
        return syntax.firstChildToken(SyntaxKind.RBRACE) != null;
    }

    public List<Section> body() {
        return Document.sections(result, syntax.firstChildNode(SyntaxKind.EMBED_BODY));
    }
}
