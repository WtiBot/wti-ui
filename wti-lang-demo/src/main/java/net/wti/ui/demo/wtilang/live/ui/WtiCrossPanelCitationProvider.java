package net.wti.ui.demo.wtilang.live.ui;

import net.wti.ui.demo.wtilang.live.model.InMemoryWtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/// Decorates a base {@link WtiCitationProvider} with live citable statements pulled directly
/// from sibling panels registered in {@link WtiEditorWorkspaceHost}.
///
/// Card titles starting with `@handle` (such as `@alice Comment (Read-only)`) expose their
/// live body as a statement by that author, stripping a single outer `@handle: "..."` wrapper
/// when the whole card is one quoted comment so chunk resizing starts on clean prose.
public final class WtiCrossPanelCitationProvider implements WtiCitationProvider {

    private final WtiCitationProvider delegate;
    private final WtiEditorWorkspaceHost workspaceHost;

    public WtiCrossPanelCitationProvider(
            WtiCitationProvider delegate,
            WtiEditorWorkspaceHost workspaceHost) {
        this.delegate = delegate == null ? new InMemoryWtiCitationProvider() : delegate;
        this.workspaceHost = workspaceHost;
    }

    @Override
    public List<PersonSummary> listAuthors(String handlePrefix) {
        final String prefix = WtiCitationStatement.normalizeHandle(handlePrefix).toLowerCase(Locale.ROOT);
        final Map<String, PersonSummary> merged = new LinkedHashMap<String, PersonSummary>();
        final Map<String, Integer> extraCounts = new LinkedHashMap<String, Integer>();
        final Map<String, String> livePreviews = new LinkedHashMap<String, String>();

        final List<WtiCitationStatement> live = collectLivePanelStatements();
        for (int i = 0; i < live.size(); i++) {
            final WtiCitationStatement st = live.get(i);
            final String h = st.getAuthorHandle().toLowerCase(Locale.ROOT);
            if (!prefix.isEmpty() && !h.startsWith(prefix)
                    && !st.getAuthorDisplayName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                continue;
            }
            final Integer prev = extraCounts.get(st.getAuthorHandle());
            extraCounts.put(st.getAuthorHandle(), prev == null ? 1 : prev + 1);
            if (!livePreviews.containsKey(st.getAuthorHandle())) {
                livePreviews.put(st.getAuthorHandle(), previewOf(st.getFullText()));
            }
        }

        final List<PersonSummary> base = delegate.listAuthors(handlePrefix);
        for (int i = 0; i < base.size(); i++) {
            final PersonSummary p = base.get(i);
            final Integer extra = extraCounts.remove(p.getHandle());
            final int total = p.getStatementCount() + (extra == null ? 0 : extra);
            merged.put(p.getHandle(), new PersonSummary(
                    p.getHandle(),
                    p.getDisplayName(),
                    total,
                    p.getLatestPreview()));
        }
        for (Map.Entry<String, Integer> entry : extraCounts.entrySet()) {
            final String handle = entry.getKey();
            merged.put(handle, new PersonSummary(
                    handle,
                    capitalize(handle),
                    entry.getValue(),
                    livePreviews.get(handle)));
        }
        return new ArrayList<PersonSummary>(merged.values());
    }

    @Override
    public List<StatementMatch> searchStatements(String authorHandle, String query) {
        final String targetAuthor = WtiCitationStatement.normalizeHandle(authorHandle).toLowerCase(Locale.ROOT);
        final String cleanQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        final String[] tokens = cleanQuery.isEmpty() ? new String[0] : cleanQuery.split("\\s+");

        final List<StatementMatch> out = new ArrayList<StatementMatch>();
        final List<WtiCitationStatement> live = collectLivePanelStatements();
        for (int i = 0; i < live.size(); i++) {
            final WtiCitationStatement st = live.get(i);
            if (!targetAuthor.isEmpty() && !st.getAuthorHandle().toLowerCase(Locale.ROOT).equals(targetAuthor)) {
                continue;
            }
            final int score = InMemoryWtiCitationProvider.scoreStatement(st, cleanQuery, tokens);
            if (tokens.length > 0 && score <= 0) {
                continue;
            }
            final int[] chunk = InMemoryWtiCitationProvider.findBestChunkForQuery(st.getFullText(), cleanQuery);
            out.add(new StatementMatch(st, chunk[0], chunk[1], score + 5));
        }
        out.addAll(delegate.searchStatements(authorHandle, query));
        Collections.sort(out, new Comparator<StatementMatch>() {
            @Override
            public int compare(StatementMatch a, StatementMatch b) {
                return Integer.compare(b.getScore(), a.getScore());
            }
        });
        return out;
    }

    @Override
    public WtiCitationStatement resolveByTarget(String linkTarget) {
        if (linkTarget == null || linkTarget.isEmpty()) {
            return null;
        }
        final String base = WtiCitationStatement.stripSliceBounds(linkTarget);
        final List<WtiCitationStatement> live = collectLivePanelStatements();
        for (int i = 0; i < live.size(); i++) {
            final WtiCitationStatement st = live.get(i);
            if (st.getTargetPrefix().equals(base) || st.getStatementId().equals(base)) {
                return st;
            }
        }
        return delegate.resolveByTarget(linkTarget);
    }

    private List<WtiCitationStatement> collectLivePanelStatements() {
        if (workspaceHost == null) {
            return Collections.emptyList();
        }
        final List<WtiCitationStatement> out = new ArrayList<WtiCitationStatement>();
        final List<WtiStructuredDocumentView> views = workspaceHost.getViews();
        for (int i = 0; i < views.size(); i++) {
            final WtiStructuredDocumentView view = views.get(i);
            final String title = view.getPanelTitle();
            if (title == null || title.isEmpty()) {
                continue;
            }
            final String docId = view.getSession().getDocumentId();
            final String source = view.getSession().getSource();
            if (source == null || source.trim().isEmpty()) {
                continue;
            }
            final String authorHandle = extractLeadingHandle(title);
            if (authorHandle.isEmpty()) {
                continue;
            }
            final String cleanBody = unwrapSingleQuotedComment(authorHandle, source);
            if (cleanBody.isEmpty()) {
                continue;
            }
            final String stmtId = "panel:" + docId;
            out.add(new WtiCitationStatement(
                    stmtId,
                    authorHandle,
                    capitalize(authorHandle),
                    title,
                    "cite:" + stmtId,
                    cleanBody,
                    docId,
                    "Live panel"));
        }
        return out;
    }

    private static String extractLeadingHandle(String title) {
        final String t = title.trim();
        if (!t.startsWith("@") || t.length() < 2) {
            return "";
        }
        int end = 1;
        while (end < t.length() && (Character.isLetterOrDigit(t.charAt(end))
                || t.charAt(end) == '_' || t.charAt(end) == '-')) {
            end++;
        }
        return end > 1 ? t.substring(1, end) : "";
    }

    private static String unwrapSingleQuotedComment(String authorHandle, String source) {
        final String trimmed = source.trim();
        final String prefix = "@" + authorHandle + ":";
        if (trimmed.startsWith(prefix)) {
            final String after = trimmed.substring(prefix.length()).trim();
            if (after.length() >= 2 && after.startsWith("\"") && after.endsWith("\"")) {
                return after.substring(1, after.length() - 1).trim();
            }
            return after;
        }
        return trimmed;
    }

    private static String capitalize(String handle) {
        if (handle == null || handle.isEmpty()) {
            return "";
        }
        return Character.toUpperCase(handle.charAt(0)) + handle.substring(1);
    }

    private static String previewOf(String text) {
        final String flat = text.replace('\r', ' ').replace('\n', ' ').trim();
        if (flat.length() <= 64) {
            return flat;
        }
        return flat.substring(0, 63).trim() + "\u2026";
    }
}
