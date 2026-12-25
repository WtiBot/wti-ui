package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;

import java.util.ArrayList;
import java.util.List;

/// {@code /name arg arg/} (the closing slash is optional at the end of a line).
/// {@code /center}, {@code /left}, {@code /right} and {@code /justify} set alignment.
public final class Command extends Node implements Inline {

    Command(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    public String name() {
        return syntax.firstChildToken(SyntaxKind.COMMAND_NAME).text();
    }

    public List<String> arguments() {
        final List<String> out = new ArrayList<>();
        for (SyntaxElement e : syntax.children()) {
            if (e.kind() == SyntaxKind.ARG) {
                out.add(e.text());
            }
        }
        return out;
    }
}
