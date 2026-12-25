package de.mocra.cy.lang.syntax;

import java.util.ArrayList;
import java.util.List;

/// Builds a green tree bottom-up: open a node, add tokens and nodes, close it.
public final class GreenBuilder {
    private final List<GreenElement> stack = new ArrayList<>();
    private final List<int[]> open = new ArrayList<>();
    private final List<SyntaxKind> openKinds = new ArrayList<>();

    public void startNode(SyntaxKind kind) {
        open.add(new int[]{stack.size()});
        openKinds.add(kind);
    }

    /** A marker for {@link #startNodeAt}: wrap everything added after it into a node opened later. */
    public int checkpoint() {
        return stack.size();
    }

    public void startNodeAt(int checkpoint, SyntaxKind kind) {
        if (!open.isEmpty() && checkpoint < open.get(open.size() - 1)[0]) {
            throw new IllegalStateException("checkpoint before the innermost open node");
        }
        open.add(new int[]{checkpoint});
        openKinds.add(kind);
    }

    public void token(SyntaxKind kind, String text) {
        stack.add(new GreenToken(kind, text));
    }

    public void finishNode() {
        final int start = open.remove(open.size() - 1)[0];
        final SyntaxKind kind = openKinds.remove(openKinds.size() - 1);
        final List<GreenElement> kids = stack.subList(start, stack.size());
        final GreenNode node = new GreenNode(kind, kids.toArray(new GreenElement[0]));
        kids.clear();
        stack.add(node);
    }

    public boolean isOpen(SyntaxKind kind) {
        return !openKinds.isEmpty() && openKinds.get(openKinds.size() - 1) == kind;
    }

    public GreenNode finish() {
        if (!open.isEmpty() || stack.size() != 1 || !(stack.get(0) instanceof GreenNode)) {
            throw new IllegalStateException("unbalanced tree: " + open.size() + " open, " + stack.size() + " roots");
        }
        return (GreenNode) stack.get(0);
    }
}
