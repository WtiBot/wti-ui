package de.mocra.cy.lang.syntax;

/// A green element seen at a position: it knows its parent and its absolute offset.
/// Red elements are cheap views, created on demand while walking the tree.
public abstract class SyntaxElement {
    final SyntaxNode parent;
    final int offset;
    final int indexInParent;

    SyntaxElement(SyntaxNode parent, int offset, int indexInParent) {
        this.parent = parent;
        this.offset = offset;
        this.indexInParent = indexInParent;
    }

    public abstract GreenElement green();

    public final SyntaxKind kind() {
        return green().kind();
    }

    public final SyntaxNode parent() {
        return parent;
    }

    /** Position of this element among its parent's children, or -1 for the root. */
    public final int indexInParent() {
        return indexInParent;
    }

    public final int offset() {
        return offset;
    }

    public final int endOffset() {
        return offset + green().width();
    }

    public final TextSpan span() {
        return new TextSpan(offset, endOffset());
    }

    public final String text() {
        return green().text();
    }

    public final boolean isToken() {
        return kind().isToken();
    }

    /** First token at or under this element, or null for an empty node. */
    public final SyntaxToken firstToken() {
        if (this instanceof SyntaxToken) {
            return (SyntaxToken) this;
        }
        final SyntaxNode n = (SyntaxNode) this;
        for (int i = 0; i < n.childCount(); i++) {
            final SyntaxToken t = n.child(i).firstToken();
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    /** Last token at or under this element, or null for an empty node. */
    public final SyntaxToken lastToken() {
        if (this instanceof SyntaxToken) {
            return (SyntaxToken) this;
        }
        final SyntaxNode n = (SyntaxNode) this;
        for (int i = n.childCount() - 1; i >= 0; i--) {
            final SyntaxToken t = n.child(i).lastToken();
            if (t != null) {
                return t;
            }
        }
        return null;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof SyntaxElement)) {
            return false;
        }
        final SyntaxElement e = (SyntaxElement) o;
        return e.green() == green() && e.offset == offset && e.indexInParent == indexInParent
            && (e.parent == null ? parent == null : e.parent.equals(parent));
    }

    @Override
    public int hashCode() {
        return System.identityHashCode(green()) * 31 + offset;
    }

    @Override
    public String toString() {
        return kind() + "@" + span();
    }
}
