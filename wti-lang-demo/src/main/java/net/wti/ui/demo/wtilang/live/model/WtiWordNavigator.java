package net.wti.ui.demo.wtilang.live.model;

/// Unicode- and UTF-16-surrogate-pair-safe word and line boundary helper (pure Java 8).
public final class WtiWordNavigator {

    private static final int CLASS_SPACE = 0;
    private static final int CLASS_WORD = 1;
    private static final int CLASS_PUNCT = 2;

    private WtiWordNavigator() {
    }

    /// Moves left to the start of the previous word (skipping trailing whitespace first).
    public static int wordStartLeft(String source, int offset) {
        if (source == null || source.isEmpty()) {
            return 0;
        }
        int pos = WtiParserContextHelper.clampToCodePointBoundary(source, offset, true);
        if (pos == 0) {
            return 0;
        }
        while (pos > 0) {
            final int prev = WtiParserContextHelper.stepCodePoint(source, pos, -1);
            if (charClass(source.codePointAt(prev)) != CLASS_SPACE) {
                break;
            }
            pos = prev;
        }
        if (pos == 0) {
            return 0;
        }
        final int firstPrev = WtiParserContextHelper.stepCodePoint(source, pos, -1);
        final int targetClass = charClass(source.codePointAt(firstPrev));
        pos = firstPrev;
        while (pos > 0) {
            final int prev = WtiParserContextHelper.stepCodePoint(source, pos, -1);
            if (charClass(source.codePointAt(prev)) != targetClass) {
                break;
            }
            pos = prev;
        }
        return pos;
    }

    /// Moves right to the end of the next word (skipping leading whitespace first).
    public static int wordEndRight(String source, int offset) {
        if (source == null || source.isEmpty()) {
            return 0;
        }
        final int n = source.length();
        int pos = WtiParserContextHelper.clampToCodePointBoundary(source, offset, false);
        if (pos >= n) {
            return n;
        }
        while (pos < n) {
            final int cp = source.codePointAt(pos);
            if (charClass(cp) != CLASS_SPACE) {
                break;
            }
            pos += Character.charCount(cp);
        }
        if (pos >= n) {
            return n;
        }
        final int targetClass = charClass(source.codePointAt(pos));
        while (pos < n) {
            final int cp = source.codePointAt(pos);
            if (charClass(cp) != targetClass) {
                break;
            }
            pos += Character.charCount(cp);
        }
        return pos;
    }

    /// Returns `[start, end)` of the word (or punctuation/whitespace run) around `offset`.
    public static int[] wordSpanAt(String source, int offset) {
        if (source == null || source.isEmpty()) {
            return new int[]{0, 0};
        }
        final int n = source.length();
        int pos = WtiParserContextHelper.clampToCodePointBoundary(source, offset, true);
        if (pos == n) {
            pos = WtiParserContextHelper.stepCodePoint(source, pos, -1);
        }
        final int targetClass = charClass(source.codePointAt(pos));
        int start = pos;
        while (start > 0) {
            final int prev = WtiParserContextHelper.stepCodePoint(source, start, -1);
            if (charClass(source.codePointAt(prev)) != targetClass) {
                break;
            }
            start = prev;
        }
        int end = pos;
        while (end < n) {
            final int cp = source.codePointAt(end);
            if (charClass(cp) != targetClass) {
                break;
            }
            end += Character.charCount(cp);
        }
        return new int[]{start, end};
    }

    /// Returns `[start, end)` of the hard line containing `offset` (excluding line-ending bytes).
    public static int[] lineSpanAt(String source, int offset) {
        if (source == null || source.isEmpty()) {
            return new int[]{0, 0};
        }
        final int n = source.length();
        final int safe = WtiParserContextHelper.clampToCodePointBoundary(source, offset, true);
        int start = safe;
        while (start > 0) {
            final char c = source.charAt(start - 1);
            if (c == '\n' || c == '\r') {
                break;
            }
            start--;
        }
        int end = safe;
        while (end < n) {
            final char c = source.charAt(end);
            if (c == '\n' || c == '\r') {
                break;
            }
            end++;
        }
        return new int[]{start, end};
    }

    private static int charClass(int codePoint) {
        if (Character.isWhitespace(codePoint)) {
            return CLASS_SPACE;
        }
        if (Character.isLetterOrDigit(codePoint) || codePoint == '_') {
            return CLASS_WORD;
        }
        return CLASS_PUNCT;
    }
}
