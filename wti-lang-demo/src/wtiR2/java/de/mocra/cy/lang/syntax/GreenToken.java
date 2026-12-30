package de.mocra.cy.lang.syntax;

public final class GreenToken extends GreenElement {
    private final String text;

    public GreenToken(SyntaxKind kind, String text) {
        super(kind);
        if (!kind.isToken()) {
            throw new IllegalArgumentException(kind + " is not a token kind");
        }
        if (text.isEmpty()) {
            throw new IllegalArgumentException("empty " + kind + " token");
        }
        this.text = text;
    }

    @Override
    public int width() {
        return text.length();
    }

    @Override
    public void appendText(StringBuilder out) {
        out.append(text);
    }

    public String tokenText() {
        return text;
    }

    @Override
    public String toString() {
        return kind + " \"" + text + "\"";
    }
}
