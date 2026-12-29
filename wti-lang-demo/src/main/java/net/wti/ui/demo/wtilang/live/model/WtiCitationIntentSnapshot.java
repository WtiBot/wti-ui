package net.wti.ui.demo.wtilang.live.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Immutable snapshot describing the active citation workflow (`@person`, statement search,
/// or interactive chunk resizer) anchored to a source range.
public final class WtiCitationIntentSnapshot {

    public enum Mode {
        PERSON_PICK,
        STATEMENT_SEARCH,
        RESIZE_CHUNK
    }

    private final Mode mode;
    private final int triggerStart;
    private final int triggerEnd;
    private final String authorHandle;
    private final String queryText;
    private final List<WtiCitationProvider.PersonSummary> authors;
    private final List<WtiCitationProvider.StatementMatch> matches;
    private final int selectedIndex;
    private final boolean popupFocused;
    private final String sourceLabel;
    private final WtiCitationStatement statement;
    private final int sliceStart;
    private final int sliceEnd;
    private final boolean rematchedAfterEdit;
    private final String unavailableReason;

    private WtiCitationIntentSnapshot(
            Mode mode,
            int triggerStart,
            int triggerEnd,
            String authorHandle,
            String queryText,
            List<WtiCitationProvider.PersonSummary> authors,
            List<WtiCitationProvider.StatementMatch> matches,
            int selectedIndex,
            boolean popupFocused,
            String sourceLabel,
            WtiCitationStatement statement,
            int sliceStart,
            int sliceEnd,
            boolean rematchedAfterEdit,
            String unavailableReason) {
        this.mode = mode;
        this.triggerStart = triggerStart;
        this.triggerEnd = triggerEnd;
        this.authorHandle = WtiCitationStatement.normalizeHandle(authorHandle);
        this.queryText = queryText == null ? "" : queryText;
        this.authors = authors == null
                ? Collections.<WtiCitationProvider.PersonSummary>emptyList()
                : Collections.unmodifiableList(new ArrayList<WtiCitationProvider.PersonSummary>(authors));
        this.matches = matches == null
                ? Collections.<WtiCitationProvider.StatementMatch>emptyList()
                : Collections.unmodifiableList(new ArrayList<WtiCitationProvider.StatementMatch>(matches));
        this.selectedIndex = selectedIndex;
        this.popupFocused = popupFocused;
        this.sourceLabel = sourceLabel == null ? "" : sourceLabel;
        this.statement = statement;
        this.sliceStart = sliceStart;
        this.sliceEnd = sliceEnd;
        this.rematchedAfterEdit = rematchedAfterEdit;
        this.unavailableReason = unavailableReason == null ? "" : unavailableReason;
    }

    public static WtiCitationIntentSnapshot personPick(
            int triggerStart,
            int triggerEnd,
            String prefix,
            List<WtiCitationProvider.PersonSummary> authors,
            int selectedIndex) {
        return new WtiCitationIntentSnapshot(
                Mode.PERSON_PICK,
                triggerStart,
                triggerEnd,
                prefix,
                prefix,
                authors,
                null,
                selectedIndex,
                false,
                "",
                null,
                0,
                0,
                false,
                "");
    }

    public static WtiCitationIntentSnapshot statementSearch(
            int triggerStart,
            int triggerEnd,
            String authorHandle,
            String queryText,
            List<WtiCitationProvider.StatementMatch> matches,
            int selectedIndex,
            boolean popupFocused) {
        return new WtiCitationIntentSnapshot(
                Mode.STATEMENT_SEARCH,
                triggerStart,
                triggerEnd,
                authorHandle,
                queryText,
                null,
                matches,
                selectedIndex,
                popupFocused,
                "",
                null,
                0,
                0,
                false,
                "");
    }

    public static WtiCitationIntentSnapshot resizeChunk(
            int triggerStart,
            int triggerEnd,
            String authorHandle,
            String sourceLabel,
            WtiCitationStatement statement,
            int sliceStart,
            int sliceEnd,
            boolean rematchedAfterEdit,
            String unavailableReason) {
        return new WtiCitationIntentSnapshot(
                Mode.RESIZE_CHUNK,
                triggerStart,
                triggerEnd,
                authorHandle,
                "",
                null,
                null,
                0,
                true,
                sourceLabel,
                statement,
                sliceStart,
                sliceEnd,
                rematchedAfterEdit,
                unavailableReason);
    }

    public Mode getMode() {
        return mode;
    }

    public int getTriggerStart() {
        return triggerStart;
    }

    public int getTriggerEnd() {
        return triggerEnd;
    }

    public String getAuthorHandle() {
        return authorHandle;
    }

    public String getQueryText() {
        return queryText;
    }

    public List<WtiCitationProvider.PersonSummary> getAuthors() {
        return authors;
    }

    public List<WtiCitationProvider.StatementMatch> getMatches() {
        return matches;
    }

    public int getSelectedIndex() {
        return selectedIndex;
    }

    public boolean isPopupFocused() {
        return popupFocused;
    }

    public String getSourceLabel() {
        return sourceLabel;
    }

    public WtiCitationStatement getStatement() {
        return statement;
    }

    public int getSliceStart() {
        return sliceStart;
    }

    public int getSliceEnd() {
        return sliceEnd;
    }

    public boolean isRematchedAfterEdit() {
        return rematchedAfterEdit;
    }

    public String getUnavailableReason() {
        return unavailableReason;
    }
}
