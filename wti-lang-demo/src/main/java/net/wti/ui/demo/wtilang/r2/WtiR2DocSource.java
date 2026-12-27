package net.wti.ui.demo.wtilang.r2;

import de.mocra.cy.lang.ast.Code;
import de.mocra.cy.lang.ast.CodeBlock;
import de.mocra.cy.lang.ast.Command;
import de.mocra.cy.lang.ast.Document;
import de.mocra.cy.lang.ast.Embed;
import de.mocra.cy.lang.ast.ErrorNode;
import de.mocra.cy.lang.ast.Inline;
import de.mocra.cy.lang.ast.Link;
import de.mocra.cy.lang.ast.Quote;
import de.mocra.cy.lang.ast.Reference;
import de.mocra.cy.lang.ast.Row;
import de.mocra.cy.lang.ast.Run;
import de.mocra.cy.lang.ast.Section;
import de.mocra.cy.lang.parse.FormatKind;
import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.LineIndex;
import de.mocra.cy.lang.syntax.SyntaxNode;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocCode;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocFormat;
import net.wti.ui.components.wti.doc.WtiDocInline;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.doc.WtiDocPiece;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocRow;
import net.wti.ui.components.wti.doc.WtiDocSection;
import net.wti.ui.components.wti.doc.WtiDocSource;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Projects the vendored lossless `wti-lang` r2 parser (`de.mocra.cy.lang.*`) into the
/// shared {@link WtiDoc} contract used by {@link net.wti.ui.components.wti.view.WtiDocPage}.
///
/// Deterministic dotted addresses match {@link WtiR2EmbedRegionLocator} 1:1 so inline
/// expansion state and incremental {@link de.mocra.cy.lang.parse.Reparser} tracking share
/// one exact addressing scheme.
public final class WtiR2DocSource implements WtiDocSource {

    /// Bundles a parsed r2 document, projected {@link WtiDocResult}, diagnostics, and embed index.
    public static final class ParseSnapshot {

        private final Document document;
        private final WtiDocResult docResult;
        private final List<Diagnostic> diagnostics;
        private final List<String> formattedDiagnostics;
        private final Map<String, SyntaxNode> embedsByAddress;
        private final Map<SyntaxNode, String> addressesByEmbed;

        ParseSnapshot(
                Document document,
                WtiDocResult docResult,
                List<Diagnostic> diagnostics,
                List<String> formattedDiagnostics,
                Map<String, SyntaxNode> embedsByAddress,
                Map<SyntaxNode, String> addressesByEmbed) {
            this.document = document;
            this.docResult = docResult;
            this.diagnostics = Collections.unmodifiableList(new ArrayList<Diagnostic>(diagnostics));
            this.formattedDiagnostics = Collections.unmodifiableList(new ArrayList<String>(formattedDiagnostics));
            this.embedsByAddress = Collections.unmodifiableMap(new LinkedHashMap<String, SyntaxNode>(embedsByAddress));
            this.addressesByEmbed = Collections.unmodifiableMap(new LinkedHashMap<SyntaxNode, String>(addressesByEmbed));
        }

        public Document getDocument() {
            return document;
        }

        public WtiDocResult getDocResult() {
            return docResult;
        }

        public List<Diagnostic> getDiagnostics() {
            return diagnostics;
        }

        public List<String> getFormattedDiagnostics() {
            return formattedDiagnostics;
        }

        public Map<String, SyntaxNode> getEmbedsByAddress() {
            return embedsByAddress;
        }

        public Map<SyntaxNode, String> getAddressesByEmbed() {
            return addressesByEmbed;
        }
    }

    private final boolean rejectMalformedForEditing;

    /// Creates a forgiving r2 source for display (renders documents with diagnostics intact).
    public WtiR2DocSource() {
        this(false);
    }

    /// Creates an r2 source that rejects malformed documents with {@link WtiDocFailure}
    /// line/column details when validating edits so bad drafts never overwrite good documents.
    public static WtiR2DocSource strictForEditing() {
        return new WtiR2DocSource(true);
    }

    private WtiR2DocSource(boolean rejectMalformedForEditing) {
        this.rejectMalformedForEditing = rejectMalformedForEditing;
    }

    @Override
    public WtiDocResult parse(String revision, String text) {
        final ParseSnapshot snapshot = parseWithDiagnostics(revision, text);
        if (rejectMalformedForEditing) {
            final WtiDocFailure failure = firstBlockingFailure(
                    text == null ? "" : text, snapshot.getDiagnostics());
            if (failure != null) {
                return WtiDocResult.failed(failure);
            }
        }
        return snapshot.getDocResult();
    }

    private static WtiDocFailure firstBlockingFailure(String source, List<Diagnostic> diagnostics) {
        if (diagnostics == null || diagnostics.isEmpty()) {
            return null;
        }
        final LineIndex index = new LineIndex(source);
        for (int i = 0; i < diagnostics.size(); i++) {
            final Diagnostic d = diagnostics.get(i);
            if (d.severity() == Diagnostic.Severity.ERROR
                    || d.code() == Diagnostic.Code.CODE_NOT_CLOSED
                    || d.code() == Diagnostic.Code.QUOTE_NOT_CLOSED) {
                final int start = Math.max(0, Math.min(d.span().start(), source.length()));
                final int line = index.line(start) + 1;
                final int col = index.column(start) + 1;
                return new WtiDocFailure("r2 syntax error (" + d.code() + ")", line, col);
            }
        }
        return null;
    }

    /// Parses `text` with the r2 parser and projects both the forgiving {@link WtiDoc} and diagnostics.
    public ParseSnapshot parseWithDiagnostics(String revision, String text) {
        final String safeText = text == null ? "" : text;
        final String safeRevision = revision == null ? "" : revision;
        final Document doc = Document.parse(safeText);
        return projectDocument(safeRevision, doc);
    }

    /// Projects an already-parsed r2 {@link Document} (for example after incremental reparsing).
    public ParseSnapshot projectDocument(String revision, Document doc) {
        if (doc == null) {
            throw new IllegalArgumentException("doc must not be null");
        }
        final String safeRevision = revision == null ? "" : revision;
        final Map<String, SyntaxNode> embedsByAddress = new LinkedHashMap<String, SyntaxNode>();
        final Map<SyntaxNode, String> addressesByEmbed = new LinkedHashMap<SyntaxNode, String>();
        final List<WtiDocSection> sections = projectSections(
                doc.sections(), "0", embedsByAddress, addressesByEmbed);
        final WtiDoc projected = new WtiDoc(safeRevision, sections);
        final List<Diagnostic> diagnostics = doc.result().diagnostics();
        final List<String> formatted = formatDiagnostics(doc.result().source(), diagnostics);
        return new ParseSnapshot(
                doc,
                WtiDocResult.of(projected),
                diagnostics,
                formatted,
                embedsByAddress,
                addressesByEmbed);
    }

    private static List<WtiDocSection> projectSections(
            List<Section> sections,
            String parentAddress,
            Map<String, SyntaxNode> embedsByAddress,
            Map<SyntaxNode, String> addressesByEmbed) {
        final List<WtiDocSection> out = new ArrayList<WtiDocSection>(sections.size());
        for (int s = 0; s < sections.size(); s++) {
            final Section section = sections.get(s);
            final String sectionAddress = parentAddress + "." + s;
            final List<WtiDocRow> rows = new ArrayList<WtiDocRow>();
            final List<Row> srcRows = section.rows();
            for (int r = 0; r < srcRows.size(); r++) {
                final Row row = srcRows.get(r);
                final String rowAddress = sectionAddress + "." + r;
                rows.add(projectRow(row, rowAddress, embedsByAddress, addressesByEmbed));
            }
            out.add(new WtiDocSection(sectionAddress, rows));
        }
        return out;
    }

    private static WtiDocRow projectRow(
            Row row,
            String rowAddress,
            Map<String, SyntaxNode> embedsByAddress,
            Map<SyntaxNode, String> addressesByEmbed) {
        final List<WtiDocInline> items = new ArrayList<WtiDocInline>();
        final int bulletLevel = bulletLevelOf(row.bullet());
        if (row.isFold()) {
            items.add(new WtiDocUnsupported(rowAddress + ".0", "fold", "..."));
            return new WtiDocRow(rowAddress, items, bulletLevel);
        }
        final List<Inline> content = row.content();
        for (int i = 0; i < content.size(); i++) {
            final Inline inline = content.get(i);
            final String itemAddress = rowAddress + "." + i;
            if (inline instanceof Run) {
                final Run run = (Run) inline;
                items.add(new WtiDocPiece(itemAddress, run.text(), formatMaskOf(run)));
            } else if (inline instanceof Code) {
                final Code code = (Code) inline;
                items.add(new WtiDocCode(itemAddress, code.code()));
            } else if (inline instanceof CodeBlock) {
                final CodeBlock block = (CodeBlock) inline;
                final String header = block.language().isEmpty() ? "" : "[" + block.language() + "]\n";
                items.add(new WtiDocCode(itemAddress, header + block.code()));
            } else if (inline instanceof Link) {
                final Link link = (Link) inline;
                items.add(new WtiDocLink(itemAddress, link.target(), link.text(), link.isExternal()));
            } else if (inline instanceof Embed) {
                final Embed embed = (Embed) inline;
                embedsByAddress.put(itemAddress, embed.syntax());
                addressesByEmbed.put(embed.syntax(), itemAddress);
                final List<WtiDocSection> body = projectSections(
                        embed.body(), itemAddress + ".body", embedsByAddress, addressesByEmbed);
                items.add(new WtiDocEmbed(itemAddress, embed.label(), embed.isInline(), embed.isSmall(), body));
            } else if (inline instanceof Reference) {
                final Reference ref = (Reference) inline;
                if (ref.isQualified() && ref.link() != null) {
                    final Link refLink = ref.link();
                    final Quote refQuote = ref.quote();
                    items.add(new WtiDocPiece(
                            itemAddress + ".author",
                            "@" + ref.identifier() + ": ",
                            WtiDocFormat.BOLD));
                    if (refQuote != null) {
                        items.add(new WtiDocPiece(
                                itemAddress + ".quote",
                                "\u201c" + refQuote.text() + "\u201d ",
                                WtiDocFormat.ITALIC));
                    }
                    items.add(new WtiDocLink(
                            itemAddress + ".link",
                            refLink.target(),
                            refQuote != null ? ("\u2197 " + refLink.text()) : refLink.text(),
                            refLink.isExternal()));
                } else {
                    items.add(new WtiDocUnsupported(itemAddress, "reference", formatReference(ref)));
                }
            } else if (inline instanceof Quote) {
                final Quote quote = (Quote) inline;
                items.add(new WtiDocUnsupported(itemAddress, "quote", quote.text()));
            } else if (inline instanceof Command) {
                final Command command = (Command) inline;
                items.add(new WtiDocUnsupported(itemAddress, "command", formatCommand(command)));
            } else if (inline instanceof ErrorNode) {
                final ErrorNode err = (ErrorNode) inline;
                items.add(new WtiDocUnsupported(itemAddress, "error", err.source()));
            }
        }
        return new WtiDocRow(rowAddress, items, bulletLevel);
    }

    private static int bulletLevelOf(String bullet) {
        if (bullet == null) {
            return 0;
        }
        final String trimmed = bullet.trim();
        return trimmed.isEmpty() ? 0 : Math.max(1, trimmed.length());
    }

    private static int formatMaskOf(Run run) {
        int out = WtiDocFormat.PLAIN;
        if (run.has(FormatKind.BOLD)) {
            out |= WtiDocFormat.BOLD;
        }
        if (run.has(FormatKind.ITALIC)) {
            out |= WtiDocFormat.ITALIC;
        }
        if (run.has(FormatKind.UNDERLINE)) {
            out |= WtiDocFormat.UNDERLINE;
        }
        if (run.has(FormatKind.BIGGER)) {
            out |= WtiDocFormat.BIGGER;
        }
        if (run.has(FormatKind.SMALLER)) {
            out |= WtiDocFormat.SMALLER;
        }
        return out;
    }

    private static String formatReference(Reference ref) {
        final StringBuilder sb = new StringBuilder();
        sb.append('@').append(ref.identifier());
        if (ref.isQualified()) {
            sb.append(':');
            final Link link = ref.link();
            if (link != null) {
                sb.append(' ').append(link.text());
            }
            final Quote quote = ref.quote();
            if (quote != null) {
                sb.append(" \"").append(quote.text()).append('"');
            }
        }
        return sb.toString();
    }

    private static String formatCommand(Command command) {
        final StringBuilder sb = new StringBuilder();
        sb.append('/').append(command.name());
        final List<String> args = command.arguments();
        for (int i = 0; i < args.size(); i++) {
            sb.append(' ').append(args.get(i));
        }
        return sb.toString();
    }

    private static List<String> formatDiagnostics(String source, List<Diagnostic> diagnostics) {
        if (diagnostics == null || diagnostics.isEmpty()) {
            return Collections.emptyList();
        }
        final LineIndex index = new LineIndex(source == null ? "" : source);
        final List<String> out = new ArrayList<String>(diagnostics.size());
        for (int i = 0; i < diagnostics.size(); i++) {
            final Diagnostic d = diagnostics.get(i);
            final int start = Math.max(0, Math.min(d.span().start(), source == null ? 0 : source.length()));
            final int line = index.line(start) + 1;
            final int col = index.column(start) + 1;
            out.add(d.severity() + " line " + line + ":" + col + " " + d.code());
        }
        return out;
    }
}
