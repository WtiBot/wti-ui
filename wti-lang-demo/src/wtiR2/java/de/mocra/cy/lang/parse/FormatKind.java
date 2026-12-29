package de.mocra.cy.lang.parse;

/// What a format character does.
///
/// Every constant has an explicit {@link #code}: a frozen wire value that model builders
/// write in place of the ordinal. Codes are never reused or renumbered, even when a
/// constant is removed; a new constant gets a new code. The golden table in
/// {@code KindCodesTest} pins every code.
public enum FormatKind {
    BOLD(1, '*'),
    ITALIC(2, '_'),
    BIGGER(3, '+'),
    SMALLER(4, '-'),
    UNDERLINE(5, '~'),
    /** {@code =}, only at the start of a row; also set by the {@code /center} command. */
    CENTER(6, '='),
    /** Set by the {@code /left} command (no mark). */
    LEFT(7, '\0'),
    /** Set by the {@code /right} command (no mark). */
    RIGHT(8, '\0'),
    /** Set by the {@code /justify} command (no mark). */
    JUSTIFY(9, '\0'),
    /** Grammar 2: {@code ~strike~} (in grammar 1, {@code ~} is underline). Reserved; no parser produces it yet. */
    STRIKE(10, '\0');

    /** Frozen wire value; see the class comment. */
    public final int code;
    public final char mark;

    FormatKind(int code, char mark) {
        this.code = code;
        this.mark = mark;
    }

    /** Frozen wire value; see the class comment. */
    public int code() {
        return code;
    }

    /** The constant with this {@link #code}; throws {@link IllegalArgumentException} for an unknown code. */
    public static FormatKind fromCode(int code) {
        for (FormatKind k : values()) {
            if (k.code == code) {
                return k;
            }
        }
        throw new IllegalArgumentException("unknown FormatKind code: " + code);
    }

    public static FormatKind of(char c) {
        for (FormatKind k : values()) {
            if (k.mark == c && c != '\0') {
                return k;
            }
        }
        throw new IllegalArgumentException("not a format character: " + c);
    }
}
