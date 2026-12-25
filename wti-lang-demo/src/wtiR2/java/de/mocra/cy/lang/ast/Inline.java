package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.syntax.TextSpan;

/// Something that sits in a row: a {@link Run} of formatted text, or a structure
/// ({@link Embed}, {@link Link}, {@link Reference}, {@link Code}, {@link Quote},
/// {@link Command}, {@link ErrorNode}).
public interface Inline {
    TextSpan span();
}
