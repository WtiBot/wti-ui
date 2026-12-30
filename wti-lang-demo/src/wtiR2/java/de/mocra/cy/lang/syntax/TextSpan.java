package de.mocra.cy.lang.syntax;

/// A half-open range {@code [start, end)} of UTF-16 offsets into the source.
public final class TextSpan {
    private final int start;
    private final int end;

    public TextSpan(int start, int end) {
        if (start < 0 || end < start) {
            throw new IllegalArgumentException("bad span " + start + ".." + end);
        }
        this.start = start;
        this.end = end;
    }

    public int start() {
        return start;
    }

    public int end() {
        return end;
    }

    public int length() {
        return end - start;
    }

    public boolean contains(TextSpan other) {
        return start <= other.start && other.end <= end;
    }

    public boolean contains(int offset) {
        return start <= offset && offset < end;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof TextSpan && ((TextSpan) o).start == start && ((TextSpan) o).end == end;
    }

    @Override
    public int hashCode() {
        return start * 31 + end;
    }

    @Override
    public String toString() {
        return start + ".." + end;
    }
}
