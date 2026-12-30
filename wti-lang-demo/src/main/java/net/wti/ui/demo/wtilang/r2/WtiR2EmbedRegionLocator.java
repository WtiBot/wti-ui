package net.wti.ui.demo.wtilang.r2;

import de.mocra.cy.lang.ast.Embed;
import de.mocra.cy.lang.ast.Inline;
import de.mocra.cy.lang.ast.Row;
import de.mocra.cy.lang.ast.Section;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.TextSpan;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocPath;
import net.wti.ui.demo.wtilang.editor.WtiEditableRegion;
import net.wti.ui.demo.wtilang.editor.WtiRegionLocator;
import net.wti.ui.demo.wtilang.editor.WtiRegionLookupResult;
import net.wti.ui.demo.wtilang.editor.WtiSourceSpan;

import java.util.ArrayList;
import java.util.List;

/// {@link WtiRegionLocator} backed directly by the lossless r2 AST spans.
///
/// Reads exact `outerSpan` and `bodySpan` from {@link Embed#span()} and its `EMBED_BODY`
/// child node without any regex or heuristic scanning. Fails closed (`UNMAPPED`) whenever
/// an embed is unclosed or lacks an `EMBED_BODY` node.
public final class WtiR2EmbedRegionLocator implements WtiRegionLocator {

    private final WtiR2DocSource docSource;

    public WtiR2EmbedRegionLocator() {
        this(new WtiR2DocSource());
    }

    public WtiR2EmbedRegionLocator(WtiR2DocSource docSource) {
        if (docSource == null) {
            throw new IllegalArgumentException("docSource must not be null");
        }
        this.docSource = docSource;
    }

    @Override
    public WtiRegionLookupResult locate(String documentId, String revision, String source, WtiDoc doc) {
        final String safeSource = source == null ? "" : source;
        final String safeDocId = documentId == null ? "" : documentId;
        final String safeRevision = revision == null ? "" : revision;
        final WtiR2DocSource.ParseSnapshot snapshot = docSource.parseWithDiagnostics(safeRevision, safeSource);
        final List<WtiEditableRegion> regions = new ArrayList<WtiEditableRegion>();
        final String failure = collectRegions(
                safeDocId,
                safeRevision,
                safeSource,
                snapshot.getDocument().sections(),
                "0",
                null,
                regions);
        if (failure != null) {
            return WtiRegionLookupResult.unmapped(failure);
        }
        return WtiRegionLookupResult.resolved(regions);
    }

    private static String collectRegions(
            String documentId,
            String revision,
            String source,
            List<Section> sections,
            String parentAddress,
            WtiDocPath parentPath,
            List<WtiEditableRegion> out) {
        for (int s = 0; s < sections.size(); s++) {
            final Section section = sections.get(s);
            final String sectionAddress = parentAddress + "." + s;
            final List<Row> rows = section.rows();
            for (int r = 0; r < rows.size(); r++) {
                final Row row = rows.get(r);
                final String rowAddress = sectionAddress + "." + r;
                if (row.isFold()) {
                    continue;
                }
                final List<Inline> content = row.content();
                for (int i = 0; i < content.size(); i++) {
                    final Inline inline = content.get(i);
                    if (!(inline instanceof Embed)) {
                        continue;
                    }
                    final Embed embed = (Embed) inline;
                    final String itemAddress = rowAddress + "." + i;
                    if (!embed.isClosed()) {
                        return "Unclosed embed '" + embed.label() + "' at " + itemAddress;
                    }
                    final SyntaxNode bodyNode = embed.syntax().firstChildNode(SyntaxKind.EMBED_BODY);
                    if (bodyNode == null) {
                        return "Embed '" + embed.label() + "' missing EMBED_BODY at " + itemAddress;
                    }
                    final TextSpan outer = embed.span();
                    final TextSpan body = bodyNode.span();
                    if (outer.start() < 0 || outer.end() > source.length()
                            || body.start() < outer.start() || body.end() > outer.end()) {
                        return "Invalid AST span for embed '" + embed.label() + "' at " + itemAddress;
                    }
                    final WtiDocPath path = buildPath(documentId, parentPath, embed.label());
                    final String bodyText = source.substring(body.start(), body.end());
                    out.add(new WtiEditableRegion(
                            documentId,
                            revision,
                            itemAddress,
                            path,
                            embed.label(),
                            embed.isInline(),
                            embed.isSmall(),
                            new WtiSourceSpan(outer.start(), outer.end()),
                            new WtiSourceSpan(body.start(), body.end()),
                            bodyText));
                    final String nestedFailure = collectRegions(
                            documentId,
                            revision,
                            source,
                            embed.body(),
                            itemAddress + ".body",
                            path,
                            out);
                    if (nestedFailure != null) {
                        return nestedFailure;
                    }
                }
            }
        }
        return null;
    }

    private static WtiDocPath buildPath(String documentId, WtiDocPath parentPath, String label) {
        final String encodedLabel = WtiDocPath.encode(label == null ? "" : label);
        if (parentPath == null) {
            return WtiDocPath.parse(WtiDocPath.encode(documentId) + "/" + encodedLabel);
        }
        return WtiDocPath.parse(parentPath.toString() + "/" + encodedLabel);
    }
}
