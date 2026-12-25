package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;

import java.util.ArrayList;
import java.util.List;

/// Consecutive non-blank lines. Blank lines separate sections; formats never cross them.
public final class Section extends Node {

    Section(ParseResult result, SyntaxNode syntax) {
        super(result, syntax);
    }

    public List<Row> rows() {
        final List<Row> out = new ArrayList<>();
        for (SyntaxNode n : syntax.childNodes(SyntaxKind.ROW)) {
            out.add(new Row(result, n));
        }
        return out;
    }

    /// A command that is alone on the section's first row, such as {@code /center}, or null.
    public Command command() {
        final List<Row> rows = rows();
        if (rows.isEmpty()) {
            return null;
        }
        final List<Node> items = rows.get(0).items();
        return items.size() == 1 && items.get(0) instanceof Command && rows.get(0).text().trim().isEmpty()
            ? (Command) items.get(0) : null;
    }

    /// A plain {@code [link]} that starts the section names it (its permalink), or null.
    public Link permalink() {
        final List<Row> rows = rows();
        if (rows.isEmpty()) {
            return null;
        }
        final Node first = rows.get(0).firstItem();
        return first instanceof Link && !((Link) first).isExternal() ? (Link) first : null;
    }

    /// Embeds that belong directly to this section (not those inside their bodies).
    public List<Embed> embeds() {
        final List<Embed> out = new ArrayList<>();
        for (Row row : rows()) {
            for (Node item : row.items()) {
                if (item instanceof Embed) {
                    out.add((Embed) item);
                }
            }
        }
        return out;
    }
}
