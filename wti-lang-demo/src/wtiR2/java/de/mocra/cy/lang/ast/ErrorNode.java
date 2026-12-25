package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxNode;

/// Source that could not be read as anything; the rest of the document parsed around it.
public final class ErrorNode extends Node implements Inline {

    ErrorNode(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }
}
