package net.wti.ui.demo.wtilang.live.ui;

import net.wti.ui.demo.wtilang.live.model.WtiLinkBinding;
import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/// Decorates a base {@link WtiLinkTargetProvider} with live cross-panel targets
/// (sibling panel titles, document IDs, and renamed section labels) from
/// {@link WtiEditorWorkspaceHost} (Gemi PR #46 #3).
public final class WtiCrossPanelLinkTargetProvider implements WtiLinkTargetProvider {

    private final WtiLinkTargetProvider delegate;
    private final WtiEditorWorkspaceHost workspaceHost;

    public WtiCrossPanelLinkTargetProvider(
            WtiLinkTargetProvider delegate,
            WtiEditorWorkspaceHost workspaceHost) {
        this.delegate = delegate;
        this.workspaceHost = workspaceHost;
    }

    @Override
    public void query(
            final long queryRevision,
            String labelText,
            String queryText,
            String currentDocumentSource,
            final Callback callback) {
        if (callback == null) {
            return;
        }
        final String filter = queryText == null ? "" : queryText.trim().toLowerCase(Locale.ROOT);
        final List<WtiLinkSuggestion> siblingMatches = collectSiblingSuggestions(filter);

        if (delegate == null) {
            callback.onResults(queryRevision, Collections.unmodifiableList(siblingMatches));
            return;
        }
        delegate.query(queryRevision, labelText, queryText, currentDocumentSource, new Callback() {
            @Override
            public void onResults(long rev, List<WtiLinkSuggestion> baseSuggestions) {
                if (siblingMatches.isEmpty()) {
                    callback.onResults(rev, baseSuggestions);
                    return;
                }
                final List<WtiLinkSuggestion> merged = new ArrayList<WtiLinkSuggestion>(
                        siblingMatches.size() + (baseSuggestions == null ? 0 : baseSuggestions.size()));
                // Put embed variants first from base, then live sibling panels, then rest.
                if (baseSuggestions != null) {
                    for (int i = 0; i < baseSuggestions.size(); i++) {
                        final WtiLinkSuggestion s = baseSuggestions.get(i);
                        if (s.getKind() == WtiLinkSuggestion.Kind.EMBED_VARIANT) {
                            merged.add(s);
                        }
                    }
                }
                merged.addAll(siblingMatches);
                if (baseSuggestions != null) {
                    for (int i = 0; i < baseSuggestions.size(); i++) {
                        final WtiLinkSuggestion s = baseSuggestions.get(i);
                        if (s.getKind() != WtiLinkSuggestion.Kind.EMBED_VARIANT) {
                            merged.add(s);
                        }
                    }
                }
                callback.onResults(rev, Collections.unmodifiableList(merged));
            }
        });
    }

    private List<WtiLinkSuggestion> collectSiblingSuggestions(String lowerFilter) {
        final List<WtiLinkSuggestion> out = new ArrayList<WtiLinkSuggestion>();
        if (workspaceHost == null) {
            return out;
        }
        final List<Integer> pageSlots = new ArrayList<Integer>();
        final List<WtiLinkSuggestion> pages = new ArrayList<WtiLinkSuggestion>();
        final WtiStructuredDocumentView active = workspaceHost.getActiveView();
        final List<WtiStructuredDocumentView> all = workspaceHost.getViews();
        for (int i = 0; i < all.size(); i++) {
            final WtiStructuredDocumentView view = all.get(i);
            if (view == active) {
                continue;
            }
            final String docId = view.getSession().getDocumentId();
            final String title = view.getPanelTitle().isEmpty() ? docId : view.getPanelTitle();
            if (lowerFilter.isEmpty()
                    || title.toLowerCase(Locale.ROOT).contains(lowerFilter)
                    || docId.toLowerCase(Locale.ROOT).contains(lowerFilter)) {
                final WtiLinkSuggestion page = WtiLinkSuggestion.forDocument(
                        "panel:" + docId, "Panel: " + title, docId, WtiLinkBinding.liveDemoDocument(docId));
                pageSlots.add(out.size());
                pages.add(page);
                out.add(page);
            }
            final List<String> sectionLabels = view.getSession().collectSectionLabels();
            for (int j = 0; j < sectionLabels.size() && j < 8; j++) {
                final String section = sectionLabels.get(j);
                final String anchorTarget = docId + "#" + slug(section);
                if (lowerFilter.isEmpty()
                        || section.toLowerCase(Locale.ROOT).contains(lowerFilter)
                        || anchorTarget.contains(lowerFilter)) {
                    out.add(WtiLinkSuggestion.forAnchor(title + " \u203a " + section, anchorTarget));
                }
            }
        }
        // Only permute document rows; sibling anchors and delegated ranking stay untouched.
        Collections.sort(pages, Comparator
                .comparing(WtiLinkSuggestion::getDisplayTitle, String.CASE_INSENSITIVE_ORDER)
                .thenComparing(WtiLinkSuggestion::getTargetText));
        for (int i = 0; i < pageSlots.size(); i++) {
            out.set(pageSlots.get(i), pages.get(i));
        }
        return out;
    }

    private static String slug(String text) {
        final StringBuilder sb = new StringBuilder();
        boolean dash = false;
        for (int i = 0; i < text.length(); i++) {
            final char c = Character.toLowerCase(text.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
                dash = false;
            } else if (!dash && sb.length() > 0) {
                sb.append('-');
                dash = true;
            }
        }
        while (sb.length() > 0 && sb.charAt(sb.length() - 1) == '-') {
            sb.setLength(sb.length() - 1);
        }
        return sb.length() == 0 ? "section" : sb.toString();
    }
}
