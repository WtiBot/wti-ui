package de.mocra.cy.lang.syntax;

/// A problem found while parsing. Parsing never stops on one: the bytes concerned stay in
/// the tree (often inside an {@link SyntaxKind#ERROR} node) and the rest is read as usual.
public final class Diagnostic {
    public enum Severity { ERROR, WARNING }

    public enum Code {
        /** A {@code &#125;} with no embed open. */
        STRAY_CLOSE_BRACE(Severity.ERROR),
        /** An embed body reached the end of the document without its {@code &#125;}. */
        EMBED_NOT_CLOSED(Severity.ERROR),
        /** An embed opened deeper than the parser's nesting limit; it and its closing brace stay as error nodes and its body joins the enclosing one. */
        NESTING_TOO_DEEP(Severity.ERROR),
        /** A code span ended at a blank line or the end of the document without its closing backtick. */
        CODE_NOT_CLOSED(Severity.WARNING),
        /** A quote ended without its closing quote mark. */
        QUOTE_NOT_CLOSED(Severity.WARNING),
        /** A format mark opened and its section ended before it closed; the format runs to the section's end. */
        FORMAT_NOT_CLOSED(Severity.WARNING);

        public final Severity severity;

        Code(Severity severity) {
            this.severity = severity;
        }
    }

    private final Code code;
    private final TextSpan span;

    public Diagnostic(Code code, TextSpan span) {
        this.code = code;
        this.span = span;
    }

    public Code code() {
        return code;
    }

    public Severity severity() {
        return code.severity;
    }

    public TextSpan span() {
        return span;
    }

    @Override
    public String toString() {
        return code.severity + " " + code + " at " + span;
    }
}
