package de.mocra.cy.lang.syntax;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class GreenNode extends GreenElement {
    private final GreenElement[] children;
    private final int width;

    public GreenNode(SyntaxKind kind, GreenElement[] children) {
        super(kind);
        if (kind.isToken()) {
            throw new IllegalArgumentException(kind + " is a token kind");
        }
        this.children = children.clone();
        int w = 0;
        for (GreenElement child : this.children) {
            w += child.width();
        }
        this.width = w;
    }

    @Override
    public int width() {
        return width;
    }

    public int childCount() {
        return children.length;
    }

    public GreenElement child(int i) {
        return children[i];
    }

    public List<GreenElement> children() {
        return Collections.unmodifiableList(Arrays.asList(children));
    }

    @Override
    public void appendText(StringBuilder out) {
        for (GreenElement child : children) {
            child.appendText(out);
        }
    }

    @Override
    public String toString() {
        return kind + " (" + width + ")";
    }
}
