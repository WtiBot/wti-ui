package net.wti.ui.demo.wtilang.live.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/// Pure-Java-8 exact UTF-16 text search helper for per-panel Find & Replace.
public final class WtiTextSearcher {

    public static final class MatchSpan {

        private final int start;
        private final int end;

        public MatchSpan(int start, int end) {
            this.start = start;
            this.end = end;
        }

        public int getStart() {
            return start;
        }

        public int getEnd() {
            return end;
        }
    }

    private WtiTextSearcher() {
    }

    /// Finds all non-overlapping occurrences of `query` inside `source`.
    public static List<MatchSpan> findAll(String source, String query, boolean caseSensitive) {
        if (source == null || source.isEmpty() || query == null || query.isEmpty()) {
            return Collections.emptyList();
        }
        final String haystack = caseSensitive ? source : source.toLowerCase(Locale.ROOT);
        final String needle = caseSensitive ? query : query.toLowerCase(Locale.ROOT);
        final int step = Math.max(1, needle.length());
        final List<MatchSpan> out = new ArrayList<MatchSpan>();
        int from = 0;
        while (from <= haystack.length() - needle.length()) {
            final int idx = haystack.indexOf(needle, from);
            if (idx < 0) {
                break;
            }
            out.add(new MatchSpan(idx, idx + needle.length()));
            from = idx + step;
        }
        return out;
    }

    /// Returns the index of the first match starting at or after `offset` (wraps to 0).
    public static int indexAtOrAfter(List<MatchSpan> matches, int offset) {
        if (matches == null || matches.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < matches.size(); i++) {
            if (matches.get(i).getStart() >= offset) {
                return i;
            }
        }
        return 0;
    }

    /// Returns the index of the last match starting strictly before `offset` (wraps to last).
    public static int indexBefore(List<MatchSpan> matches, int offset) {
        if (matches == null || matches.isEmpty()) {
            return -1;
        }
        for (int i = matches.size() - 1; i >= 0; i--) {
            if (matches.get(i).getStart() < offset) {
                return i;
            }
        }
        return matches.size() - 1;
    }
}
