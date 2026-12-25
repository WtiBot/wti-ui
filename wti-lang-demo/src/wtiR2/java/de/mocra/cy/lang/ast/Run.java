package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.FormatKind;
import de.mocra.cy.lang.syntax.TextSpan;

import java.util.Collections;
import java.util.Map;

/// Visible text with one set of formats. Format marks that open or close are not part of
/// the text; escapes are resolved. The span covers the source the text came from.
public final class Run implements Inline {
    private final String text;
    private final Map<FormatKind, Integer> formats;
    private final TextSpan span;

    Run(String text, Map<FormatKind, Integer> formats, TextSpan span) {
        this.text = text;
        this.formats = Collections.unmodifiableMap(formats);
        this.span = span;
    }

    public String text() {
        return text;
    }

    /** Each format in effect, with how many marks of it are open (2 for {@code ++bigger++}). */
    public Map<FormatKind, Integer> formats() {
        return formats;
    }

    public boolean has(FormatKind kind) {
        return formats.containsKey(kind);
    }

    @Override
    public TextSpan span() {
        return span;
    }

    @Override
    public String toString() {
        return "\"" + text + "\" " + formats;
    }
}
