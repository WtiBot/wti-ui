package net.wti.ui.demo.wtilang.live.model;

import java.util.ArrayList;
import java.util.List;

/// Pure-Java-8 UTF-16-safe word/sentence chunk-resizing math for live citations.
///
/// Split out of {@link WtiCitationHelper} so syntax/trigger logic and range math
/// stay independently readable and testable.
public final class WtiCitationRangeMath {

    public static final class WordToken {
        public final int start;
        public final int end;
        public final String text;

        public WordToken(int start, int end, String text) {
            this.start = start;
            this.end = end;
            this.text = text;
        }
    }

    public static final class InitialSlice {
        public enum VerificationStatus {
            VERIFIED,
            MISSING_PROOF,
            SOURCE_CHANGED,
            REMATCHED_LEGACY
        }

        public final int start;
        public final int end;
        public final boolean rematchedAfterEdit;
        public final VerificationStatus status;
        public final String pinnedDigest;
        public final String currentDigest;

        public InitialSlice(int start, int end, boolean rematchedAfterEdit) {
            this(start, end, rematchedAfterEdit,
                    rematchedAfterEdit ? VerificationStatus.REMATCHED_LEGACY : VerificationStatus.VERIFIED,
                    "", "");
        }

        public InitialSlice(
                int start,
                int end,
                boolean rematchedAfterEdit,
                VerificationStatus status,
                String pinnedDigest,
                String currentDigest) {
            this.start = start;
            this.end = end;
            this.rematchedAfterEdit = rematchedAfterEdit;
            this.status = status == null ? VerificationStatus.VERIFIED : status;
            this.pinnedDigest = pinnedDigest == null ? "" : pinnedDigest;
            this.currentDigest = currentDigest == null ? "" : currentDigest;
        }

        public static InitialSlice sourceChanged(String pinnedDigest, String currentDigest) {
            return new InitialSlice(0, 0, false, VerificationStatus.SOURCE_CHANGED, pinnedDigest, currentDigest);
        }

        public boolean isSourceChanged() {
            return status == VerificationStatus.SOURCE_CHANGED;
        }

        public boolean isVerified() {
            return status == VerificationStatus.VERIFIED;
        }

        /// Only unpinned legacy citations may use a rematched range.
        public boolean hasUsableRange() {
            return isVerified() || status == VerificationStatus.REMATCHED_LEGACY;
        }

        public String getUnavailableReason() {
            if (isSourceChanged()) {
                return "Source changed since citation (pinned @" + pinnedDigest
                        + ", current @" + currentDigest + ")";
            }
            return status == VerificationStatus.MISSING_PROOF
                    ? "Source digest unavailable for pin @" + pinnedDigest : "";
        }
    }

    private WtiCitationRangeMath() {
    }

    public static List<WordToken> tokenizeWords(String fullText) {
        final List<WordToken> out = new ArrayList<WordToken>();
        if (fullText == null || fullText.isEmpty()) {
            return out;
        }
        final int n = fullText.length();
        int i = 0;
        while (i < n) {
            while (i < n && Character.isWhitespace(fullText.charAt(i))) {
                i++;
            }
            if (i >= n) {
                break;
            }
            int end = i;
            while (end < n && !Character.isWhitespace(fullText.charAt(end))) {
                end++;
            }
            out.add(new WordToken(i, end, fullText.substring(i, end)));
            i = end;
        }
        return out;
    }

    public static int[] expandStartByWord(String full, int start, int end) {
        final List<WordToken> tokens = tokenizeWords(full);
        if (tokens.isEmpty()) {
            return new int[]{0, 0};
        }
        int sIdx = firstTokenIntersecting(tokens, start, end);
        if (sIdx > 0) {
            sIdx--;
        }
        final int newStart = clamp(full, tokens.get(sIdx).start, true);
        final int newEnd = clamp(full, Math.max(end, tokens.get(sIdx).end), false);
        return new int[]{newStart, newEnd};
    }

    public static int[] shrinkStartByWord(String full, int start, int end) {
        final List<WordToken> tokens = tokenizeWords(full);
        if (tokens.isEmpty()) {
            return new int[]{0, 0};
        }
        final int sIdx = firstTokenIntersecting(tokens, start, end);
        final int eIdx = lastTokenIntersecting(tokens, start, end);
        if (sIdx < eIdx) {
            return new int[]{clamp(full, tokens.get(sIdx + 1).start, true), clamp(full, end, false)};
        }
        return new int[]{clamp(full, tokens.get(sIdx).start, true), clamp(full, tokens.get(eIdx).end, false)};
    }

    public static int[] expandEndByWord(String full, int start, int end) {
        final List<WordToken> tokens = tokenizeWords(full);
        if (tokens.isEmpty()) {
            return new int[]{0, 0};
        }
        int eIdx = lastTokenIntersecting(tokens, start, end);
        if (eIdx < tokens.size() - 1) {
            eIdx++;
        }
        final int newStart = clamp(full, Math.min(start, tokens.get(eIdx).start), true);
        final int newEnd = clamp(full, tokens.get(eIdx).end, false);
        return new int[]{newStart, newEnd};
    }

    public static int[] shrinkEndByWord(String full, int start, int end) {
        final List<WordToken> tokens = tokenizeWords(full);
        if (tokens.isEmpty()) {
            return new int[]{0, 0};
        }
        final int sIdx = firstTokenIntersecting(tokens, start, end);
        final int eIdx = lastTokenIntersecting(tokens, start, end);
        if (eIdx > sIdx) {
            return new int[]{clamp(full, start, true), clamp(full, tokens.get(eIdx - 1).end, false)};
        }
        return new int[]{clamp(full, tokens.get(sIdx).start, true), clamp(full, tokens.get(eIdx).end, false)};
    }

    public static int[] expandStartBySentence(String full, int start, int end) {
        if (full == null || full.isEmpty()) {
            return new int[]{0, 0};
        }
        int s = Math.max(0, Math.min(start, full.length()));
        while (s > 0 && Character.isWhitespace(full.charAt(s - 1))) {
            s--;
        }
        if (s > 0 && isSentencePunct(full.charAt(s - 1))) {
            s--;
        }
        while (s > 0) {
            final char prev = full.charAt(s - 1);
            if (prev == '\n' || prev == '\r') {
                break;
            }
            if (isSentencePunct(prev) && s < full.length() && Character.isWhitespace(full.charAt(s))) {
                break;
            }
            s--;
        }
        while (s < end && Character.isWhitespace(full.charAt(s))) {
            s++;
        }
        return new int[]{clamp(full, s, true), clamp(full, Math.max(s + 1, end), false)};
    }

    public static int[] expandEndBySentence(String full, int start, int end) {
        if (full == null || full.isEmpty()) {
            return new int[]{0, 0};
        }
        final int n = full.length();
        int e = Math.max(start, Math.min(end, n));
        while (e < n && Character.isWhitespace(full.charAt(e))) {
            e++;
        }
        if (e < n && isSentencePunct(full.charAt(e))) {
            e++;
        }
        while (e < n) {
            final char ch = full.charAt(e);
            if (ch == '\n' || ch == '\r') {
                break;
            }
            if (isSentencePunct(ch) && (e + 1 >= n || Character.isWhitespace(full.charAt(e + 1)))) {
                e++;
                break;
            }
            e++;
        }
        while (e > start && Character.isWhitespace(full.charAt(e - 1))) {
            e--;
        }
        return new int[]{clamp(full, start, true), clamp(full, Math.max(start + 1, e), false)};
    }

    public static int[] snapToEnclosingSentences(String full, int start, int end) {
        if (full == null || full.isEmpty()) {
            return new int[]{0, 0};
        }
        final int n = full.length();
        int s = Math.max(0, Math.min(start, n));
        while (s > 0) {
            final char prev = full.charAt(s - 1);
            if (prev == '\n' || prev == '\r') {
                break;
            }
            if (isSentencePunct(prev) && s < n && Character.isWhitespace(full.charAt(s))) {
                break;
            }
            s--;
        }
        while (s < n && Character.isWhitespace(full.charAt(s))) {
            s++;
        }
        int e = Math.max(s, Math.min(end, n));
        while (e > s && isSentencePunct(full.charAt(e - 1)) && (e >= n || Character.isWhitespace(full.charAt(e)))) {
            return new int[]{clamp(full, s, true), clamp(full, e, false)};
        }
        while (e < n) {
            final char ch = full.charAt(e);
            if (ch == '\n' || ch == '\r') {
                break;
            }
            if (isSentencePunct(ch) && (e + 1 >= n || Character.isWhitespace(full.charAt(e + 1)))) {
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
        return new int[]{clamp(full, s, true), clamp(full, e, false)};
    }

    /// Click-a-word resizing: expands outward when clicking outside the selection, or snaps the
    /// nearer edge inward when clicking inside (always keeping at least 1 word selected).
    public static int[] resizeByWordClick(String full, int start, int end, int wordStart, int wordEnd) {
        final List<WordToken> tokens = tokenizeWords(full);
        if (tokens.isEmpty()) {
            return new int[]{0, 0};
        }
        if (wordStart < start) {
            return new int[]{clamp(full, wordStart, true), clamp(full, end, false)};
        }
        if (wordEnd > end) {
            return new int[]{clamp(full, start, true), clamp(full, wordEnd, false)};
        }
        final int sIdx = firstTokenIntersecting(tokens, start, end);
        final int eIdx = lastTokenIntersecting(tokens, start, end);
        if (sIdx == eIdx) {
            return new int[]{clamp(full, tokens.get(sIdx).start, true), clamp(full, tokens.get(eIdx).end, false)};
        }
        int clickedIdx = sIdx;
        for (int i = sIdx; i <= eIdx; i++) {
            final WordToken t = tokens.get(i);
            if (t.start <= wordStart && t.end >= wordEnd) {
                clickedIdx = i;
                break;
            }
        }
        final int distFromStart = clickedIdx - sIdx;
        final int distFromEnd = eIdx - clickedIdx;
        if (distFromStart <= distFromEnd) {
            return new int[]{clamp(full, tokens.get(clickedIdx).start, true), clamp(full, tokens.get(eIdx).end, false)};
        }
        return new int[]{clamp(full, tokens.get(sIdx).start, true), clamp(full, tokens.get(clickedIdx).end, false)};
    }

    public static InitialSlice resolveInitialSlice(
            WtiCitationStatement stmt,
            String linkTarget,
            String existingQuote) {
        final String full = stmt.getFullText();
        final String pinnedDigest = WtiCitationStatement.parseRevisionDigest(linkTarget);
        final int[] bounds = WtiCitationStatement.parseSliceBounds(linkTarget);

        // Strict digest verification: never clamp or retarget a stale pinned citation!
        if (!pinnedDigest.isEmpty()) {
            if (!stmt.hasSourceDigest()) {
                return new InitialSlice(0, 0, false, InitialSlice.VerificationStatus.MISSING_PROOF,
                        pinnedDigest, "");
            }
            if (!pinnedDigest.equals(stmt.getSourceDigest())) {
                return InitialSlice.sourceChanged(pinnedDigest, stmt.getSourceDigest());
            }
            if (bounds != null && bounds[0] >= 0 && bounds[1] <= full.length() && bounds[1] > bounds[0]) {
                return new InitialSlice(
                        bounds[0],
                        bounds[1],
                        false,
                        InitialSlice.VerificationStatus.VERIFIED,
                        pinnedDigest,
                        stmt.getSourceDigest());
            }
            return InitialSlice.sourceChanged(pinnedDigest, stmt.getSourceDigest());
        }

        // Legacy/static statements without an @digest pin.
        if (bounds != null && bounds[0] >= 0 && bounds[1] <= full.length() && bounds[1] > bounds[0]) {
            final String slice = full.substring(bounds[0], bounds[1]);
            if (existingQuote == null || existingQuote.isEmpty() || slice.equals(existingQuote)) {
                return new InitialSlice(bounds[0], bounds[1], false);
            }
        }
        if (existingQuote != null && !existingQuote.isEmpty()) {
            final int idx = full.indexOf(existingQuote);
            if (idx >= 0) {
                return new InitialSlice(idx, idx + existingQuote.length(), bounds != null);
            }
        }
        if (bounds != null && bounds[0] < full.length()) {
            final int s = clamp(full, bounds[0], true);
            final int e = clamp(full, Math.min(full.length(), Math.max(s + 1, bounds[1])), false);
            return new InitialSlice(s, e, true);
        }
        return new InitialSlice(0, full.length(), false);
    }

    public static int firstTokenIntersecting(List<WordToken> tokens, int start, int end) {
        for (int i = 0; i < tokens.size(); i++) {
            final WordToken t = tokens.get(i);
            if (t.end > start && t.start < end) {
                return i;
            }
        }
        for (int i = 0; i < tokens.size(); i++) {
            if (tokens.get(i).start >= start) {
                return i;
            }
        }
        return Math.max(0, tokens.size() - 1);
    }

    public static int lastTokenIntersecting(List<WordToken> tokens, int start, int end) {
        int last = -1;
        for (int i = 0; i < tokens.size(); i++) {
            final WordToken t = tokens.get(i);
            if (t.end > start && t.start < end) {
                last = i;
            }
        }
        return last >= 0 ? last : firstTokenIntersecting(tokens, start, end);
    }

    private static int clamp(String full, int offset, boolean preferBackward) {
        return WtiParserContextHelper.clampToCodePointBoundary(full, offset, preferBackward);
    }

    private static boolean isSentencePunct(char c) {
        return c == '.' || c == '!' || c == '?';
    }
}
