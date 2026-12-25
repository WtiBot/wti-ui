package net.wti.ui.demo.wtilang.r2;

import de.mocra.cy.lang.ast.Document;
import de.mocra.cy.lang.parse.Reparser;
import de.mocra.cy.lang.parse.TextEdit;
import de.mocra.cy.lang.syntax.SyntaxNode;
import net.wti.ui.demo.wtilang.editor.WtiReparseMetrics;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/// Tracks previously open inline embed addresses across live edits using the r2 parser's
/// incremental {@link Reparser#reparse} and {@link Reparser.Reparse#track(SyntaxNode)}.
public final class WtiR2ReparseTracker {

    /// Result of an incremental r2 reparse and open-embed tracking pass.
    public static final class TrackResult {

        private final WtiReparseMetrics metrics;
        private final WtiR2DocSource.ParseSnapshot newSnapshot;
        private final Set<String> trackedOpenAddresses;

        public TrackResult(
                WtiReparseMetrics metrics,
                WtiR2DocSource.ParseSnapshot newSnapshot,
                Set<String> trackedOpenAddresses) {
            this.metrics = metrics;
            this.newSnapshot = newSnapshot;
            this.trackedOpenAddresses = new LinkedHashSet<String>(trackedOpenAddresses);
        }

        public WtiReparseMetrics getMetrics() {
            return metrics;
        }

        public WtiR2DocSource.ParseSnapshot getNewSnapshot() {
            return newSnapshot;
        }

        public Set<String> getTrackedOpenAddresses() {
            return new LinkedHashSet<String>(trackedOpenAddresses);
        }
    }

    private final WtiR2DocSource docSource;

    public WtiR2ReparseTracker() {
        this(new WtiR2DocSource());
    }

    public WtiR2ReparseTracker(WtiR2DocSource docSource) {
        if (docSource == null) {
            throw new IllegalArgumentException("docSource must not be null");
        }
        this.docSource = docSource;
    }

    /// Computes the minimal common-prefix/common-suffix {@link TextEdit} transforming `oldSource` into `newSource`.
    public static TextEdit computeEdit(String oldSource, String newSource) {
        final String before = oldSource == null ? "" : oldSource;
        final String after = newSource == null ? "" : newSource;
        final int minLen = Math.min(before.length(), after.length());
        int prefix = 0;
        while (prefix < minLen && before.charAt(prefix) == after.charAt(prefix)) {
            prefix++;
        }
        int beforeEnd = before.length();
        int afterEnd = after.length();
        while (beforeEnd > prefix && afterEnd > prefix
                && before.charAt(beforeEnd - 1) == after.charAt(afterEnd - 1)) {
            beforeEnd--;
            afterEnd--;
        }
        return new TextEdit(prefix, beforeEnd, after.substring(prefix, afterEnd));
    }

    /// Incrementally reparses from `oldSource` to `newSource` and maps `openAddresses` to post-edit addresses.
    public TrackResult reparseAndTrack(
            String newRevision,
            String oldSource,
            String newSource,
            Set<String> openAddresses) {
        final WtiR2DocSource.ParseSnapshot oldSnapshot = docSource.parseWithDiagnostics("old", oldSource);
        final TextEdit edit = computeEdit(oldSource, newSource);
        final Reparser.Reparse reparse = Reparser.reparse(oldSnapshot.getDocument().result(), edit);
        final Document newDoc = Document.of(reparse.result());
        final WtiR2DocSource.ParseSnapshot newSnapshot = docSource.projectDocument(newRevision, newDoc);

        final Set<String> tracked = new LinkedHashSet<String>();
        int dropped = 0;
        if (openAddresses != null) {
            final Map<String, SyntaxNode> oldEmbeds = oldSnapshot.getEmbedsByAddress();
            final Map<SyntaxNode, String> newAddresses = newSnapshot.getAddressesByEmbed();
            for (String oldAddr : openAddresses) {
                final SyntaxNode oldNode = oldEmbeds.get(oldAddr);
                if (oldNode == null) {
                    dropped++;
                    continue;
                }
                final SyntaxNode newNode = reparse.track(oldNode);
                final String newAddr = newNode == null ? null : newAddresses.get(newNode);
                if (newAddr != null) {
                    tracked.add(newAddr);
                } else {
                    dropped++;
                }
            }
        }
        final boolean incremental = reparse.charsParsed() < (newSource == null ? 0 : newSource.length());
        final WtiReparseMetrics metrics = new WtiReparseMetrics(
                incremental,
                reparse.level().name(),
                reparse.charsParsed(),
                tracked.size(),
                dropped);
        return new TrackResult(metrics, newSnapshot, tracked);
    }
}
