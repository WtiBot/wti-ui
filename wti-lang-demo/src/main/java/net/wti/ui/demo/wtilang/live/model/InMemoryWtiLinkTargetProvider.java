package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.ast.Document;
import de.mocra.cy.lang.ast.Row;
import de.mocra.cy.lang.ast.Section;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/// In-memory {@link WtiLinkTargetProvider} indexing catalog documents, parsed headings
/// in the current document, all 4 embed variants, inert external URLs, and reserved
/// {@code wti:} action targets.
public final class InMemoryWtiLinkTargetProvider implements WtiLinkTargetProvider {

    private final List<WtiLinkSuggestion> documentSuggestions;

    public InMemoryWtiLinkTargetProvider(List<WtiExampleEntry> catalogEntries) {
        final List<WtiLinkSuggestion> docs = new ArrayList<WtiLinkSuggestion>();
        if (catalogEntries != null) {
            for (int i = 0; i < catalogEntries.size(); i++) {
                final WtiExampleEntry entry = catalogEntries.get(i);
                if (entry == null) {
                    continue;
                }
                final WtiLinkBinding binding = WtiLinkBinding.liveDemoDocument(entry.getId());
                docs.add(WtiLinkSuggestion.forDocument(
                        "doc:" + entry.getId(),
                        entry.getTitle(),
                        entry.getId(),
                        binding));
            }
        }
        this.documentSuggestions = Collections.unmodifiableList(docs);
    }

    @Override
    public void query(
            long queryRevision,
            String labelText,
            String queryText,
            String currentDocumentSource,
            Callback callback) {
        if (callback == null) {
            return;
        }
        final String safeLabel = labelText == null ? "" : labelText;
        final String filter = queryText == null ? "" : queryText.trim();
        final String lowerFilter = filter.toLowerCase(Locale.ROOT);
        final List<WtiLinkSuggestion> out = new ArrayList<WtiLinkSuggestion>();

        // 1. All 4 embed variants (shown first when filter is empty or matches variant keywords).
        final WtiEmbedVariant[] variants = WtiEmbedVariant.values();
        for (int i = 0; i < variants.length; i++) {
            final WtiEmbedVariant variant = variants[i];
            if (lowerFilter.isEmpty()
                    || variant.getBadge().contains(lowerFilter)
                    || variant.getDisplayName().toLowerCase(Locale.ROOT).contains(lowerFilter)
                    || variant.getArrow().contains(filter)) {
                out.add(WtiLinkSuggestion.forEmbedVariant(variant, safeLabel));
            }
        }

        // 2. Explicit external URL or reserved wti: action entry.
        if (looksLikeExternalUrl(filter)) {
            out.add(WtiLinkSuggestion.forExternalUrl(filter));
        } else if (lowerFilter.startsWith("wti:")) {
            out.add(WtiLinkSuggestion.forReservedAction(filter));
        }

        // 3. Headings in the current document (local #anchor targets).
        if (currentDocumentSource != null && !currentDocumentSource.isEmpty()) {
            collectHeadingSuggestions(currentDocumentSource, lowerFilter, out);
        }

        // 4. Catalog documents.
        for (int i = 0; i < documentSuggestions.size(); i++) {
            final WtiLinkSuggestion doc = documentSuggestions.get(i);
            if (lowerFilter.isEmpty()
                    || doc.getDisplayTitle().toLowerCase(Locale.ROOT).contains(lowerFilter)
                    || doc.getTargetText().toLowerCase(Locale.ROOT).contains(lowerFilter)) {
                out.add(doc);
            }
        }

        // 5. Fallback reserved action entry when filter is empty so users discover it honestly.
        if (lowerFilter.isEmpty()) {
            out.add(WtiLinkSuggestion.forReservedAction("wti:open"));
        }

        callback.onResults(queryRevision, Collections.unmodifiableList(out));
    }

    private static boolean looksLikeExternalUrl(String text) {
        return text.startsWith("http://")
                || text.startsWith("https://")
                || text.startsWith("mailto:");
    }

    private static void collectHeadingSuggestions(
            String source,
            String lowerFilter,
            List<WtiLinkSuggestion> out) {
        try {
            final Document doc = Document.parse(source);
            final List<Section> sections = doc.sections();
            int emitted = 0;
            for (int i = 0; i < sections.size() && emitted < 12; i++) {
                final Section section = sections.get(i);
                final List<Row> rows = section.rows();
                if (rows.isEmpty()) {
                    continue;
                }
                final Row first = rows.get(0);
                final String raw = first.syntax().text().trim();
                if (raw.isEmpty()) {
                    continue;
                }
                final boolean looksHeading = raw.startsWith("#") || raw.length() <= 64;
                if (!looksHeading) {
                    continue;
                }
                final String title = stripLeadingHashes(raw);
                if (title.isEmpty()) {
                    continue;
                }
                final String anchor = "#" + slugify(title);
                if (lowerFilter.isEmpty()
                        || title.toLowerCase(Locale.ROOT).contains(lowerFilter)
                        || anchor.contains(lowerFilter)) {
                    out.add(WtiLinkSuggestion.forAnchor(title, anchor));
                    emitted++;
                }
            }
        } catch (RuntimeException ignored) {
            // Best-effort heading scan; never break typing on transient parser state.
        }
    }

    private static String stripLeadingHashes(String raw) {
        int i = 0;
        while (i < raw.length() && raw.charAt(i) == '#') {
            i++;
        }
        return raw.substring(i).trim();
    }

    private static String slugify(String text) {
        final StringBuilder sb = new StringBuilder();
        boolean lastDash = false;
        for (int i = 0; i < text.length(); i++) {
            final char c = Character.toLowerCase(text.charAt(i));
            if ((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')) {
                sb.append(c);
                lastDash = false;
            } else if (!lastDash && sb.length() > 0) {
                sb.append('-');
                lastDash = true;
            }
        }
        while (sb.length() > 0 && sb.charAt(sb.length() - 1) == '-') {
            sb.setLength(sb.length() - 1);
        }
        return sb.length() == 0 ? "section" : sb.toString();
    }
}
