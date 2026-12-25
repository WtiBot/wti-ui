package de.mocra.cy.lang.parse;

import de.mocra.cy.lang.syntax.TextSpan;

/// One format character pair: the opening mark, the closing mark (or none when the
/// section ended first), and the text between them. Formats are spans over the text,
/// never state carried by the parser.
public final class FormatSpan {
    private final FormatKind kind;
    private final int open;
    private final int close;
    private final int end;
    private final TextSpan section;

    FormatSpan(FormatKind kind, int open, int close, int end, TextSpan section) {
        this.kind = kind;
        this.open = open;
        this.close = close;
        this.end = end;
        this.section = section;
    }

    FormatSpan shift(int by) {
        return new FormatSpan(kind, open + by, close < 0 ? close : close + by, end + by,
            new TextSpan(section.start() + by, section.end() + by));
    }

    public FormatKind kind() {
        return kind;
    }

    /** Offset of the opening mark character. */
    public int openOffset() {
        return open;
    }

    /** Offset of the closing mark character, or -1 when the section ended first. */
    public int closeOffset() {
        return close;
    }

    public boolean isClosed() {
        return close >= 0;
    }

    /** The formatted text: from after the opening mark to the closing mark (or the section's end). */
    public TextSpan content() {
        return new TextSpan(open + 1, end);
    }

    /** The span of the section this format lives in. Formats never cross sections or enter embed bodies. */
    public TextSpan section() {
        return section;
    }

    @Override
    public String toString() {
        return kind + " " + content() + (isClosed() ? "" : " (not closed)");
    }
}
