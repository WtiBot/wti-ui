package de.mocra.cy.lang.syntax;

/// Immutable, position-free part of a syntax tree. Green elements know only their kind
/// and their width in UTF-16 code units, so equal subtrees can be shared between
/// versions of a document. {@link SyntaxNode} adds parents and positions on top.
public abstract class GreenElement {
    final SyntaxKind kind;

    GreenElement(SyntaxKind kind) {
        this.kind = kind;
    }

    public final SyntaxKind kind() {
        return kind;
    }

    /** Width in UTF-16 code units (Java chars). */
    public abstract int width();

    public abstract void appendText(StringBuilder out);

    public final String text() {
        final StringBuilder b = new StringBuilder(width());
        appendText(b);
        return b.toString();
    }
}
