package de.mocra.cy.lang.ast;

import de.mocra.cy.lang.parse.FormatKind;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/// A plain-text outline of what a document means: sections, rows, runs with their
/// formats, and structures. Whitespace inside text is kept; source positions are not.
///
/// The outline is the shared shape for comparing parsers: the legacy differential
/// harness ({@code lang/legacy-diff}) prints the old parser's tree in the same format,
/// so every difference between old and new shows up as a line.
public final class Outline {
    private final StringBuilder out = new StringBuilder();

    public static String print(Document document) {
        final Outline o = new Outline();
        o.line(0, "document");
        o.sections(1, document.sections());
        return o.out.toString();
    }

    private void sections(int depth, List<Section> sections) {
        for (Section section : sections) {
            line(depth, "section");
            for (Row row : section.rows()) {
                final String bullet = row.bullet();
                if (row.isFold()) {
                    line(depth + 1, "fold");
                    continue;
                }
                line(depth + 1, bullet == null ? "row" : "row bullet=" + quote(bullet));
                for (Inline item : row.content()) {
                    inline(depth + 2, item);
                }
            }
        }
    }

    private void inline(int depth, Inline item) {
        if (item instanceof Run) {
            final Run run = (Run) item;
            line(depth, "text " + quote(run.text()) + formats(run.formats()));
        } else if (item instanceof Embed) {
            final Embed e = (Embed) item;
            line(depth, "embed " + (e.isInline() ? "inline" : "separate") + " " + (e.isLarge() ? "large" : "small")
                + " label=" + quote(e.label()));
            sections(depth + 1, e.body());
        } else if (item instanceof Link) {
            final Link l = (Link) item;
            line(depth, "link" + (l.isExternal() ? " external" : "") + " text=" + quote(l.text())
                + (l.target().equals(l.text()) ? "" : " target=" + quote(l.target())));
        } else if (item instanceof Reference) {
            final Reference r = (Reference) item;
            line(depth, "reference id=" + quote(r.identifier()) + (r.isQualified() ? " qualified" : ""));
            if (r.link() != null) {
                inline(depth + 1, r.link());
            }
            if (r.quote() != null) {
                inline(depth + 1, r.quote());
            }
        } else if (item instanceof CodeBlock) {
            final CodeBlock c = (CodeBlock) item;
            line(depth, "codeblock" + (c.language().isEmpty() ? "" : " lang=" + quote(c.language()))
                + (c.isClosed() ? "" : " unclosed") + " " + quote(c.code()));
        } else if (item instanceof Code) {
            line(depth, "code " + quote(((Code) item).code()));
        } else if (item instanceof Quote) {
            final Quote q = (Quote) item;
            line(depth, (q.isTriple() ? "quote triple " : "quote ") + quote(q.text()));
        } else if (item instanceof Command) {
            final Command c = (Command) item;
            line(depth, "command name=" + quote(c.name()) + (c.arguments().isEmpty() ? "" : " args=" + c.arguments()));
        } else if (item instanceof ErrorNode) {
            line(depth, "error " + quote(((ErrorNode) item).source()));
        }
    }

    static String formats(Map<FormatKind, Integer> formats) {
        if (formats.isEmpty()) {
            return "";
        }
        final StringBuilder b = new StringBuilder(" [");
        for (Map.Entry<FormatKind, Integer> e : formats.entrySet()) {
            if (b.length() > 2) {
                b.append(", ");
            }
            b.append(e.getKey().name().toLowerCase(Locale.ROOT));
            if (e.getValue() > 1) {
                b.append('*').append(e.getValue());
            }
        }
        return b.append(']').toString();
    }

    public static String quote(String s) {
        final StringBuilder b = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            final char c = s.charAt(i);
            switch (c) {
                case '"':
                    b.append("\\\"");
                    break;
                case '\\':
                    b.append("\\\\");
                    break;
                case '\n':
                    b.append("\\n");
                    break;
                case '\r':
                    b.append("\\r");
                    break;
                case '\t':
                    b.append("\\t");
                    break;
                default:
                    b.append(c);
            }
        }
        return b.append('"').toString();
    }

    private void line(int depth, String text) {
        for (int i = 0; i < depth; i++) {
            out.append("  ");
        }
        out.append(text).append('\n');
    }
}
