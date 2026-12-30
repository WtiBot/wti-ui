package de.mocra.cy.lang.parse;

import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.GreenNode;
import de.mocra.cy.lang.syntax.LineIndex;
import de.mocra.cy.lang.syntax.SyntaxNode;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// The tree of one parse, the source it came from, and everything found wrong on the way.
public final class ParseResult {
    private final String source;
    private final GreenNode green;
    private final SyntaxNode root;
    private final List<Diagnostic> diagnostics;
    private final List<Diagnostic> parserDiagnostics;
    private final FormatIndex formats;
    private LineIndex lines;

    ParseResult(String source, GreenNode green, List<Diagnostic> parserDiagnostics) {
        this(source, green, parserDiagnostics, null);
    }

    ParseResult(String source, GreenNode green, List<Diagnostic> parserDiagnostics, FormatIndex previousFormats) {
        this.source = source;
        this.green = green;
        this.root = new SyntaxNode(green);
        this.parserDiagnostics = Collections.unmodifiableList(new ArrayList<>(parserDiagnostics));
        this.formats = FormatIndex.build(source, root, previousFormats);
        final List<Diagnostic> all = new ArrayList<>(parserDiagnostics);
        all.addAll(formats.diagnostics());
        all.sort((a, b) -> a.span().start() != b.span().start()
            ? Integer.compare(a.span().start(), b.span().start())
            : a.code().compareTo(b.code()));
        this.diagnostics = Collections.unmodifiableList(all);
    }

    public String source() {
        return source;
    }

    public GreenNode green() {
        return green;
    }

    public SyntaxNode root() {
        return root;
    }

    public List<Diagnostic> diagnostics() {
        return diagnostics;
    }

    /** Diagnostics found by the parser itself (not format warnings), in source order. */
    List<Diagnostic> parserDiagnostics() {
        return parserDiagnostics;
    }

    public FormatIndex formats() {
        return formats;
    }

    public LineIndex lines() {
        if (lines == null) {
            lines = new LineIndex(source);
        }
        return lines;
    }

    /** The tree printed back to text; always equal to {@link #source()}. */
    public String print() {
        return green.text();
    }
}
