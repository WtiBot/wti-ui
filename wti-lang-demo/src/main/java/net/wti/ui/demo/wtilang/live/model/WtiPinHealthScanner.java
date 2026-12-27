package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.syntax.SyntaxElement;
import de.mocra.cy.lang.syntax.SyntaxKind;
import de.mocra.cy.lang.syntax.SyntaxNode;
import net.wti.ui.components.wti.doc.WtiDocPin;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Scans an r2 CST for citation/pin links (`cite:...`) whose target is missing or whose
/// pinned source digest no longer matches the live target, surfacing explicit
/// {@link WtiDocPin.State#BROKEN} markers without silently retargeting.
public final class WtiPinHealthScanner {

    public static final class PinIssue {
        private final int startOffset;
        private final int endOffset;
        private final String target;
        private final WtiDocPin.State state;
        private final String reason;
        private final boolean sourceChanged;

        public PinIssue(
                int startOffset,
                int endOffset,
                String target,
                WtiDocPin.State state,
                String reason,
                boolean sourceChanged) {
            this.startOffset = startOffset;
            this.endOffset = endOffset;
            this.target = target == null ? "" : target;
            this.state = state == null ? WtiDocPin.State.BROKEN : state;
            this.reason = reason == null ? "" : reason;
            this.sourceChanged = sourceChanged;
        }

        public int getStartOffset() {
            return startOffset;
        }

        public int getEndOffset() {
            return endOffset;
        }

        public String getTarget() {
            return target;
        }

        public WtiDocPin.State getState() {
            return state;
        }

        public String getReason() {
            return reason;
        }

        public boolean isSourceChanged() {
            return sourceChanged;
        }
    }

    private WtiPinHealthScanner() {
    }

    public static List<PinIssue> scan(SyntaxNode root, WtiCitationProvider provider) {
        if (root == null || provider == null) {
            return Collections.emptyList();
        }
        final List<PinIssue> out = new ArrayList<PinIssue>();
        walk(root, provider, out);
        return out.isEmpty() ? Collections.<PinIssue>emptyList() : out;
    }

    private static void walk(SyntaxNode node, WtiCitationProvider provider, List<PinIssue> out) {
        if (node.kind() == SyntaxKind.LINK) {
            final String target = extractTarget(node);
            if (target.startsWith("cite:")) {
                final WtiCitationStatement resolved = provider.resolveByTarget(target);
                if (resolved == null) {
                    out.add(new PinIssue(
                            node.offset(),
                            node.endOffset(),
                            target,
                            WtiDocPin.State.BROKEN,
                            "Cited target missing",
                            false));
                } else {
                    final WtiCitationRangeMath.InitialSlice slice =
                            WtiCitationRangeMath.resolveInitialSlice(resolved, target, "");
                    if (slice.isSourceChanged()) {
                        out.add(new PinIssue(
                                node.offset(),
                                node.endOffset(),
                                target,
                                WtiDocPin.State.BROKEN,
                                "Source changed since pin @" + slice.pinnedDigest,
                                true));
                    }
                }
            }
            return;
        }
        final List<SyntaxElement> children = node.children();
        for (int i = 0; i < children.size(); i++) {
            final SyntaxElement el = children.get(i);
            if (el instanceof SyntaxNode) {
                walk((SyntaxNode) el, provider, out);
            }
        }
    }

    private static String extractTarget(SyntaxNode linkNode) {
        final SyntaxNode targetNode = linkNode.firstChildNode(SyntaxKind.LINK_TARGET);
        if (targetNode == null) {
            return "";
        }
        final SyntaxNode label = targetNode.firstChildNode(SyntaxKind.LABEL);
        return label == null ? "" : label.text();
    }
}
