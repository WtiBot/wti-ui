package net.wti.ui.demo.wtilang.live.model;

import de.mocra.cy.lang.parse.ParseResult;
import de.mocra.cy.lang.parse.TextEdit;

import java.util.Collections;
import java.util.List;

/// Owns the live `@citation` state machine (`PERSON_PICK`, `STATEMENT_SEARCH`, `RESIZE_CHUNK`),
/// delegating r2 parsing/formatting to {@link WtiCitationHelper} and range math to
/// {@link WtiCitationRangeMath}.
final class WtiCitationController {

    static final class ActionPlan {
        final TextEdit edit;
        final int newCaret;
        final WtiLiveUndoStack.EditKind editKind;
        final boolean structural;
        final String statusMessage;
        final WtiCitationIntentSnapshot.Mode nextMode;
        final int nextStart;
        final int nextEnd;
        final String nextHandle;
        final String nextQuery;
        final boolean nextPopupFocused;
        final String nextSourceLabel;
        final WtiCitationStatement nextStatement;
        final int nextSliceStart;
        final int nextSliceEnd;
        final boolean nextRematched;
        final String nextUnavailableReason;

        private ActionPlan(
                TextEdit edit,
                int newCaret,
                WtiLiveUndoStack.EditKind editKind,
                boolean structural,
                String statusMessage,
                WtiCitationIntentSnapshot.Mode nextMode,
                int nextStart,
                int nextEnd,
                String nextHandle,
                String nextQuery,
                boolean nextPopupFocused,
                String nextSourceLabel,
                WtiCitationStatement nextStatement,
                int nextSliceStart,
                int nextSliceEnd,
                boolean nextRematched,
                String nextUnavailableReason) {
            this.edit = edit;
            this.newCaret = newCaret;
            this.editKind = editKind;
            this.structural = structural;
            this.statusMessage = statusMessage == null ? "" : statusMessage;
            this.nextMode = nextMode;
            this.nextStart = nextStart;
            this.nextEnd = nextEnd;
            this.nextHandle = nextHandle == null ? "" : nextHandle;
            this.nextQuery = nextQuery == null ? "" : nextQuery;
            this.nextPopupFocused = nextPopupFocused;
            this.nextSourceLabel = nextSourceLabel == null ? "" : nextSourceLabel;
            this.nextStatement = nextStatement;
            this.nextSliceStart = nextSliceStart;
            this.nextSliceEnd = nextSliceEnd;
            this.nextRematched = nextRematched;
            this.nextUnavailableReason = nextUnavailableReason == null ? "" : nextUnavailableReason;
        }

        static ActionPlan noEditOpenResize(
                int start,
                int end,
                String handle,
                String sourceLabel,
                WtiCitationStatement stmt,
                int sliceStart,
                int sliceEnd,
                boolean rematched,
                String unavailableReason,
                String status) {
            return new ActionPlan(
                    null, -1, null, false, status,
                    WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK,
                    start, end, handle, "", true,
                    sourceLabel, stmt, sliceStart, sliceEnd, rematched, unavailableReason);
        }

        static ActionPlan noEditFocusSearch(String status) {
            return new ActionPlan(
                    null, -1, null, false, status,
                    null, -1, -1, "", "", true,
                    "", null, 0, 0, false, "");
        }
    }

    private WtiCitationProvider citationProvider = new InMemoryWtiCitationProvider();
    private WtiCitationIntentSnapshot.Mode mode;
    private int triggerStart = -1;
    private int triggerEnd = -1;
    private String authorHandle = "";
    private String queryText = "";
    private List<WtiCitationProvider.PersonSummary> authors = Collections.emptyList();
    private List<WtiCitationProvider.StatementMatch> matches = Collections.emptyList();
    private int selectedIndex;
    private boolean popupFocused;
    private String sourceLabel = "";
    private WtiCitationStatement statement;
    private int sliceStart;
    private int sliceEnd;
    private boolean rematched;
    private String unavailableReason = "";

    WtiCitationProvider getProvider() {
        return citationProvider;
    }

    void setProvider(WtiCitationProvider provider) {
        this.citationProvider = provider == null ? new InMemoryWtiCitationProvider() : provider;
    }

    boolean isActive() {
        return mode != null;
    }

    boolean isPickerActive() {
        return mode == WtiCitationIntentSnapshot.Mode.PERSON_PICK
                || mode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH;
    }

    boolean isResizerActive() {
        return mode == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK;
    }

    void clear() {
        mode = null;
        triggerStart = -1;
        triggerEnd = -1;
        authorHandle = "";
        queryText = "";
        authors = Collections.emptyList();
        matches = Collections.emptyList();
        selectedIndex = 0;
        popupFocused = false;
        sourceLabel = "";
        statement = null;
        sliceStart = 0;
        sliceEnd = 0;
        rematched = false;
        unavailableReason = "";
    }

    boolean clearIfCaretMovedOutside(int caretOffset) {
        if (mode != null && (caretOffset < triggerStart || caretOffset > triggerEnd)) {
            clear();
            return true;
        }
        return false;
    }

    boolean stepSuggestion(int delta) {
        if (mode == WtiCitationIntentSnapshot.Mode.PERSON_PICK && !authors.isEmpty()) {
            selectedIndex = (selectedIndex + delta + authors.size()) % authors.size();
            return true;
        }
        if (mode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH && !matches.isEmpty()) {
            selectedIndex = (selectedIndex + delta + matches.size()) % matches.size();
            return true;
        }
        return false;
    }

    boolean engageSearchFocus() {
        if (mode != WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            return false;
        }
        popupFocused = true;
        return true;
    }

    boolean updateSearchQuery(String query) {
        if (mode != WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            return false;
        }
        queryText = query == null ? "" : query;
        matches = citationProvider == null
                ? Collections.<WtiCitationProvider.StatementMatch>emptyList()
                : citationProvider.searchStatements(authorHandle, queryText);
        selectedIndex = 0;
        return true;
    }

    boolean refreshTrigger(ParseResult parseResult, String source, int caretOffset) {
        if (citationProvider == null || mode == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            return false;
        }
        final WtiCitationHelper.MentionTrigger trigger =
                WtiCitationHelper.detectMentionTrigger(parseResult, source, caretOffset);
        if (trigger == null) {
            if (isPickerActive()) {
                clear();
                return true;
            }
            return false;
        }
        if (trigger.getKind() == WtiCitationHelper.MentionTrigger.Kind.PERSON_PICK) {
            final List<WtiCitationProvider.PersonSummary> found =
                    citationProvider.listAuthors(trigger.getAuthorHandle());
            if (found.isEmpty()) {
                if (mode != null) {
                    clear();
                    return true;
                }
                return false;
            }
            this.mode = WtiCitationIntentSnapshot.Mode.PERSON_PICK;
            this.triggerStart = trigger.getTriggerStart();
            this.triggerEnd = trigger.getTriggerEnd();
            this.authorHandle = trigger.getAuthorHandle();
            this.queryText = trigger.getAuthorHandle();
            this.authors = found;
            this.matches = Collections.emptyList();
            this.selectedIndex = 0;
            this.popupFocused = false;
            return true;
        }
        openStatementSearch(
                trigger.getTriggerStart(),
                trigger.getTriggerEnd(),
                trigger.getAuthorHandle(),
                trigger.getQueryText(),
                false);
        return true;
    }

    ActionPlan planSelectAuthor(int index, String source, boolean focusPopup) {
        if (mode != WtiCitationIntentSnapshot.Mode.PERSON_PICK || authors.isEmpty()) {
            return null;
        }
        final int idx = Math.max(0, Math.min(index, authors.size() - 1));
        final WtiCitationProvider.PersonSummary person = authors.get(idx);
        final String replacement = "@" + person.getHandle() + ": ";
        final int start = Math.max(0, Math.min(triggerStart, source.length()));
        final int end = Math.max(start, Math.min(triggerEnd, source.length()));
        return new ActionPlan(
                new TextEdit(start, end, replacement),
                start + replacement.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false,
                "Cite @" + person.getHandle() + " \u2014 type words to filter statements",
                WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH,
                start,
                start + replacement.length(),
                person.getHandle(),
                "",
                focusPopup,
                "",
                null,
                0,
                0,
                false,
                "");
    }

    ActionPlan planCommitMatch(int index, ParseResult parseResult, String source) {
        if (mode != WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH || matches.isEmpty()) {
            return null;
        }
        final int idx = Math.max(0, Math.min(index, matches.size() - 1));
        final WtiCitationProvider.StatementMatch match = matches.get(idx);
        final WtiCitationStatement stmt = match.getStatement();
        final int s = Math.max(0, Math.min(match.getSuggestedStart(), stmt.getFullText().length()));
        final int e = Math.max(s, Math.min(match.getSuggestedEnd(), stmt.getFullText().length()));
        final int start = Math.max(0, Math.min(triggerStart, source.length()));
        final int end = Math.max(start, Math.min(triggerEnd, source.length()));
        final boolean insideEmbed = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, start) != null;
        final String formatted = WtiCitationHelper.formatCitation(
                stmt.getAuthorHandle(),
                stmt.getSourceLabel(),
                stmt.buildTarget(s, e),
                stmt.getFullText().substring(s, e),
                insideEmbed);
        return new ActionPlan(
                new TextEdit(start, end, formatted),
                start + formatted.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                true,
                "Inserted @" + stmt.getAuthorHandle() + " citation \u2014 resize chunk or Enter when done",
                WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK,
                start,
                start + formatted.length(),
                stmt.getAuthorHandle(),
                "",
                true,
                stmt.getSourceLabel(),
                stmt,
                s,
                e,
                false,
                "");
    }

    ActionPlan planCommitSelected(ParseResult parseResult, String source) {
        if (mode == WtiCitationIntentSnapshot.Mode.PERSON_PICK) {
            return planSelectAuthor(selectedIndex, source, false);
        }
        if (mode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            return planCommitMatch(selectedIndex, parseResult, source);
        }
        return null;
    }

    ActionPlan planEngageAtCaret(ParseResult parseResult, String source, int caretOffset) {
        if (mode == WtiCitationIntentSnapshot.Mode.PERSON_PICK && !authors.isEmpty()) {
            return planSelectAuthor(selectedIndex, source, true);
        }
        if (mode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            this.popupFocused = true;
            return ActionPlan.noEditFocusSearch("");
        }
        final WtiCitationHelper.CitationNodeInfo info = WtiCitationHelper.findReferenceAtCaret(parseResult, caretOffset);
        if (info == null) {
            return null;
        }
        if (info.hasLink() || info.hasQuote()) {
            WtiCitationStatement resolved = info.hasLink()
                    ? citationProvider.resolveByTarget(info.getLinkTarget())
                    : null;
            if (resolved == null && info.hasQuote()) {
                final List<WtiCitationProvider.StatementMatch> candidates =
                        citationProvider.searchStatements(info.getAuthorHandle(), info.getQuoteText());
                if (!candidates.isEmpty()) {
                    resolved = candidates.get(0).getStatement();
                }
            }
            if (resolved == null) {
                return ActionPlan.noEditOpenResize(
                        info.getNodeStart(),
                        info.getNodeEnd(),
                        info.getAuthorHandle(),
                        info.getLinkLabel(),
                        null,
                        0,
                        0,
                        false,
                        "Original statement unavailable \u2014 citation pin preserved",
                        "Cited source unavailable");
            }
            final WtiCitationRangeMath.InitialSlice initial =
                    WtiCitationRangeMath.resolveInitialSlice(resolved, info.getLinkTarget(), info.getQuoteText());
            if (initial.isSourceChanged()) {
                return ActionPlan.noEditOpenResize(
                        info.getNodeStart(),
                        info.getNodeEnd(),
                        resolved.getAuthorHandle(),
                        info.getLinkLabel(),
                        null,
                        0,
                        0,
                        false,
                        "Source changed since citation (pinned @" + initial.pinnedDigest
                                + ", current @" + initial.currentDigest
                                + ") \u2014 exact saved revision unavailable; pin preserved",
                        "Source changed \u2014 pin preserved");
            }
            final String label = info.getLinkLabel().isEmpty() ? resolved.getSourceLabel() : info.getLinkLabel();
            return ActionPlan.noEditOpenResize(
                    info.getNodeStart(),
                    info.getNodeEnd(),
                    resolved.getAuthorHandle(),
                    label,
                    resolved,
                    initial.start,
                    initial.end,
                    initial.rematchedAfterEdit,
                    "",
                    "Resizing @" + resolved.getAuthorHandle() + " citation");
        }
        final String replacement = "@" + info.getAuthorHandle() + ": ";
        return new ActionPlan(
                new TextEdit(info.getNodeStart(), info.getNodeEnd(), replacement),
                info.getNodeStart() + replacement.length(),
                WtiLiveUndoStack.EditKind.STRUCTURAL,
                false,
                "Cite @" + info.getAuthorHandle() + " \u2014 search statements",
                WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH,
                info.getNodeStart(),
                info.getNodeStart() + replacement.length(),
                info.getAuthorHandle(),
                "",
                true,
                "",
                null,
                0,
                0,
                false,
                "");
    }

    ActionPlan planResize(
            int newSliceStart,
            int newSliceEnd,
            ParseResult parseResult,
            String source,
            boolean structuralUndo) {
        if (mode != WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK || statement == null) {
            return null;
        }
        final String full = statement.getFullText();
        if (full.isEmpty()) {
            return null;
        }
        final int s = WtiParserContextHelper.clampToCodePointBoundary(full, newSliceStart, true);
        int e = WtiParserContextHelper.clampToCodePointBoundary(full, newSliceEnd, false);
        if (e <= s) {
            e = Math.min(full.length(), WtiParserContextHelper.stepCodePoint(full, s, 1));
        }
        final int nodeStart = Math.max(0, Math.min(triggerStart, source.length()));
        final int nodeEnd = Math.max(nodeStart, Math.min(triggerEnd, source.length()));
        final boolean insideEmbed = WtiParserContextHelper.findEnclosingEmbedForBody(parseResult, nodeStart) != null;
        final String formatted = WtiCitationHelper.formatCitation(
                statement.getAuthorHandle(),
                sourceLabel,
                statement.buildTarget(s, e),
                full.substring(s, e),
                insideEmbed);
        return new ActionPlan(
                new TextEdit(nodeStart, nodeEnd, formatted),
                nodeStart + formatted.length(),
                structuralUndo ? WtiLiveUndoStack.EditKind.STRUCTURAL : WtiLiveUndoStack.EditKind.TYPING_RUN,
                false,
                "Resized @" + statement.getAuthorHandle() + " citation (" + (e - s) + " chars)",
                WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK,
                nodeStart,
                nodeStart + formatted.length(),
                statement.getAuthorHandle(),
                "",
                true,
                sourceLabel,
                statement,
                s,
                e,
                false,
                "");
    }

    void applyPostPlanState(ActionPlan plan) {
        if (plan == null || plan.nextMode == null) {
            return;
        }
        if (plan.nextMode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            openStatementSearch(
                    plan.nextStart,
                    plan.nextEnd,
                    plan.nextHandle,
                    plan.nextQuery,
                    plan.nextPopupFocused);
        } else if (plan.nextMode == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            this.mode = WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK;
            this.triggerStart = plan.nextStart;
            this.triggerEnd = plan.nextEnd;
            this.authorHandle = WtiCitationStatement.normalizeHandle(plan.nextHandle);
            this.sourceLabel = plan.nextSourceLabel;
            this.statement = plan.nextStatement;
            this.sliceStart = plan.nextSliceStart;
            this.sliceEnd = plan.nextSliceEnd;
            this.rematched = plan.nextRematched;
            this.unavailableReason = plan.nextUnavailableReason;
            this.authors = Collections.emptyList();
            this.matches = Collections.emptyList();
            this.popupFocused = true;
        }
    }

    WtiCitationIntentSnapshot toSnapshot() {
        if (mode == WtiCitationIntentSnapshot.Mode.PERSON_PICK) {
            return WtiCitationIntentSnapshot.personPick(triggerStart, triggerEnd, queryText, authors, selectedIndex);
        }
        if (mode == WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH) {
            return WtiCitationIntentSnapshot.statementSearch(
                    triggerStart, triggerEnd, authorHandle, queryText, matches, selectedIndex, popupFocused);
        }
        if (mode == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            return WtiCitationIntentSnapshot.resizeChunk(
                    triggerStart, triggerEnd, authorHandle, sourceLabel,
                    statement, sliceStart, sliceEnd, rematched, unavailableReason);
        }
        return null;
    }

    private void openStatementSearch(
            int start,
            int end,
            String handle,
            String query,
            boolean focusPopup) {
        this.mode = WtiCitationIntentSnapshot.Mode.STATEMENT_SEARCH;
        this.triggerStart = start;
        this.triggerEnd = end;
        this.authorHandle = WtiCitationStatement.normalizeHandle(handle);
        this.queryText = query == null ? "" : query;
        this.authors = Collections.emptyList();
        this.matches = citationProvider == null
                ? Collections.<WtiCitationProvider.StatementMatch>emptyList()
                : citationProvider.searchStatements(this.authorHandle, this.queryText);
        this.selectedIndex = 0;
        this.popupFocused = focusPopup;
        this.statement = null;
        this.unavailableReason = "";
    }
}
