package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.TextSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.BlockNode;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.EmbedEntry;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineLinkSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineStyleSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.JustExitedSide;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.SliceItem;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// Projects an authoritative r2 {@link ParseResult} into recursive {@link BlockNode} slices
/// plus zero-width-drift {@link InlineStyleSpan} metadata.
///
/// Key P1 invariant: ALWAYS emits an editable text slice before every embed (even empty)
/// and after the last embed (even empty), so every embed boundary — including offset 0,
/// EOF after `}}`, and adjacent embeds — always has a real focusable text block.
public final class WtiBlockTreeProjector {

    private WtiBlockTreeProjector() {
    }

    public static BlockNode buildRoot(
            ParseResult parseResult,
            Map<SyntaxNode, Long> idsByEmbed,
            Set<Long> openEmbedIds,
            long activeEmbedId,
            long justExitedEmbedId,
            JustExitedSide justExitedSide,
            List<Diagnostic> diagnostics) {
        final String source = parseResult.source();
        return buildBlock(
                parseResult.root(),
                "root",
                0L,
                0,
                source.length(),
                0,
                idsByEmbed,
                openEmbedIds,
                activeEmbedId,
                justExitedEmbedId,
                justExitedSide,
                diagnostics);
    }

    public static List<InlineLinkSpan> collectLinkSpans(SyntaxNode root) {
        final List<InlineLinkSpan> out = new ArrayList<InlineLinkSpan>();
        walkLinks(root, out);
        return out;
    }

    public static List<InlineStyleSpan> collectStyleSpans(SyntaxNode root) {
        final List<InlineStyleSpan> out = new ArrayList<InlineStyleSpan>();
        walkStyles(root, out);
        return out;
    }

    private static BlockNode buildBlock(
            SyntaxNode root,
            String blockId,
            long ownerEmbedId,
            int rangeStart,
            int rangeEnd,
            int depth,
            Map<SyntaxNode, Long> idsByEmbed,
            Set<Long> openEmbedIds,
            long activeEmbedId,
            long justExitedEmbedId,
            JustExitedSide justExitedSide,
            List<Diagnostic> diagnostics) {
        final List<SyntaxNode> directEmbeds = new ArrayList<SyntaxNode>();
        collectDirectEmbedsInRange(root, rangeStart, rangeEnd, ownerEmbedId, idsByEmbed, directEmbeds);

        final List<SliceItem> slices = new ArrayList<SliceItem>();
        int cursor = rangeStart;
        int textSeg = 0;
        for (int i = 0; i < directEmbeds.size(); i++) {
            final SyntaxNode embedNode = directEmbeds.get(i);
            final int eStart = Math.max(rangeStart, embedNode.offset());
            final int eEnd = Math.min(rangeEnd, embedNode.endOffset());
            if (eStart < cursor) {
                continue;
            }
            // Always emit a focusable editable slice BEFORE every embed (even when empty).
            slices.add(SliceItem.text(blockId + ":t" + textSeg++, cursor, eStart));

            final Long idObj = idsByEmbed.get(embedNode);
            final long id = idObj == null ? -1L : idObj.longValue();
            final TextSpan body = WtiParserContextHelper.embedBodySpan(embedNode);
            final boolean expanded = id > 0 && openEmbedIds.contains(id);
            final boolean focused = id > 0 && id == activeEmbedId;
            final boolean exited = id > 0 && id == justExitedEmbedId;
            final boolean hasDiag = hasDiagnosticInRange(diagnostics, eStart, eEnd);
            final BlockNode bodyBlock = expanded && body != null
                    ? buildBlock(
                            root,
                            "embed:" + id + ":body",
                            id,
                            body.start(),
                            body.end(),
                            depth + 1,
                            idsByEmbed,
                            openEmbedIds,
                            activeEmbedId,
                            justExitedEmbedId,
                            justExitedSide,
                            diagnostics)
                    : null;
            slices.add(SliceItem.embed(new EmbedEntry(
                    id,
                    depth + 1,
                    eStart,
                    eEnd,
                    body == null ? eEnd : body.start(),
                    body == null ? eEnd : body.end(),
                    WtiParserContextHelper.rawLabelText(embedNode),
                    WtiParserContextHelper.variantOf(embedNode),
                    embedNode.firstChildToken(SyntaxKind.RBRACE) != null,
                    expanded,
                    focused,
                    exited,
                    exited ? justExitedSide : null,
                    hasDiag,
                    bodyBlock)));
            cursor = eEnd;
        }
        // Always emit a trailing focusable editable slice AFTER the last embed (even when empty).
        slices.add(SliceItem.text(blockId + ":t" + textSeg, cursor, rangeEnd));
        return new BlockNode(blockId, ownerEmbedId, rangeStart, rangeEnd, slices);
    }

    private static void collectDirectEmbedsInRange(
            SyntaxNode node,
            int rangeStart,
            int rangeEnd,
            long ownerEmbedId,
            Map<SyntaxNode, Long> idsByEmbed,
            List<SyntaxNode> out) {
        if (node.kind() == SyntaxKind.EMBED) {
            final Long id = idsByEmbed.get(node);
            if (id != null && id.longValue() != ownerEmbedId
                    && node.offset() >= rangeStart && node.endOffset() <= rangeEnd) {
                out.add(node);
                return;
            }
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (!(el instanceof SyntaxNode)) {
                continue;
            }
            final SyntaxNode child = (SyntaxNode) el;
            if (child.endOffset() < rangeStart || child.offset() > rangeEnd) {
                continue;
            }
            collectDirectEmbedsInRange(child, rangeStart, rangeEnd, ownerEmbedId, idsByEmbed, out);
        }
    }

    private static boolean hasDiagnosticInRange(List<Diagnostic> diagnostics, int start, int end) {
        if (diagnostics == null) {
            return false;
        }
        for (int i = 0; i < diagnostics.size(); i++) {
            final TextSpan s = diagnostics.get(i).span();
            if (s.start() < end && s.end() > start) {
                return true;
            }
        }
        return false;
    }

    private static void walkLinks(SyntaxNode node, List<InlineLinkSpan> out) {
        if (node.kind() == SyntaxKind.LINK) {
            final boolean external = node.firstChildToken(SyntaxKind.URL) != null;
            out.add(new InlineLinkSpan(node.offset(), node.endOffset(), external));
            return;
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (el instanceof SyntaxNode) {
                walkLinks((SyntaxNode) el, out);
            }
        }
    }

    private static void walkStyles(SyntaxNode node, List<InlineStyleSpan> out) {
        final SyntaxKind kind = node.kind();
        if (kind == SyntaxKind.LINK) {
            final boolean external = node.firstChildToken(SyntaxKind.URL) != null;
            out.add(new InlineStyleSpan(
                    external ? InlineStyleSpan.Kind.EXTERNAL_URL : InlineStyleSpan.Kind.LINK,
                    node.offset(),
                    node.endOffset()));
            return;
        }
        if (kind == SyntaxKind.CODE || kind == SyntaxKind.CODE_BLOCK) {
            out.add(new InlineStyleSpan(InlineStyleSpan.Kind.CODE, node.offset(), node.endOffset()));
            return;
        }
        if (kind == SyntaxKind.REFERENCE) {
            int prefixEnd = node.endOffset();
            final List<SyntaxElement> children = node.children();
            for (int i = 0; i < children.size(); i++) {
                final SyntaxElement el = children.get(i);
                if (el.kind() == SyntaxKind.LINK || el.kind() == SyntaxKind.QUOTE) {
                    if (el.offset() < prefixEnd) {
                        prefixEnd = el.offset();
                    }
                    break;
                }
            }
            if (prefixEnd > node.offset()) {
                out.add(new InlineStyleSpan(InlineStyleSpan.Kind.REFERENCE, node.offset(), prefixEnd));
            }
            for (int i = 0; i < children.size(); i++) {
                final SyntaxElement el = children.get(i);
                if (el instanceof SyntaxNode) {
                    final SyntaxNode child = (SyntaxNode) el;
                    if (child.kind() == SyntaxKind.LINK) {
                        final boolean external = child.firstChildToken(SyntaxKind.URL) != null;
                        out.add(new InlineStyleSpan(
                                external ? InlineStyleSpan.Kind.EXTERNAL_URL : InlineStyleSpan.Kind.LINK,
                                child.offset(),
                                child.endOffset()));
                    } else if (child.kind() == SyntaxKind.QUOTE) {
                        out.add(new InlineStyleSpan(
                                InlineStyleSpan.Kind.CITATION_QUOTE,
                                child.offset(),
                                child.endOffset()));
                    }
                }
            }
            return;
        }
        if (kind == SyntaxKind.HEADING) {
            out.add(new InlineStyleSpan(InlineStyleSpan.Kind.HEADING, node.offset(), node.endOffset()));
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (el instanceof SyntaxNode) {
                walkStyles((SyntaxNode) el, out);
            } else if (el.kind() == SyntaxKind.FORMAT_RUN) {
                out.add(new InlineStyleSpan(InlineStyleSpan.Kind.FORMAT_MARK, el.offset(), el.endOffset()));
            }
        }
    }
}
