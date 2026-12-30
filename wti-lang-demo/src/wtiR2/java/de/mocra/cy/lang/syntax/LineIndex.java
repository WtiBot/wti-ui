package de.mocra.cy.lang.syntax;

import java.util.Arrays;

/// Converts UTF-16 offsets to lines and columns and to UTF-8 byte offsets.
///
/// Lines are counted from 0 and break after "\n", "\r\n" or a lone "\r". Columns are
/// counted from 0 in UTF-16 code units (what the Language Server Protocol uses by
/// default); {@link #codePointColumn} counts code points instead.
public final class LineIndex {
    private final CharSequence text;
    private final int[] lineStarts;

    public LineIndex(CharSequence text) {
        this.text = text;
        int[] starts = new int[16];
        int count = 0;
        starts[count++] = 0;
        final int n = text.length();
        for (int i = 0; i < n; i++) {
            final char c = text.charAt(i);
            if (c == '\n' || (c == '\r' && (i + 1 >= n || text.charAt(i + 1) != '\n'))) {
                if (count == starts.length) {
                    starts = Arrays.copyOf(starts, count * 2);
                }
                starts[count++] = i + 1;
            }
        }
        this.lineStarts = Arrays.copyOf(starts, count);
    }

    public int lineCount() {
        return lineStarts.length;
    }

    public int lineStart(int line) {
        return lineStarts[line];
    }

    /** Zero-based line containing {@code offset}; an offset equal to the length is on the last line. */
    public int line(int offset) {
        checkOffset(offset);
        int i = Arrays.binarySearch(lineStarts, offset);
        return i >= 0 ? i : -i - 2;
    }

    /** Zero-based column of {@code offset} in UTF-16 code units. */
    public int column(int offset) {
        return offset - lineStarts[line(offset)];
    }

    /** Zero-based column of {@code offset} in code points. */
    public int codePointColumn(int offset) {
        final int start = lineStarts[line(offset)];
        return Character.codePointCount(text, start, offset);
    }

    /// UTF-16 offset of a zero-based line and UTF-16 column, clamped as the Language
    /// Server Protocol expects: a column past the line's end means the line's end (before
    /// its line break), a line past the last means the end of the text, and negative
    /// values mean 0.
    public int offset(int line, int column) {
        if (line < 0) {
            return 0;
        }
        if (line >= lineStarts.length) {
            return text.length();
        }
        return lineStarts[line] + Math.max(0, Math.min(column, lineLength(line)));
    }

    /** Length of a line in UTF-16 code units, without its line break. */
    public int lineLength(int line) {
        final int start = lineStarts[line];
        int end = line + 1 < lineStarts.length ? lineStarts[line + 1] : text.length();
        while (end > start && (text.charAt(end - 1) == '\n' || text.charAt(end - 1) == '\r')) {
            end--;
        }
        return end - start;
    }

    /** Number of UTF-8 bytes before {@code offset}. Unpaired surrogates count as 3 bytes, like a replacement character. */
    public int utf8Offset(int offset) {
        checkOffset(offset);
        int bytes = 0;
        for (int i = 0; i < offset; i++) {
            final char c = text.charAt(i);
            if (c < 0x80) {
                bytes += 1;
            } else if (c < 0x800) {
                bytes += 2;
            } else if (Character.isHighSurrogate(c) && i + 1 < offset && Character.isLowSurrogate(text.charAt(i + 1))) {
                bytes += 4;
                i++;
            } else {
                bytes += 3;
            }
        }
        return bytes;
    }

    private void checkOffset(int offset) {
        if (offset < 0 || offset > text.length()) {
            throw new IndexOutOfBoundsException("offset " + offset + " outside 0.." + text.length());
        }
    }
}
