package net.wti.ui.demo.wtilang.editor;

import java.util.Objects;

/// Immutable UTF-16 `char` half-open source span `[start, end)`.
///
/// Enforces bounds and UTF-16 surrogate-pair boundaries before extraction or splicing so
/// untouched prefix and suffix bytes around an edited region remain byte-for-byte intact.
public final class WtiSourceSpan {

    private final int start;
    private final int end;

    /// Creates a half-open span `[start, end)` in UTF-16 `char` units.
    ///
    /// @param start inclusive start index (`>= 0`)
    /// @param end   exclusive end index (`>= start`)
    public WtiSourceSpan(int start, int end) {
        if (start < 0) {
            throw new IllegalArgumentException("start must be >= 0, got " + start);
        }
        if (end < start) {
            throw new IllegalArgumentException("end (" + end + ") must be >= start (" + start + ")");
        }
        this.start = start;
        this.end = end;
    }

    public int getStart() {
        return start;
    }

    public int getEnd() {
        return end;
    }

    public int getLength() {
        return end - start;
    }

    /// Validates that this span lies within `source` and does not split a UTF-16 surrogate pair.
    ///
    /// @param source full document source text; must not be null
    /// @throws IllegalArgumentException if out of bounds or splitting a surrogate pair
    public void validateAgainst(String source) {
        if (source == null) {
            throw new IllegalArgumentException("source must not be null");
        }
        final int length = source.length();
        if (start > length || end > length) {
            throw new IllegalArgumentException(
                    "Span [" + start + ", " + end + ") exceeds source length " + length);
        }
        if (start < length && Character.isLowSurrogate(source.charAt(start))) {
            throw new IllegalArgumentException(
                    "Span start " + start + " splits a UTF-16 surrogate pair");
        }
        if (end < length && Character.isLowSurrogate(source.charAt(end))) {
            throw new IllegalArgumentException(
                    "Span end " + end + " splits a UTF-16 surrogate pair");
        }
    }

    /// Extracts the exact source substring covered by this span after validation.
    public String extract(String source) {
        validateAgainst(source);
        return source.substring(start, end);
    }

    /// Replaces only `[start, end)` in `source` with `replacement`, preserving all surrounding
    /// characters and line endings verbatim.
    public String splice(String source, String replacement) {
        validateAgainst(source);
        if (replacement == null) {
            throw new IllegalArgumentException("replacement must not be null");
        }
        return source.substring(0, start) + replacement + source.substring(end);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof WtiSourceSpan)) {
            return false;
        }
        final WtiSourceSpan other = (WtiSourceSpan) o;
        return start == other.start && end == other.end;
    }

    @Override
    public int hashCode() {
        return Objects.hash(Integer.valueOf(start), Integer.valueOf(end));
    }

    @Override
    public String toString() {
        return "[" + start + ", " + end + ")";
    }
}
