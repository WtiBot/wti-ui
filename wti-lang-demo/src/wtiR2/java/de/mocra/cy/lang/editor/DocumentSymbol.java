package de.mocra.cy.lang.editor;

import de.mocra.cy.lang.ast.Document;
import de.mocra.cy.lang.ast.Embed;
import de.mocra.cy.lang.ast.Inline;
import de.mocra.cy.lang.ast.Link;
import de.mocra.cy.lang.ast.Row;
import de.mocra.cy.lang.ast.Section;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.TextSpan;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// An outline entry for an editor: sections (named by their permalink, or by the start of
/// their first row) and embeds (named by their label), nested as in the document.
public final class DocumentSymbol {
    public enum Kind { SECTION, EMBED }

    private static final int NAME_LIMIT = 48;

    private final String name;
    private final Kind kind;
    private final TextSpan span;
    private final TextSpan selection;
    private final List<DocumentSymbol> children;

    DocumentSymbol(String name, Kind kind, TextSpan span, TextSpan selection, List<DocumentSymbol> children) {
        this.name = name;
        this.kind = kind;
        this.span = span;
        this.selection = selection;
        this.children = Collections.unmodifiableList(children);
    }

    public String name() {
        return name;
    }

    public Kind kind() {
        return kind;
    }

    /** The whole section or embed. */
    public TextSpan span() {
        return span;
    }

    /** What to highlight when the symbol is picked: the permalink, the first row, or the label. */
    public TextSpan selection() {
        return selection;
    }

    public List<DocumentSymbol> children() {
        return children;
    }

    public static List<DocumentSymbol> of(Document document) {
        return sections(document.sections());
    }

    private static List<DocumentSymbol> sections(List<Section> sections) {
        final List<DocumentSymbol> out = new ArrayList<>();
        for (Section s : sections) {
            final List<DocumentSymbol> embeds = new ArrayList<>();
            for (Row row : s.rows()) {
                for (Inline i : row.content()) {
                    if (i instanceof Embed) {
                        final Embed e = (Embed) i;
                        embeds.add(new DocumentSymbol(e.label(), Kind.EMBED, e.span(),
                            e.syntax().firstChildNode(SyntaxKind.LABEL).span(), sections(e.body())));
                    }
                }
            }
            final Link permalink = s.permalink();
            Row first = null;
            for (Row row : s.rows()) {
                if (!row.text().trim().isEmpty()) {
                    first = row;
                    break;
                }
            }
            final String name;
            final TextSpan selection;
            if (permalink != null) {
                name = permalink.target();
                selection = permalink.span();
            } else {
                final String source = first == null ? "" : first.source();
                final int nl = source.indexOf('\n') < 0 ? source.indexOf('\r') : source.indexOf('\n');
                final String text = (nl < 0 ? source : source.substring(0, nl)).trim();
                name = text.isEmpty() ? "(section)" : shorten(text);
                selection = first == null ? s.span() : first.span();
            }
            out.add(new DocumentSymbol(name, Kind.SECTION, s.span(), selection, embeds));
        }
        return out;
    }

    private static String shorten(String s) {
        final int cut = s.offsetByCodePoints(0, Math.min(NAME_LIMIT, s.codePointCount(0, s.length())));
        return cut < s.length() ? s.substring(0, cut) + "…" : s;
    }

    @Override
    public String toString() {
        return kind + " \"" + name + "\" " + span + (children.isEmpty() ? "" : " " + children);
    }
}
