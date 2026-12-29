package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.parse.Reparser;
import de.mocra.cy.lang.parse.TextEdit;
import de.mocra.cy.lang.syntax.GreenElement;
import de.mocra.cy.lang.syntax.GreenNode;
import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import de.mocra.cy.lang.syntax.SyntaxToken;
import de.mocra.cy.lang.syntax.TextSpan;
import net.wti.ui.components.wti.doc.WtiDocPath;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.BreadcrumbEntry;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.JustExitedSide;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/// Tracks stable embed identities across incremental reparses, expanded/open section IDs,
/// active focus nesting stack, and lingering {@code JUST_EXITED} state.
final class WtiEmbedFocusTracker {

    static final long ROOT_EMBED_ID = 0L;

    private long nextEmbedId = 1L;
    private Map<Long, SyntaxNode> embedsById = new LinkedHashMap<Long, SyntaxNode>();
    private Map<SyntaxNode, Long> idsByEmbed = new LinkedHashMap<SyntaxNode, Long>();
    private final Set<Long> openEmbedIds = new LinkedHashSet<Long>();
    private final List<Long> focusStackIds = new ArrayList<Long>();
    private long justExitedEmbedId = -1L;
    private JustExitedSide justExitedSide;

    void reset(ParseResult parseResult) {
        this.nextEmbedId = 1L;
        this.openEmbedIds.clear();
        this.focusStackIds.clear();
        this.justExitedEmbedId = -1L;
        this.justExitedSide = null;
        reindexFresh(parseResult);
    }

    void reindexFresh(ParseResult parseResult) {
        reindex(parseResult, Collections.<Long>emptyList());
    }

    private void reindex(ParseResult parseResult, List<Long> savedIds) {
        embedsById = new LinkedHashMap<Long, SyntaxNode>();
        idsByEmbed = new LinkedHashMap<SyntaxNode, Long>();
        if (parseResult != null) {
            collectEmbeds(parseResult.root(), savedIds);
        }
    }

    /// Tracks surviving embeds via {@link Reparser.Reparse#track(SyntaxNode)} and returns true
    /// if the embed count or open set changed.
    boolean trackAndReindex(Reparser.Reparse reparse, ParseResult newResult, int caretOffset) {
        final int oldEmbedCount = embedsById.size();
        final Set<Long> oldOpenIds = new LinkedHashSet<Long>(openEmbedIds);

        final Map<SyntaxNode, Long> trackedNewNodeToId = new LinkedHashMap<SyntaxNode, Long>();
        for (Map.Entry<Long, SyntaxNode> entry : embedsById.entrySet()) {
            final Long id = entry.getKey();
            final SyntaxNode tracked = reparse.track(entry.getValue());
            if (tracked != null && tracked.kind() == SyntaxKind.EMBED && !trackedNewNodeToId.containsKey(tracked)) {
                trackedNewNodeToId.put(tracked, id);
            }
        }

        final Map<SyntaxNode, Long> finalByNode = new LinkedHashMap<SyntaxNode, Long>();
        final Map<Long, SyntaxNode> finalById = new LinkedHashMap<Long, SyntaxNode>();
        assignTrackedOrNew(newResult.root(), trackedNewNodeToId, finalById, finalByNode);

        this.embedsById = finalById;
        this.idsByEmbed = finalByNode;

        openEmbedIds.retainAll(finalById.keySet());
        for (int i = focusStackIds.size() - 1; i >= 0; i--) {
            if (!finalById.containsKey(focusStackIds.get(i))) {
                focusStackIds.remove(i);
            }
        }
        if (justExitedEmbedId > 0 && !finalById.containsKey(justExitedEmbedId)) {
            clearJustExited();
        }
        // Fallback: if tracking dropped an open embed while caret stayed inside an embed body,
        // keep that enclosing embed open so focus is never lost.
        if (!oldOpenIds.isEmpty() && openEmbedIds.isEmpty()) {
            final SyntaxNode enclosing = WtiParserContextHelper.findEnclosingEmbedForBody(newResult, caretOffset);
            if (enclosing != null) {
                final Long id = finalByNode.get(enclosing);
                if (id != null) {
                    openAndFocus(id);
                }
            }
        }
        syncFocusStackWithCaret(newResult, caretOffset);
        return oldEmbedCount != embedsById.size() || !oldOpenIds.equals(openEmbedIds);
    }

    void syncFocusStackWithCaret(ParseResult parseResult, int caretOffset) {
        focusStackIds.clear();
        final String source = parseResult == null ? "" : parseResult.source();
        if (source.isEmpty()) {
            return;
        }
        final int probe = Math.max(0, Math.min(caretOffset, source.length() - 1));
        final List<SyntaxNode> ancestors = parseResult.root().ancestorsAtOrEnd(probe);
        for (int i = 0; i < ancestors.size(); i++) {
            final SyntaxNode n = ancestors.get(i);
            if (n.kind() != SyntaxKind.EMBED) {
                continue;
            }
            final TextSpan body = WtiParserContextHelper.embedBodySpan(n);
            final Long id = idsByEmbed.get(n);
            if (id == null || !openEmbedIds.contains(id)) {
                break;
            }
            if (body != null && caretOffset >= body.start() && caretOffset <= body.end()) {
                focusStackIds.add(id);
            }
        }
    }

    long activeEmbedId() {
        return focusStackIds.isEmpty() ? ROOT_EMBED_ID : focusStackIds.get(focusStackIds.size() - 1);
    }

    long outermostEmbedId() {
        return focusStackIds.isEmpty() ? ROOT_EMBED_ID : focusStackIds.get(0);
    }

    long getJustExitedEmbedId() {
        return justExitedEmbedId;
    }

    JustExitedSide getJustExitedSide() {
        return justExitedSide;
    }

    Map<SyntaxNode, Long> getIdsByEmbed() {
        return idsByEmbed;
    }

    Set<Long> getOpenEmbedIds() {
        return openEmbedIds;
    }

    SyntaxNode getEmbed(long embedId) {
        return embedsById.get(embedId);
    }

    /// A closed section's own label remains actionable. Its descendants are hidden.
    SyntaxNode getVisibleEmbed(long embedId) {
        final SyntaxNode node = embedsById.get(embedId);
        if (node == null) {
            return null;
        }
        for (SyntaxNode parent = parentEmbed(node); parent != null; parent = parentEmbed(parent)) {
            if (!openEmbedIds.contains(idsByEmbed.get(parent))) {
                return null;
            }
        }
        return node;
    }

    Long getIdForNode(SyntaxNode node) {
        return node == null ? null : idsByEmbed.get(node);
    }

    boolean isOpen(long embedId) {
        return openEmbedIds.contains(embedId);
    }

    boolean isCaretInsideEmbedBody(long embedId, int caretOffset) {
        final SyntaxNode node = embedsById.get(embedId);
        final TextSpan body = WtiParserContextHelper.embedBodySpan(node);
        return body != null && caretOffset >= body.start() && caretOffset <= body.end();
    }

    /// An input edit outside the lingering box will collapse it only if accepted.
    long pendingClosure(int caretOffset) {
        return justExitedEmbedId > 0 && !isCaretInsideEmbedBody(justExitedEmbedId, caretOffset)
                ? justExitedEmbedId : ROOT_EMBED_ID;
    }

    void clearJustExited() {
        justExitedEmbedId = -1L;
        justExitedSide = null;
    }

    void openAndFocus(long embedId) {
        openEmbedIds.add(embedId);
        focusStackIds.remove(embedId);
        focusStackIds.add(embedId);
    }

    void openAndFocusEnclosing(ParseResult parseResult, int bodyCaret) {
        final SyntaxNode embedNode = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, bodyCaret);
        if (embedNode != null) {
            final Long id = idsByEmbed.get(embedNode);
            if (id != null) {
                openAndFocus(id);
            }
        }
    }

    void collapse(long embedId) {
        openEmbedIds.remove(embedId);
        openEmbedIds.removeIf(id -> getVisibleEmbed(id) == null);
        focusStackIds.retainAll(openEmbedIds);
        if (!openEmbedIds.contains(justExitedEmbedId)) {
            clearJustExited();
        }
    }

    void markExited(long embedId, JustExitedSide side) {
        focusStackIds.remove(embedId);
        justExitedEmbedId = embedId;
        justExitedSide = side;
    }

    void clearOpenAndFocus() {
        openEmbedIds.clear();
        focusStackIds.clear();
        clearJustExited();
    }

    void clearFocusStack() {
        focusStackIds.clear();
        clearJustExited();
    }

    /// Re-enters lingering `JUST_EXITED` box on Left/Up (bottom) or Right/Down (top); returns -1 otherwise.
    int resolveJustExitedReentryCaret(WtiLiveEditorSession.Direction direction, int caretOffset) {
        if (justExitedEmbedId <= 0) {
            return -1;
        }
        final SyntaxNode exited = embedsById.get(justExitedEmbedId);
        final TextSpan body = WtiParserContextHelper.embedBodySpan(exited);
        if (exited == null || body == null) {
            return -1;
        }
        if (justExitedSide == JustExitedSide.AFTER_BOTTOM
                && (direction == WtiLiveEditorSession.Direction.LEFT
                || direction == WtiLiveEditorSession.Direction.UP)
                && caretOffset == exited.endOffset()) {
            clearJustExited();
            openAndFocus(idsByEmbed.get(exited));
            return body.end();
        }
        if (justExitedSide == JustExitedSide.BEFORE_TOP
                && (direction == WtiLiveEditorSession.Direction.RIGHT
                || direction == WtiLiveEditorSession.Direction.DOWN)
                && caretOffset == exited.offset()) {
            clearJustExited();
            openAndFocus(idsByEmbed.get(exited));
            return body.start();
        }
        return -1;
    }

    /// Steps across an expanded embed boundary when moving left/right; returns -1 if not crossing.
    int resolveStepAcrossExpandedEmbedCaret(int caretOffset, boolean movingLeft) {
        final long activeId = activeEmbedId();
        if (activeId > 0) {
            final SyntaxNode active = embedsById.get(activeId);
            final TextSpan body = WtiParserContextHelper.embedBodySpan(active);
            if (active != null && body != null) {
                if (movingLeft && caretOffset == body.start()) {
                    return active.offset();
                }
                if (!movingLeft && caretOffset == body.end()) {
                    return active.endOffset();
                }
            }
        }
        for (Long id : openEmbedIds) {
            final SyntaxNode node = embedsById.get(id);
            final TextSpan body = WtiParserContextHelper.embedBodySpan(node);
            if (node == null || body == null) {
                continue;
            }
            if (movingLeft && caretOffset == node.endOffset()) {
                return body.end();
            }
            if (!movingLeft && caretOffset == node.offset()) {
                return body.start();
            }
        }
        return -1;
    }

    /// A closed anchor is one visible unit; an open one exposes only its body.
    int resolveVisibleHorizontalCaret(int target, boolean movingLeft) {
        int visible = target;
        for (Map.Entry<Long, SyntaxNode> entry : embedsById.entrySet()) {
            final SyntaxNode node = entry.getValue();
            if (target <= node.offset() || target >= node.endOffset()) {
                continue;
            }
            final TextSpan body = openEmbedIds.contains(entry.getKey())
                    ? WtiParserContextHelper.embedBodySpan(node) : null;
            if (body == null || target < body.start()) {
                visible = movingLeft ? Math.min(visible, node.offset())
                        : Math.max(visible, body == null ? node.endOffset() : body.start());
            } else if (target > body.end()) {
                visible = movingLeft ? Math.min(visible, body.end()) : Math.max(visible, node.endOffset());
            }
        }
        return visible;
    }

    /// A collapsed embed is atomic for deletion, and only an explicit containing
    /// selection may remove it. Touching its boundary does not overlap it.
    boolean deletionWouldCutClosedEmbed(int start, int end, boolean explicitSelection) {
        for (Map.Entry<Long, SyntaxNode> entry : embedsById.entrySet()) {
            final SyntaxNode node = entry.getValue();
            if (!openEmbedIds.contains(entry.getKey()) && start < node.endOffset() && end > node.offset()
                    && (!explicitSelection || start > node.offset() || end < node.endOffset())) {
                return true;
            }
        }
        return false;
    }

    /// Edits are disjoint and in original-source order. Adjoining changes can change how
    /// the parser reads an untouched section (for example by escaping its opener).
    boolean preservesClosedEmbeds(List<TextEdit> edits, boolean explicitSelection, long closingId,
                                  Supplier<ParseResult> candidate) {
        ParseResult parsed = null;
        for (Map.Entry<Long, SyntaxNode> entry : embedsById.entrySet()) {
            if (entry.getKey() != closingId && openEmbedIds.contains(entry.getKey())) {
                continue;
            }
            final SyntaxNode old = entry.getValue();
            int shift = 0;
            boolean fullyReplaced = false;
            for (TextEdit edit : edits) {
                if (edit.end() <= old.offset()) {
                    shift += edit.delta();
                } else if (edit.start() >= old.endOffset()) {
                    break;
                } else if (explicitSelection && edit.start() <= old.offset() && edit.end() >= old.endOffset()) {
                    fullyReplaced = true;
                    break;
                } else {
                    return false;
                }
            }
            if (fullyReplaced) {
                continue;
            }
            if (parsed == null) {
                parsed = candidate.get();
            }
            boolean preserved = false;
            final int start = old.offset() + shift;
            final int end = old.endOffset() + shift;
            for (SyntaxNode next : parsed.root().ancestorsAt(start)) {
                if (next.kind() == SyntaxKind.EMBED && next.offset() == start && next.endOffset() == end
                        && old.text().equals(next.text()) && sameShape(old.green(), next.green())
                        && sameEnclosingEmbeds(old, next, edits)) {
                    preserved = true;
                    break;
                }
            }
            if (!preserved) {
                return false;
            }
        }
        return true;
    }

    /// Compare the surviving opener tokens along the entire enclosing path. Matching
    /// labels or depth would let a newly inserted sibling take over a closed child.
    private static boolean sameEnclosingEmbeds(SyntaxNode old, SyntaxNode next, List<TextEdit> edits) {
        SyntaxNode before = parentEmbed(old);
        SyntaxNode after = parentEmbed(next);
        while (before != null && after != null) {
            final SyntaxToken oldBrace = before.firstChildToken(SyntaxKind.LBRACE);
            final SyntaxToken newBrace = after.firstChildToken(SyntaxKind.LBRACE);
            if (oldBrace == null || newBrace == null
                    || mappedOffset(before.offset(), edits) != after.offset()
                    || mappedOffset(oldBrace.offset(), edits) != newBrace.offset()) {
                return false;
            }
            before = parentEmbed(before);
            after = parentEmbed(after);
        }
        return before == null && after == null;
    }

    private static SyntaxNode parentEmbed(SyntaxNode node) {
        for (SyntaxNode parent = node.parent(); parent != null; parent = parent.parent()) {
            if (parent.kind() == SyntaxKind.EMBED) {
                return parent;
            }
        }
        return null;
    }

    /// An overwritten token has no surviving position, even if the replacement looks identical.
    private static int mappedOffset(int offset, List<TextEdit> edits) {
        int mapped = offset;
        for (TextEdit edit : edits) {
            if (edit.start() > offset) {
                break;
            }
            if (edit.end() > offset) {
                return -1;
            }
            mapped += edit.delta();
        }
        return mapped;
    }

    private static boolean sameShape(GreenElement first, GreenElement second) {
        if (first.kind() != second.kind() || first.width() != second.width()) {
            return false;
        }
        if (first instanceof GreenNode) {
            final GreenNode a = (GreenNode) first;
            final GreenNode b = (GreenNode) second;
            if (a.childCount() != b.childCount()) {
                return false;
            }
            for (int index = 0; index < a.childCount(); index++) {
                if (!sameShape(a.child(index), b.child(index))) {
                    return false;
                }
            }
        }
        return true;
    }

    boolean replacementWouldEditHiddenOrStructuralText(int start, int end) {
        for (Map.Entry<Long, SyntaxNode> entry : embedsById.entrySet()) {
            final SyntaxNode node = entry.getValue();
            if (start < node.endOffset() && end > node.offset()) {
                if (!openEmbedIds.contains(entry.getKey())
                        || (!contains(WtiParserContextHelper.embedBodySpan(node), start, end)
                            && !contains(WtiParserContextHelper.labelSpan(node), start, end))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean contains(TextSpan span, int start, int end) {
        return span != null && start >= span.start() && end <= span.end();
    }

    boolean expandEnclosingEmbedsForOffset(ParseResult parseResult, int offset) {
        if (parseResult == null || parseResult.source().isEmpty()) {
            return false;
        }
        boolean expandedAny = false;
        final int probe = Math.max(0, Math.min(offset, parseResult.source().length() - 1));
        final List<SyntaxNode> ancestors = parseResult.root().ancestorsAtOrEnd(probe);
        for (int i = 0; i < ancestors.size(); i++) {
            final SyntaxNode n = ancestors.get(i);
            if (n.kind() == SyntaxKind.EMBED) {
                final Long id = idsByEmbed.get(n);
                if (id != null && openEmbedIds.add(id)) {
                    expandedAny = true;
                }
            }
        }
        return expandedAny;
    }

    List<String> collectSectionLabels() {
        final List<String> out = new ArrayList<String>();
        for (SyntaxNode node : embedsById.values()) {
            final String label = WtiParserContextHelper.rawLabelText(node);
            if (!label.isEmpty() && !out.contains(label)) {
                out.add(label);
            }
        }
        return out;
    }

    List<BreadcrumbEntry> buildFocusTrail() {
        if (focusStackIds.isEmpty()) {
            return Collections.emptyList();
        }
        final List<BreadcrumbEntry> out = new ArrayList<BreadcrumbEntry>(focusStackIds.size());
        for (int i = 0; i < focusStackIds.size(); i++) {
            final Long id = focusStackIds.get(i);
            final SyntaxNode node = embedsById.get(id);
            if (node != null) {
                out.add(new BreadcrumbEntry(
                        id.longValue(),
                        WtiParserContextHelper.rawLabelText(node),
                        WtiParserContextHelper.variantOf(node)));
            }
        }
        return out;
    }

    /// Computes the canonical {@link WtiDocPath} (option A: `docId/Parent%20Label/Child~2`)
    /// using actual sibling embed labels at each ancestor depth in `parseResult`.
    String buildCanonicalDocPath(String documentId, ParseResult parseResult) {
        final String safeDoc = (documentId == null || documentId.isEmpty()) ? "untitled" : documentId;
        if (focusStackIds.isEmpty() || parseResult == null) {
            return safeDoc;
        }
        try {
            final List<WtiDocPath.Step> steps = new ArrayList<WtiDocPath.Step>(focusStackIds.size());
            SyntaxNode parentNode = parseResult.root();
            for (int i = 0; i < focusStackIds.size(); i++) {
                final Long targetId = focusStackIds.get(i);
                final SyntaxNode targetNode = embedsById.get(targetId);
                if (targetNode == null) {
                    break;
                }
                final List<SyntaxNode> siblings = new ArrayList<SyntaxNode>();
                collectDirectEmbeds(parentNode, targetNode == parentNode ? -1L : getEmbedIdOrNeg(parentNode), siblings);
                final List<String> labels = new ArrayList<String>(siblings.size());
                int targetIdx = -1;
                for (int s = 0; s < siblings.size(); s++) {
                    final SyntaxNode sib = siblings.get(s);
                    labels.add(WtiParserContextHelper.rawLabelText(sib));
                    if (sib == targetNode) {
                        targetIdx = s;
                    }
                }
                if (targetIdx >= 0) {
                    steps.add(WtiDocPath.stepsFor(labels).get(targetIdx));
                } else {
                    steps.add(new WtiDocPath.Step(WtiParserContextHelper.rawLabelText(targetNode), 0));
                }
                parentNode = targetNode;
            }
            return new WtiDocPath(safeDoc, steps).toString();
        } catch (IllegalArgumentException ignored) {
            return safeDoc;
        }
    }

    private long getEmbedIdOrNeg(SyntaxNode node) {
        final Long id = idsByEmbed.get(node);
        return id == null ? -1L : id.longValue();
    }

    private void collectDirectEmbeds(SyntaxNode node, long skipId, List<SyntaxNode> out) {
        if (node == null) {
            return;
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (!(el instanceof SyntaxNode)) {
                continue;
            }
            final SyntaxNode child = (SyntaxNode) el;
            if (child.kind() == SyntaxKind.EMBED) {
                final Long id = idsByEmbed.get(child);
                if (id == null || id.longValue() != skipId) {
                    out.add(child);
                    continue;
                }
            }
            collectDirectEmbeds(child, skipId, out);
        }
    }

    List<Long> snapshotOpenIds() {
        return new ArrayList<Long>(openEmbedIds);
    }

    List<Long> snapshotFocusIds() {
        return new ArrayList<Long>(focusStackIds);
    }

    void restoreFromUndo(
            ParseResult parseResult,
            List<Long> savedIds,
            List<Long> savedOpenIds,
            List<Long> savedFocusIds,
            long savedJustExitedId,
            JustExitedSide savedJustExitedSide) {
        // This is the frame's exact source. Both indexers walk it in preorder, including closed
        // descendants. Keep the allocator ahead of IDs issued even on abandoned redo branches.
        reindex(parseResult, savedIds);
        this.openEmbedIds.clear();
        for (int i = 0; i < savedOpenIds.size(); i++) {
            final Long id = savedOpenIds.get(i);
            if (embedsById.containsKey(id)) {
                openEmbedIds.add(id);
            }
        }
        this.focusStackIds.clear();
        for (int i = 0; i < savedFocusIds.size(); i++) {
            final Long id = savedFocusIds.get(i);
            if (embedsById.containsKey(id)) {
                focusStackIds.add(id);
            }
        }
        this.justExitedEmbedId = embedsById.containsKey(savedJustExitedId) ? savedJustExitedId : -1L;
        this.justExitedSide = this.justExitedEmbedId > 0 ? savedJustExitedSide : null;
    }

    private void collectEmbeds(SyntaxNode node, List<Long> savedIds) {
        if (node.kind() == SyntaxKind.EMBED) {
            final int index = embedsById.size();
            final long id = index < savedIds.size() ? savedIds.get(index) : nextEmbedId++;
            embedsById.put(id, node);
            idsByEmbed.put(node, id);
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (el instanceof SyntaxNode) {
                collectEmbeds((SyntaxNode) el, savedIds);
            }
        }
    }

    private void assignTrackedOrNew(
            SyntaxNode node,
            Map<SyntaxNode, Long> trackedNewNodeToId,
            Map<Long, SyntaxNode> finalById,
            Map<SyntaxNode, Long> finalByNode) {
        if (node.kind() == SyntaxKind.EMBED) {
            final Long existing = trackedNewNodeToId.get(node);
            final long id = existing != null ? existing.longValue() : nextEmbedId++;
            finalById.put(id, node);
            finalByNode.put(node, id);
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (el instanceof SyntaxNode) {
                assignTrackedOrNew((SyntaxNode) el, trackedNewNodeToId, finalById, finalByNode);
            }
        }
    }
}
