package de.mocra.cy.lang.syntax;

public final class SyntaxToken extends SyntaxElement {
    private final GreenToken green;

    SyntaxToken(GreenToken green, SyntaxNode parent, int offset, int indexInParent) {
        super(parent, offset, indexInParent);
        this.green = green;
    }

    @Override
    public GreenToken green() {
        return green;
    }

    /** The next token in source order, or null at the end of the document. */
    public SyntaxToken nextToken() {
        SyntaxElement e = this;
        while (e.parent != null) {
            final SyntaxNode p = e.parent;
            for (int i = e.indexInParent + 1; i < p.childCount(); i++) {
                final SyntaxToken first = p.child(i).firstToken();
                if (first != null) {
                    return first;
                }
            }
            e = p;
        }
        return null;
    }

    /** The previous token in source order, or null at the start of the document. */
    public SyntaxToken previousToken() {
        SyntaxElement e = this;
        while (e.parent != null) {
            final SyntaxNode p = e.parent;
            for (int i = e.indexInParent - 1; i >= 0; i--) {
                final SyntaxToken last = p.child(i).lastToken();
                if (last != null) {
                    return last;
                }
            }
            e = p;
        }
        return null;
    }
}
