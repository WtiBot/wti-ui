package net.wti.ui.demo.wtilang.live.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/// Seeded in-memory {@link WtiCitationProvider} with multi-sentence statements across
/// `@alice`, `@james`, `@sys`, `@gemi`, and `@dooit` so tag search, chunk resizing,
/// and plain-viewer backlinks work out of the box.
public final class InMemoryWtiCitationProvider implements WtiCitationProvider {

    private final List<WtiCitationStatement> statements = new ArrayList<WtiCitationStatement>();

    public InMemoryWtiCitationProvider() {
        seedDefaults();
    }

    private void seedDefaults() {
        // @alice (3 statements)
        add(new WtiCitationStatement(
                "stmt:alice-lossless",
                "alice",
                "Alice",
                "Design Review #14",
                "cite:stmt:alice-lossless",
                "We checked the parser round-trip under heavy nesting. The renderer must stay lossless so untouched source never drifts by a single byte. Every edit should emit one minimal splice and keep surrounding whitespace intact.",
                "",
                "Today 10:04"));
        add(new WtiCitationStatement(
                "stmt:alice-braces",
                "alice",
                "Alice",
                "Syntax Notes",
                "cite:stmt:alice-braces",
                "Unclosed quotes inside an embed body must never steal the closing brace. Escape parity runs before the brace check so literal backslashes stay predictable. That way typing a rough draft never destroys the rest of the section.",
                "",
                "Yesterday 16:22"));
        add(new WtiCitationStatement(
                "stmt:alice-review",
                "alice",
                "Alice",
                "Playtest Log",
                "cite:stmt:alice-review",
                "The new close rules should surround only the content that was added. Avoid wrapping sibling rows that belong to the outer container. Readers immediately see where an expanded note starts and ends.",
                "",
                "Dec 24"));

        // @james (3 statements)
        add(new WtiCitationStatement(
                "stmt:james-citations",
                "james",
                "James",
                "Editor Direction",
                "cite:stmt:james-citations",
                "Citations are one of the most important usability features for me. I want to tag someone and type ahead search for actual chunks of text they said. Then cleanly resize the cited statement so even a plain viewer links straight back to the source.",
                "",
                "Today 10:09"));
        add(new WtiCitationStatement(
                "stmt:james-keyboard",
                "james",
                "James",
                "UX Decisions",
                "cite:stmt:james-keyboard",
                "I hate clicking if I can type instead. Typing the arrow and open brace should transform smoothly into a section editor with focus inside. When you type the closing brace you come right out the other side ready to keep writing.",
                "",
                "Dec 25"));
        add(new WtiCitationStatement(
                "stmt:james-multipanel",
                "james",
                "James",
                "App Architecture",
                "cite:stmt:james-multipanel",
                "Most real apps will have many WTI panels rendered at once. Inactive panels should stay quiet with zero chrome until focused. Shared themes and capture listeners keep memory flat even with twenty live cards.",
                "",
                "Dec 25"));

        // @sys (2 statements)
        add(new WtiCitationStatement(
                "stmt:sys-bindings",
                "sys",
                "Sys",
                "PR #119 Review",
                "cite:stmt:sys-bindings",
                "Separate durable link bindings from display suggestions right from the start. Missing or revoked pins must keep their original revision instead of silently substituting the latest one. Surface an explicit reason whenever the original target is unavailable.",
                "",
                "Dec 25"));
        add(new WtiCitationStatement(
                "stmt:sys-save-guard",
                "sys",
                "Sys",
                "Dogfood Gate",
                "cite:stmt:sys-save-guard",
                "Switching away from an edited document must never silently drop the draft. Keep the current selection intact and offer explicit Save, Discard, or Cancel choices. Strict save checks should reject broken quotes before touching disk.",
                "",
                "Dec 25"));

        // @gemi (2 statements)
        add(new WtiCitationStatement(
                "stmt:gemi-diagnostics",
                "gemi",
                "Gemi",
                "Wishlist Notes",
                "cite:stmt:gemi-diagnostics",
                "Inline diagnostic underlines belong directly under the exact r2 span without shifting glyph metrics. A subtle exit caret beacon helps the eye track where you landed after closing a tall section. Both features make long structured drafts feel calm and legible.",
                "",
                "Today 09:46"));
        add(new WtiCitationStatement(
                "stmt:gemi-tiers",
                "gemi",
                "Gemi",
                "Close-Rule Spec",
                "cite:stmt:gemi-tiers",
                "Short one-line asides do not need heavy surrounding borders. As a section grows past two lines, a gentle side rail signals scope without shouting. Reserve full top and bottom close rules for multi-line nested blocks.",
                "",
                "Dec 24"));

        // @dooit (2 statements)
        add(new WtiCitationStatement(
                "stmt:dooit-git-seam",
                "dooit",
                "Dooit",
                "PR #46 Wishlist",
                "cite:stmt:dooit-git-seam",
                "Always re-check the file bytes on disk before writing a save. Return a structured receipt distinguishing saved, nothing new, conflict, and invalid syntax. Keep undo history alive across saves so writers can step back with confidence.",
                "",
                "Today 09:45"));
        add(new WtiCitationStatement(
                "stmt:dooit-readonly",
                "dooit",
                "Dooit",
                "LifeQuest Notes",
                "cite:stmt:dooit-readonly",
                "Read-only cards protect archived agent logs and quoted comments from accidental keystrokes. A single visible toggle unlocks the card when you intentionally want to revise it. Cards in a board view should clearly show whether they are locked or editable.",
                "",
                "Today 09:45"));
    }

    public void add(WtiCitationStatement statement) {
        if (statement != null) {
            statements.add(statement);
        }
    }

    public List<WtiCitationStatement> getAllStatements() {
        return Collections.unmodifiableList(statements);
    }

    @Override
    public List<PersonSummary> listAuthors(String handlePrefix) {
        final String prefix = WtiCitationStatement.normalizeHandle(handlePrefix).toLowerCase(Locale.ROOT);
        final Map<String, List<WtiCitationStatement>> grouped = new LinkedHashMap<String, List<WtiCitationStatement>>();
        for (int i = 0; i < statements.size(); i++) {
            final WtiCitationStatement st = statements.get(i);
            final String h = st.getAuthorHandle().toLowerCase(Locale.ROOT);
            if (!prefix.isEmpty() && !h.startsWith(prefix)
                    && !st.getAuthorDisplayName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                continue;
            }
            List<WtiCitationStatement> list = grouped.get(st.getAuthorHandle());
            if (list == null) {
                list = new ArrayList<WtiCitationStatement>();
                grouped.put(st.getAuthorHandle(), list);
            }
            list.add(st);
        }
        final List<PersonSummary> out = new ArrayList<PersonSummary>(grouped.size());
        for (Map.Entry<String, List<WtiCitationStatement>> entry : grouped.entrySet()) {
            final List<WtiCitationStatement> list = entry.getValue();
            final WtiCitationStatement first = list.get(0);
            final String preview = truncatePreview(first.getFullText(), 64);
            out.add(new PersonSummary(first.getAuthorHandle(), first.getAuthorDisplayName(), list.size(), preview));
        }
        return out;
    }

    @Override
    public List<StatementMatch> searchStatements(String authorHandle, String query) {
        final String targetAuthor = WtiCitationStatement.normalizeHandle(authorHandle).toLowerCase(Locale.ROOT);
        final String cleanQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        final String[] tokens = cleanQuery.isEmpty() ? new String[0] : cleanQuery.split("\\s+");

        final List<StatementMatch> out = new ArrayList<StatementMatch>();
        for (int i = 0; i < statements.size(); i++) {
            final WtiCitationStatement st = statements.get(i);
            if (!targetAuthor.isEmpty() && !st.getAuthorHandle().toLowerCase(Locale.ROOT).equals(targetAuthor)) {
                continue;
            }
            final int score = scoreStatement(st, cleanQuery, tokens);
            if (tokens.length > 0 && score <= 0) {
                continue;
            }
            final int[] chunk = findBestChunkForQuery(st.getFullText(), cleanQuery);
            out.add(new StatementMatch(st, chunk[0], chunk[1], score));
        }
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
        for (int i = 0; i < statements.size(); i++) {
            final WtiCitationStatement st = statements.get(i);
            if (st.getTargetPrefix().equals(base) || st.getStatementId().equals(base)) {
                return st;
            }
        }
        return null;
    }

    public static int scoreStatement(WtiCitationStatement st, String lowerQuery, String[] tokens) {
        if (tokens.length == 0) {
            return 1;
        }
        final String hayText = st.getFullText().toLowerCase(Locale.ROOT);
        final String hayMeta = st.getSourceLabel().toLowerCase(Locale.ROOT);
        if (hayText.contains(lowerQuery)) {
            return 100;
        }
        int matched = 0;
        for (int i = 0; i < tokens.length; i++) {
            final String tok = tokens[i];
            if (hayText.contains(tok) || hayMeta.contains(tok)) {
                matched++;
            }
        }
        if (matched == tokens.length) {
            return 60 + matched * 5;
        }
        return matched > 0 ? matched * 10 : 0;
    }

    /// Picks a grammatically clean initial cited chunk (enclosing sentence around the best match).
    public static int[] findBestChunkForQuery(String fullText, String query) {
        if (fullText == null || fullText.isEmpty()) {
            return new int[]{0, 0};
        }
        final String trimmedQuery = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        if (trimmedQuery.isEmpty()) {
            final int[] firstSent = enclosingSentence(fullText, 0, Math.min(1, fullText.length()));
            return firstSent;
        }
        final String lower = fullText.toLowerCase(Locale.ROOT);
        int matchIdx = lower.indexOf(trimmedQuery);
        int matchLen = trimmedQuery.length();
        if (matchIdx < 0) {
            final String[] tokens = trimmedQuery.split("\\s+");
            for (int i = 0; i < tokens.length; i++) {
                if (tokens[i].isEmpty()) {
                    continue;
                }
                final int idx = lower.indexOf(tokens[i]);
                if (idx >= 0) {
                    matchIdx = idx;
                    matchLen = tokens[i].length();
                    break;
                }
            }
        }
        if (matchIdx < 0) {
            return enclosingSentence(fullText, 0, Math.min(1, fullText.length()));
        }
        return enclosingSentence(fullText, matchIdx, matchIdx + matchLen);
    }

    private static int[] enclosingSentence(String full, int start, int end) {
        final int n = full.length();
        int s = Math.max(0, Math.min(start, n));
        while (s > 0) {
            final char prev = full.charAt(s - 1);
            if (prev == '\n' || prev == '\r') {
                break;
            }
            if ((prev == '.' || prev == '!' || prev == '?')
                    && s < n && Character.isWhitespace(full.charAt(s))) {
                break;
            }
            s--;
        }
        while (s < n && Character.isWhitespace(full.charAt(s))) {
            s++;
        }
        int e = Math.max(s, Math.min(end, n));
        while (e < n) {
            final char ch = full.charAt(e);
            if (ch == '\n' || ch == '\r') {
                break;
            }
            if ((ch == '.' || ch == '!' || ch == '?')
                    && (e + 1 >= n || Character.isWhitespace(full.charAt(e + 1)))) {
                e++;
                break;
            }
            e++;
        }
        while (e > s && Character.isWhitespace(full.charAt(e - 1))) {
            e--;
        }
        if (e <= s) {
            return new int[]{0, n};
        }
        return new int[]{s, e};
    }

    static String truncatePreview(String text, int maxChars) {
        if (text == null) {
            return "";
        }
        final String flat = text.replace('\r', ' ').replace('\n', ' ').trim();
        if (flat.length() <= maxChars) {
            return flat;
        }
        return flat.substring(0, Math.max(1, maxChars - 1)).trim() + "\u2026";
    }
}
