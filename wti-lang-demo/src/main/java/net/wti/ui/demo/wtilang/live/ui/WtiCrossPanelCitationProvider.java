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
/// Captures the exact raw UTF-16 `sourceBaseOffset` and 12-char SHA-256 `sourceDigest` from
/// the panel's unmodified source (never trimming before computing offsets), so leading
/// whitespace, emoji surrogate pairs, and CRLF map 1:1 and stale citations refuse to drift.
/// Card-title handles are marked `live-card-label` (demo labels, not verified actor IDs).
public final class WtiCrossPanelCitationProvider implements WtiCitationProvider {

    private static final class ExtractedSpan {
        final String text;
        final int rawBaseOffset;

        ExtractedSpan(String text, int rawBaseOffset) {
            this.text = text;
            this.rawBaseOffset = rawBaseOffset;
        }
    }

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
        final String base = WtiCitationStatement.stripRevisionAndSlice(linkTarget);
        final List<WtiCitationStatement> live = collectLivePanelStatements();
        for (int i = 0; i < live.size(); i++) {
            final WtiCitationStatement st = live.get(i);
            if (st.getTargetPrefix().equals(base) || st.getStatementId().equals(base)) {
                return st;
            }
        }
        return delegate.resolveByTarget(base);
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
            final String rawSource = view.getSession().getSource();
            if (rawSource == null || rawSource.isEmpty()) {
                continue;
            }
            final String authorHandle = extractLeadingHandle(title);
            if (authorHandle.isEmpty()) {
                continue;
            }
            final ExtractedSpan span = extractRawSpan(authorHandle, rawSource);
            if (span.text.isEmpty()) {
                continue;
            }
            final String stmtId = "panel:" + docId;
            final String digest = WtiCitationStatement.shortSha256Hex(rawSource);
            out.add(new WtiCitationStatement(
                    stmtId,
                    authorHandle,
                    capitalize(authorHandle),
                    title,
                    "cite:" + stmtId,
                    span.text,
                    docId,
                    "Live panel @" + digest.substring(0, 6),
                    digest,
                    span.rawBaseOffset,
                    "live-card-label"));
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

    /// Maps an `@handle: "..."` card back to its EXACT raw UTF-16 inner range without trimming.
    private static ExtractedSpan extractRawSpan(String authorHandle, String rawSource) {
        final int n = rawSource.length();
        int i = 0;
        while (i < n && Character.isWhitespace(rawSource.charAt(i))) {
            i++;
        }
        final String prefix = "@" + authorHandle + ":";
        if (rawSource.startsWith(prefix, i)) {
            int j = i + prefix.length();
            while (j < n && Character.isWhitespace(rawSource.charAt(j))) {
                j++;
            }
            if (j < n && rawSource.charAt(j) == '"') {
                int k = n;
                while (k > j + 1 && Character.isWhitespace(rawSource.charAt(k - 1))) {
                    k--;
                }
                if (k - 1 > j && rawSource.charAt(k - 1) == '"') {
                    final int innerStart = j + 1;
                    final int innerEnd = k - 1;
                    return new ExtractedSpan(rawSource.substring(innerStart, innerEnd), innerStart);
                }
            }
        }
        return new ExtractedSpan(rawSource, 0);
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
