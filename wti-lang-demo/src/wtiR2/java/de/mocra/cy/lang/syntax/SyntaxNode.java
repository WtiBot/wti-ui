package de.mocra.cy.lang.syntax;

import java.util.ArrayList;
import java.util.List;

public final class SyntaxNode extends SyntaxElement {
    private final GreenNode green;

    public SyntaxNode(GreenNode root) {
        this(root, null, 0, -1);
    }

    SyntaxNode(GreenNode green, SyntaxNode parent, int offset, int indexInParent) {
        super(parent, offset, indexInParent);
        this.green = green;
    }

    @Override
    public GreenNode green() {
        return green;
    }

    public int childCount() {
        return green.childCount();
    }

    public SyntaxElement child(int i) {
        int at = offset;
        for (int j = 0; j < i; j++) {
            at += green.child(j).width();
        }
        return wrap(green.child(i), at, i);
    }

    public List<SyntaxElement> children() {
        final List<SyntaxElement> out = new ArrayList<>(green.childCount());
        int at = offset;
        for (int i = 0; i < green.childCount(); i++) {
            final GreenElement g = green.child(i);
            out.add(wrap(g, at, i));
            at += g.width();
        }
        return out;
    }

    public List<SyntaxNode> childNodes() {
        final List<SyntaxNode> out = new ArrayList<>();
        for (SyntaxElement e : children()) {
            if (e instanceof SyntaxNode) {
                out.add((SyntaxNode) e);
            }
        }
        return out;
    }

    public List<SyntaxNode> childNodes(SyntaxKind kind) {
        final List<SyntaxNode> out = new ArrayList<>();
        for (SyntaxElement e : children()) {
            if (e instanceof SyntaxNode && e.kind() == kind) {
                out.add((SyntaxNode) e);
            }
        }
        return out;
    }

    public SyntaxNode firstChildNode(SyntaxKind kind) {
        for (SyntaxElement e : children()) {
            if (e instanceof SyntaxNode && e.kind() == kind) {
                return (SyntaxNode) e;
            }
        }
        return null;
    }

    public SyntaxToken firstChildToken(SyntaxKind kind) {
        for (SyntaxElement e : children()) {
            if (e instanceof SyntaxToken && e.kind() == kind) {
                return (SyntaxToken) e;
            }
        }
        return null;
    }

    /** All tokens under this node, in source order. */
    public List<SyntaxToken> tokens() {
        final List<SyntaxToken> out = new ArrayList<>();
        collectTokens(this, out);
        return out;
    }

    private static void collectTokens(SyntaxNode n, List<SyntaxToken> out) {
        for (SyntaxElement e : n.children()) {
            if (e instanceof SyntaxToken) {
                out.add((SyntaxToken) e);
            } else {
                collectTokens((SyntaxNode) e, out);
            }
        }
    }

    /** The deepest token whose span contains {@code offset}, or null when out of range. */
    public SyntaxToken tokenAt(int offset) {
        if (offset < this.offset || offset >= endOffset()) {
            return null;
        }
        for (SyntaxElement e : children()) {
            if (e.span().contains(offset)) {
                return e instanceof SyntaxToken ? (SyntaxToken) e : ((SyntaxNode) e).tokenAt(offset);
            }
        }
        return null;
    }

    /** Nodes from the root down to the deepest node containing {@code offset}. */
    public List<SyntaxNode> ancestorsAt(int offset) {
        final List<SyntaxNode> out = new ArrayList<>();
        SyntaxNode n = this;
        while (n != null && n.span().contains(offset)) {
            out.add(n);
            SyntaxNode next = null;
            for (SyntaxNode c : n.childNodes()) {
                if (c.span().contains(offset)) {
                    next = c;
                    break;
                }
            }
            n = next;
        }
        return out;
    }

    /// Like {@link #ancestorsAt} but also follows nodes that end exactly at {@code offset},
    /// so empty and end-aligned positions find their nodes.
    public List<SyntaxNode> ancestorsAtOrEnd(int offset) {
        final List<SyntaxNode> out = new ArrayList<>();
        SyntaxNode n = this;
        while (n != null) {
            out.add(n);
            SyntaxNode next = null;
            SyntaxNode endAligned = null;
            for (SyntaxNode c : n.childNodes()) {
                if (c.offset() <= offset && offset < c.endOffset()) {
                    next = c;
                    break;
                }
                if (c.endOffset() == offset) {
                    endAligned = c; // only when no child contains the offset
                }
            }
            n = next != null ? next : endAligned;
        }
        return out;
    }

    private SyntaxElement wrap(GreenElement g, int at, int index) {
        return g instanceof GreenToken
            ? new SyntaxToken((GreenToken) g, this, at, index)
            : new SyntaxNode((GreenNode) g, this, at, index);
    }
}
