package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;

/// {@code `code`}: shown as written, with {@code \`} read as a backtick and {@code \\} as a backslash.
public final class Code extends Node implements Inline {

    Code(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    public String code() {
        final StringBuilder b = new StringBuilder();
        for (SyntaxElement e : syntax.children()) {
            if (e.kind() == SyntaxKind.CODE_TEXT || e.kind() == SyntaxKind.NEWLINE) {
                b.append(e.text());
            }
        }
        return unescape(b.toString(), '`');
    }

    public boolean isClosed() {
        int ticks = 0;
        for (SyntaxElement e : syntax.children()) {
            if (e.kind() == SyntaxKind.BACKTICK) {
                ticks++;
            }
        }
        return ticks == 2;
    }
}
