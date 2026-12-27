package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.parse.WtiParser;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;

import java.util.ArrayList;
import java.util.List;

/// A whole wti-lang document: its sections, in order.
public final class Document extends Node {

    public static Document parse(String source) {
        return of(WtiParser.parse(source));
    }

    public static Document of(ParseResult result) {
        return new Document(result, result.root());
    }

    Document(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    public ParseResult result() {
        return result;
    }

    public List<Section> sections() {
        return sections(result, syntax);
    }

    static List<Section> sections(ParseResult r, SyntaxNode parent) {
        final List<Section> out = new ArrayList<>();
        for (SyntaxNode n : parent.childNodes(SyntaxKind.SECTION)) {
            out.add(new Section(r, n));
        }
        return out;
    }
}
