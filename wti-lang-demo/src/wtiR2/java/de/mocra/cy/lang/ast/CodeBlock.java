package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;

/// A two-backtick code block (grammar r2): an opening row of {@code ``} and an optional
/// language name, rows shown exactly as written (no escapes), and a closing row of
/// {@code ``}. An unclosed block runs to the end of the document.
public final class CodeBlock extends Node implements Inline {

    CodeBlock(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    /** The language name after the opening fence, or the empty string. */
    public String language() {
        final SyntaxToken info = syntax.firstChildToken(SyntaxKind.FENCE_INFO);
        return info == null ? "" : info.text();
    }

    /// The rows between the fences, each with its line break; the opening row's line break
    /// and the closing row are not part of it.
    public String code() {
        final StringBuilder b = new StringBuilder();
        boolean started = false;
        for (SyntaxElement e : syntax.children()) {
            if (e.kind() == SyntaxKind.NEWLINE) {
                if (started) {
                    b.append(e.text());
                }
                started = true;
            } else if (e.kind() == SyntaxKind.CODE_TEXT) {
                b.append(e.text());
            }
        }
        return b.toString();
    }

    public boolean isClosed() {
        int fences = 0;
        for (SyntaxElement e : syntax.children()) {
            if (e.kind() == SyntaxKind.FENCE) {
                fences++;
            }
        }
        return fences == 2;
    }
}
