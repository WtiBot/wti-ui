package de.mocra.cy.lang.parse;

/// Replace {@code [start, end)} of the old text (UTF-16 offsets) with {@code text}.
public final class TextEdit {
    private final int start;
    private final int end;
    private final String text;

    public TextEdit(int start, int end, String text) {
        if (start < 0 || end < start) {
            throw new IllegalArgumentException("bad edit range " + start + ".." + end);
        }
        this.start = start;
        this.end = end;
        this.text = text;
    }

    public static TextEdit insert(int at, String text) {
        return new TextEdit(at, at, text);
    }

    public static TextEdit delete(int start, int end) {
        return new TextEdit(start, end, "");
    }

    public int start() {
        return start;
    }

    public int end() {
        return end;
    }

    public String text() {
        return text;
    }

    /** How much later everything after the edit moves. */
    public int delta() {
        return text.length() - (end - start);
    }

    public String applyTo(String old) {
        return old.substring(0, start) + text + old.substring(end);
    }
}
