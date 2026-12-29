package net.wti.ui.demo.wtilang.live.model;

import java.util.List;

/// Provider interface for `@person` tag autocomplete, statement text search, and backlink resolution.
public interface WtiCitationProvider {

    final class PersonSummary {
        private final String handle;
        private final String displayName;
        private final int statementCount;
        private final String latestPreview;

        public PersonSummary(String handle, String displayName, int statementCount, String latestPreview) {
            this.handle = WtiCitationStatement.normalizeHandle(handle);
            this.displayName = displayName == null || displayName.isEmpty() ? this.handle : displayName;
            this.statementCount = statementCount;
            this.latestPreview = latestPreview == null ? "" : latestPreview;
        }

        public String getHandle() {
            return handle;
        }

        public String getDisplayName() {
            return displayName;
        }

        public int getStatementCount() {
            return statementCount;
        }

        public String getLatestPreview() {
            return latestPreview;
        }
    }

    final class StatementMatch {
        private final WtiCitationStatement statement;
        private final int suggestedStart;
        private final int suggestedEnd;
        private final int score;

        public StatementMatch(
                WtiCitationStatement statement,
                int suggestedStart,
                int suggestedEnd,
                int score) {
            this.statement = statement;
            this.suggestedStart = suggestedStart;
            this.suggestedEnd = suggestedEnd;
            this.score = score;
        }

        public WtiCitationStatement getStatement() {
            return statement;
        }

        public int getSuggestedStart() {
            return suggestedStart;
        }

        public int getSuggestedEnd() {
            return suggestedEnd;
        }

        public int getScore() {
            return score;
        }

        public String getPreviewSlice() {
            final String full = statement.getFullText();
            final int s = Math.max(0, Math.min(suggestedStart, full.length()));
            final int e = Math.max(s, Math.min(suggestedEnd, full.length()));
            final String chunk = full.substring(s, e);
            final String prefix = s > 0 ? "\u2026" : "";
            final String suffix = e < full.length() ? "\u2026" : "";
            return prefix + chunk + suffix;
        }
    }

    List<PersonSummary> listAuthors(String handlePrefix);

    List<StatementMatch> searchStatements(String authorHandle, String query);

    WtiCitationStatement resolveByTarget(String linkTarget);
}
