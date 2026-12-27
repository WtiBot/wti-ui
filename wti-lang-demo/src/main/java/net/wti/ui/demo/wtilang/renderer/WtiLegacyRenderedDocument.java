package net.wti.ui.demo.wtilang.renderer;

import com.badlogic.gdx.scenes.scene2d.Actor;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocInline;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocRow;
import net.wti.ui.components.wti.doc.WtiDocSection;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener;
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/// Live {@link WtiRenderedDocument} backed by a real {@link ObservingWtiDocPage} and the
/// projected {@link WtiDocResult} produced by the legacy parser adapter.
public final class WtiLegacyRenderedDocument implements WtiRenderedDocument {

    private final ObservingWtiDocPage page;
    private final WtiDocResult result;
    private final WtiDemoInteractionListener listener;
    private final List<WtiDocUnsupported> unsupportedNodes;
    private final Set<String> inlineEmbedAddresses;
    private final String revision;

    /// Creates a rendered document wrapper over the live page and parse outcome.
    ///
    /// @param page             live observing {@link net.wti.ui.components.wti.view.WtiDocPage}
    /// @param result           parse result backing this view
    /// @param listener         host listener wired to the page (null treated as {@link WtiDemoInteractionListener#NONE})
    /// @param unsupportedNodes unsupported/marker nodes collected recursively in source order
    /// @param revision         deterministic revision identifier passed to the parser
    public WtiLegacyRenderedDocument(
            ObservingWtiDocPage page,
            WtiDocResult result,
            WtiDemoInteractionListener listener,
            List<WtiDocUnsupported> unsupportedNodes,
            String revision) {
        if (page == null) {
            throw new IllegalArgumentException("page must not be null");
        }
        if (result == null) {
            throw new IllegalArgumentException("result must not be null");
        }
        this.page = page;
        this.result = result;
        this.listener = listener == null ? WtiDemoInteractionListener.NONE : listener;
        this.unsupportedNodes = unsupportedNodes == null
                ? Collections.<WtiDocUnsupported>emptyList()
                : Collections.unmodifiableList(new ArrayList<WtiDocUnsupported>(unsupportedNodes));
        this.inlineEmbedAddresses = result.isSuccess()
                ? collectInlineEmbedAddresses(result.getDoc())
                : Collections.<String>emptySet();
        this.revision = revision == null ? "" : revision;
    }

    /// Recursively collects every {@link WtiDocUnsupported} node in source order across
    /// top-level sections and inside every {@link WtiDocEmbed} body (including nested embeds).
    ///
    /// @param doc projected document, or null
    /// @return unmodifiable list of unsupported nodes in source order
    public static List<WtiDocUnsupported> collectUnsupported(WtiDoc doc) {
        final List<WtiDocUnsupported> collected = new ArrayList<WtiDocUnsupported>();
        if (doc != null) {
            collectFromSections(doc.getSections(), collected);
        }
        return Collections.unmodifiableList(collected);
    }

    private static void collectFromSections(List<WtiDocSection> sections, List<WtiDocUnsupported> out) {
        for (WtiDocSection section : sections) {
            for (WtiDocRow row : section.getRows()) {
                collectFromItems(row.getItems(), out);
            }
        }
    }

    private static void collectFromItems(List<WtiDocInline> items, List<WtiDocUnsupported> out) {
        for (WtiDocInline item : items) {
            if (item instanceof WtiDocUnsupported) {
                out.add((WtiDocUnsupported) item);
            } else if (item instanceof WtiDocEmbed) {
                collectFromSections(((WtiDocEmbed) item).getBody(), out);
            }
        }
    }

    private static Set<String> collectInlineEmbedAddresses(WtiDoc doc) {
        final Set<String> collected = new LinkedHashSet<String>();
        if (doc != null) {
            collectInlineFromSections(doc.getSections(), collected);
        }
        return Collections.unmodifiableSet(collected);
    }

    private static void collectInlineFromSections(List<WtiDocSection> sections, Set<String> out) {
        for (WtiDocSection section : sections) {
            for (WtiDocRow row : section.getRows()) {
                for (WtiDocInline item : row.getItems()) {
                    if (item instanceof WtiDocEmbed) {
                        final WtiDocEmbed embed = (WtiDocEmbed) item;
                        if (embed.isInline()) {
                            out.add(embed.getAddress());
                            collectInlineFromSections(embed.getBody(), out);
                        }
                    }
                }
            }
        }
    }

    /// @return the deterministic revision identifier sent to the parser for this render
    public String getRevision() {
        return revision;
    }

    /// @return the host listener bound to this rendered document
    public WtiDemoInteractionListener getListener() {
        return listener;
    }

    @Override
    public Actor getActor() {
        return page;
    }

    @Override
    public boolean isSuccess() {
        return result.isSuccess();
    }

    @Override
    public WtiDoc getDocument() {
        return result.isSuccess() ? result.getDoc() : null;
    }

    @Override
    public WtiDocFailure getFailure() {
        return result.isSuccess() ? null : result.getFailure();
    }

    @Override
    public List<WtiDocUnsupported> getUnsupportedNodes() {
        return unsupportedNodes;
    }

    @Override
    public List<String> getOpenEmbedAddresses() {
        return page.getViewState().snapshot();
    }

    @Override
    public boolean toggleEmbed(String address) {
        if (address == null || !result.isSuccess() || !inlineEmbedAddresses.contains(address)) {
            return false;
        }
        page.toggle(address);
        // Query live state after rebuild so empty embeds that auto-close report false.
        return page.getViewState().isOpen(address);
    }

    @Override
    public void collapseAll() {
        final List<String> openSnapshot = page.getViewState().snapshot();
        if (openSnapshot.isEmpty()) {
            return;
        }
        for (String address : openSnapshot) {
            page.getViewState().close(address);
        }
        page.rebuild();
    }

    @Override
    public void jumpTo(String address) {
        page.jumpTo(address);
    }

    @Override
    public String getStatusSummary() {
        if (!result.isSuccess()) {
            return formatFailureSummary(result.getFailure());
        }
        if (!unsupportedNodes.isEmpty()) {
            final Set<String> uniqueKinds = new LinkedHashSet<String>();
            for (WtiDocUnsupported node : unsupportedNodes) {
                uniqueKinds.add(node.getKind());
            }
            return "Parsed (wti-legacy) with " + unsupportedNodes.size()
                    + " unsupported/marker node(s): " + String.join(", ", uniqueKinds) + ".";
        }
        return "Parsed cleanly (wti-legacy).";
    }

    private static String formatFailureSummary(WtiDocFailure failure) {
        final int line = failure == null ? 0 : failure.getLine();
        final int column = failure == null ? 0 : failure.getColumn();
        final String message = failure == null ? "" : failure.getMessage();
        final StringBuilder out = new StringBuilder();
        out.append("Parse failed");
        if (line > 0 && column > 0) {
            out.append(" (line ").append(line).append(", col ").append(column).append(")");
        } else if (line > 0) {
            out.append(" (line ").append(line).append(")");
        } else if (column > 0) {
            out.append(" (col ").append(column).append(")");
        }
        out.append(": ").append(message).append(" \u2014 showing raw source verbatim.");
        return out.toString();
    }
}
