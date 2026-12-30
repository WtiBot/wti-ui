package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.InMemoryWtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/// Live multi-panel showcase demonstrating many independent WTI-lang editor panels rendered
/// simultaneously inside one app view, all sharing a single {@link WtiEditorWorkspaceHost}.
///
/// Persists ordered card metadata via {@link WtiBoardManifestStore}, reloads each card's exact
/// stored bytes by ID on startup, highlights the active card unmistakably, tracks per-card
/// dirty/saved/conflict/pin health, and offers an explicit `Save All` summary that never hides
/// a failed card.
public final class WtiMultiPanelBoardView extends Table {

    public interface HostListener {
        void onActiveSourceChanged(String panelTitle, String source, String statusMessage);

        default void onCitationJumpRequested(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
        }
    }

    public static final class SaveAllSummary {
        public final int savedCount;
        public final int unchangedCount;
        public final List<String> failures;

        final int firstFailed;
        private final WtiSaveReceipt.Status firstFailureStatus;

        SaveAllSummary(int savedCount, int unchangedCount, List<String> failures, int firstFailed,
                       WtiSaveReceipt.Status firstFailureStatus) {
            this.firstFailed = firstFailed;
            this.firstFailureStatus = firstFailureStatus;
            this.savedCount = savedCount;
            this.unchangedCount = unchangedCount;
            this.failures = Collections.unmodifiableList(new ArrayList<String>(failures));
        }

        public boolean hasFailures() {
            return !failures.isEmpty();
        }

        WtiSaveReceipt.Status getFirstFailureStatus() {
            return firstFailureStatus;
        }

        boolean isConflictFailure() {
            return firstFailureStatus == WtiSaveReceipt.Status.CONFLICT;
        }

        String recoveryGuidance() {
            return isConflictFailure()
                    ? "Copy your edits before reopening."
                    : "Retry Save All.";
        }

        public String toSummaryLine() {
            final StringBuilder sb = new StringBuilder();
            sb.append("Save All: ").append(savedCount).append(" saved");
            if (unchangedCount > 0) {
                sb.append(", ").append(unchangedCount).append(" unchanged");
            }
            if (!failures.isEmpty()) {
                sb.append(", ").append(failures.size()).append(" FAILED (")
                        .append(failures.get(0))
                        .append(failures.size() > 1 ? ", +" + (failures.size() - 1) + " more" : "")
                        .append("). Board metadata unsaved. ")
                        .append(recoveryGuidance());
            }
            return sb.toString();
        }
    }

    private static final Pattern PAGE_ID = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_.-]*");
    private static final int MAX_PAGE_ID_SLUG_LENGTH = 40;

    private static final String CARD2_SOURCE =
            "@alice: \"Click Edit or Ctrl+Shift+R to unlock this note. "
                    + "That protects agent logs and review notes from accidental edits.\"\n";

    private final WtiEditorWorkspaceHost workspaceHost;
    private final WtiLinkTargetProvider targetProvider;
    private final WtiCitationProvider citationProvider;
    private final WtiDocumentStore documentStore;
    private final HostListener hostListener;
    private final WtiBoardManifestStore boardStore;
    private final WtiLiveEditorTheme theme;

    private final Label countLabel;
    private final Label activeLabel;
    private final TextButton newPageButton;
    private final Table newPageBar;
    private final TextField newPageTitleField;
    private final Cell<Table> newPageSlot;
    private final Label saveSummaryLabel;
    private final Table cardsColumn;
    private final List<WtiStructuredDocumentView> panels = new ArrayList<WtiStructuredDocumentView>();
    private final List<WtiBoardCardFrame> frames = new ArrayList<WtiBoardCardFrame>();
    private ScrollPane enclosingScrollPane;
    private String lastActiveDocId;
    private boolean syncingStage;
    private boolean loadingInitialCards;
    private boolean refreshingPinHealth;

    public WtiMultiPanelBoardView(
            WtiEditorWorkspaceHost workspaceHost,
            WtiLinkTargetProvider targetProvider,
            WtiDocumentStore documentStore,
            HostListener hostListener) {
        this(workspaceHost, targetProvider, new InMemoryWtiCitationProvider(), documentStore, hostListener);
    }

    public WtiMultiPanelBoardView(
            WtiEditorWorkspaceHost workspaceHost,
            WtiLinkTargetProvider targetProvider,
            WtiCitationProvider baseCitationProvider,
            WtiDocumentStore documentStore,
            HostListener hostListener) {
        this.workspaceHost = workspaceHost;
        this.targetProvider = new WtiCrossPanelLinkTargetProvider(targetProvider, workspaceHost);
        this.citationProvider = baseCitationProvider instanceof WtiCrossPanelCitationProvider
                ? baseCitationProvider
                : new WtiCrossPanelCitationProvider(baseCitationProvider, workspaceHost);
        this.documentStore = documentStore;
        this.boardStore = new WtiBoardManifestStore(documentStore);
        this.hostListener = hostListener;
        this.theme = workspaceHost.getSharedTheme();

        top().left();

        final Table header = new Table();
        if (theme.getToolbarBg() != null) {
            header.setBackground(theme.getToolbarBg());
        }
        header.pad(4f, 8f, 4f, 8f);
        header.left();

        this.countLabel = new Label("", theme.getDarkStatusStyle());
        this.countLabel.setAlignment(Align.left);
        this.activeLabel = new Label("", theme.getDarkMutedStyle());
        this.activeLabel.setEllipsis(true);

        final TextButton saveAllButton = new TextButton("Save All", theme.getLightToolbarButtonStyle());
        saveAllButton.pad(2f, 8f, 2f, 8f);
        saveAllButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                saveAllPanels();
            }
        });

        this.newPageButton = new TextButton("+ New Page", theme.getLightToolbarButtonStyle());
        this.newPageButton.pad(2f, 8f, 2f, 8f);
        this.newPageButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                openNewPageBar();
            }
        });

        this.newPageTitleField = new TextField("", theme.getFieldStyle());
        this.newPageTitleField.setMessageText("New page title...");
        this.newPageTitleField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    submitNewPageBar();
                    return true;
                }
                if (keycode == Input.Keys.ESCAPE) {
                    closeNewPageBar(true);
                    return true;
                }
                return false;
            }
        });

        final TextButton createPageButton = new TextButton("Create", theme.getLightToolbarButtonStyle());
        createPageButton.pad(2f, 8f, 2f, 8f);
        createPageButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                submitNewPageBar();
            }
        });

        final TextButton cancelNewPageButton = new TextButton("Cancel", theme.getLightToolbarButtonStyle());
        cancelNewPageButton.pad(2f, 8f, 2f, 8f);
        cancelNewPageButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                closeNewPageBar(true);
            }
        });

        this.newPageBar = new Table();
        if (theme.getBreadcrumbBg() != null) {
            this.newPageBar.setBackground(theme.getBreadcrumbBg());
        }
        this.newPageBar.pad(4f, 8f, 4f, 8f);
        this.newPageBar.left();
        this.newPageBar.add(new Label("New page:", theme.getDarkStatusStyle())).left().padRight(6f);
        this.newPageBar.add(newPageTitleField).growX().minWidth(120f).padRight(6f);
        this.newPageBar.add(createPageButton).padRight(4f);
        this.newPageBar.add(cancelNewPageButton);

        this.saveSummaryLabel = new Label("", theme.getDarkStatusStyle());
        this.saveSummaryLabel.setWrap(true);
        this.saveSummaryLabel.setAlignment(Align.left);
        this.saveSummaryLabel.setVisible(false);

        header.add(countLabel).padRight(8f);
        header.add(activeLabel).growX().minWidth(60f).left().padRight(6f);
        header.add(saveAllButton).padRight(4f);
        header.add(newPageButton).right();

        this.cardsColumn = new Table();
        this.cardsColumn.top().left();

        add(header).growX().padBottom(4f).row();
        this.newPageSlot = add((Table) null).growX();
        row();
        add(saveSummaryLabel).growX().padLeft(8f).padRight(8f).padBottom(4f).row();
        add(cardsColumn).growX().top().left();

        workspaceHost.addActivePanelListener(new WtiEditorWorkspaceHost.ActivePanelListener() {
            @Override
            public void onActivePanelChanged(WtiStructuredDocumentView activeView) {
                for (int i = 0; i < frames.size(); i++) {
                    frames.get(i).setFocused(frames.get(i).getCardView() == activeView);
                }
                final int idx = panels.indexOf(activeView);
                if (idx >= 0) {
                    if (!syncingStage) {
                        lastActiveDocId = activeView.getSession().getDocumentId();
                        closeNewPageBar(false);
                    }
                    final String title = activeView.getPanelTitle();
                    activeLabel.setText("Active: " + title);
                    if (WtiMultiPanelBoardView.this.hostListener != null) {
                        WtiMultiPanelBoardView.this.hostListener.onActiveSourceChanged(
                                title,
                                activeView.getSession().getSource(),
                                activeView.getSession().getSnapshot().getStatusMessage());
                    }
                }
            }
        });

        loadingInitialCards = true;
        try {
            loadPersistedOrSeedCards();
        } finally {
            loadingInitialCards = false;
        }
        refreshAllPinHealth();
    }

    public void setEnclosingScrollPane(ScrollPane scrollPane) {
        this.enclosingScrollPane = scrollPane;
        for (int i = 0; i < panels.size(); i++) {
            panels.get(i).setEnclosingScrollPane(scrollPane);
        }
    }

    public int getPanelCount() {
        return panels.size();
    }

    /// Opens the inline New Page prompt bar and focuses its title input field.
    public void openNewPageBar() {
        for (int i = 0; i < frames.size(); i++) {
            frames.get(i).cancelInlineRename(false);
        }
        if (newPageSlot.getActor() != newPageBar) {
            newPageSlot.setActor(newPageBar).padBottom(4f);
            newPageTitleField.setText("");
            invalidateHierarchy();
        }
        final Stage stage = getStage();
        if (stage != null) {
            stage.setKeyboardFocus(newPageTitleField);
        }
    }

    /// Creates a new editable page with a collision-safe canonical ID, selects and reveals it,
    /// and persists it through {@link WtiBoardManifestStore} without force-saving other drafts.
    public WtiStructuredDocumentView createNewPage(String requestedTitle) {
        final String cleanTitle = WtiBoardManifestStore.sanitizeField(requestedTitle);
        if (cleanTitle.isEmpty()) {
            showWarning("Page title cannot be empty.");
            return null;
        }
        final SaveAllSummary preflight = boardStore.preflightAddCard();
        if (preflight.hasFailures()) {
            showWarning("Cannot add page: "
                    + formatFailureDetail(preflight) + " " + preflight.recoveryGuidance());
            return null;
        }
        final String docId = allocateNewPageId(cleanTitle);
        final WtiStructuredDocumentView created = addPanel(docId, cleanTitle, "", false);
        lastActiveDocId = docId;
        if (getStage() != null) {
            if (!created.focusAndRevealPageCaret()) {
                workspaceHost.setActiveView(created);
            }
        }
        persistManifestAfterNewPage(docId);
        return created;
    }

    /// Renames an unlocked page's display title while keeping its canonical `docId` immutable.
    public boolean renamePanel(String docId, String newTitle) {
        final int idx = indexOfPanelById(docId);
        if (idx < 0) {
            return false;
        }
        final WtiStructuredDocumentView view = panels.get(idx);
        if (view.getSession().isReadOnly()) {
            showWarning("Read-only card: unlock it to rename.");
            return false;
        }
        final String cleanTitle = WtiBoardManifestStore.sanitizeField(newTitle);
        if (cleanTitle.isEmpty()) {
            showWarning("Page title cannot be empty.");
            return false;
        }
        if (cleanTitle.equals(view.getPanelTitle())) {
            return true;
        }
        if (!boardStore.renameCard(docId, cleanTitle)) {
            showWarning("Read-only card: unlock it to rename.");
            return false;
        }
        view.setPanelTitle(cleanTitle);
        frames.get(idx).setTitle(cleanTitle);
        if (workspaceHost.getActiveView() == view) {
            activeLabel.setText("Active: " + cleanTitle);
            if (hostListener != null) {
                hostListener.onActiveSourceChanged(
                        cleanTitle,
                        view.getSession().getSource(),
                        view.getSession().getSnapshot().getStatusMessage());
            }
        }
        refreshSiblingPinHealth(docId);
        persistManifest();
        return true;
    }

    /// Selects, focuses, and reveals the mounted board page matching `docId`.
    public boolean selectPanel(String docId) {
        final WtiStructuredDocumentView target = findPanelById(docId);
        if (target == null) {
            return false;
        }
        lastActiveDocId = docId;
        if (getStage() != null) {
            if (!target.focusAndRevealPageCaret()) {
                workspaceHost.setActiveView(target);
            }
        }
        return true;
    }

    /// Returns the mounted panel matching `docId`, or null when absent.
    public WtiStructuredDocumentView findPanelById(String docId) {
        final int idx = indexOfPanelById(docId);
        return idx >= 0 ? panels.get(idx) : null;
    }

    /// Returns the canonical `docId` of the currently selected board page, or empty when none.
    public String getSelectedPageId() {
        final String active = activeDocIdForManifest();
        return active == null ? "" : active;
    }

    TextButton getNewPageButton() {
        return newPageButton;
    }

    TextField getNewPageTitleField() {
        return newPageTitleField;
    }

    boolean isNewPageBarVisible() {
        return newPageSlot.getActor() == newPageBar;
    }

    WtiBoardCardFrame findFrameById(String docId) {
        final int idx = indexOfPanelById(docId);
        return idx >= 0 ? frames.get(idx) : null;
    }

    @Override
    protected void setStage(Stage stage) {
        final Stage oldStage = getStage();
        final boolean changing = oldStage != stage;
        if (stage == null) {
            closeNewPageBar(false);
        }
        if (changing) {
            syncingStage = true;
        }
        try {
            super.setStage(stage);
        } finally {
            syncingStage = false;
        }
        if (stage != null && changing) {
            restoreVisibleSelection();
        }
    }

    public SaveAllSummary saveAllPanels() {
        final SaveAllSummary summary = boardStore.persist(true, activeDocIdForManifest());
        showSummary(summary);
        if (summary.firstFailed >= 0) {
            // addPanel registers cards and panels in the same order, so their indices must stay aligned.
            panels.get(summary.firstFailed).focusCaretBlock();
        }
        return summary;
    }

    private void showSummary(SaveAllSummary summary) {
        saveSummaryLabel.setText(summary.toSummaryLine());
        saveSummaryLabel.setStyle(summary.hasFailures() ? theme.getDarkWarningStyle() : theme.getDarkStatusStyle());
        saveSummaryLabel.setVisible(true);
    }

    private void showWarning(String message) {
        saveSummaryLabel.setText(message);
        saveSummaryLabel.setStyle(theme.getDarkWarningStyle());
        saveSummaryLabel.setVisible(true);
    }

    public boolean jumpToPanelStatement(String panelDocId, int sliceStart, int sliceEnd) {
        for (int i = 0; i < panels.size(); i++) {
            final WtiStructuredDocumentView view = panels.get(i);
            if (panelDocId != null && panelDocId.equals(view.getSession().getDocumentId())) {
                final String raw = view.getSession().getSource();
                final int quoteIdx = raw.indexOf('"');
                final int shift = (raw.trim().startsWith("@") && quoteIdx >= 0) ? quoteIdx + 1 : 0;
                return jumpExact(i, shift + sliceStart, shift + sliceEnd);
            }
        }
        return false;
    }

    /// Strict digest-verified jump using the exact raw `sourceBaseOffset` recorded with the statement.
    public boolean jumpToPanelStatement(
            WtiCitationStatement statement,
            String pinnedDigest,
            int sliceStart,
            int sliceEnd) {
        if (statement == null || statement.getPanelDocId().isEmpty()) {
            return false;
        }
        final String panelDocId = statement.getPanelDocId();
        for (int i = 0; i < panels.size(); i++) {
            final WtiStructuredDocumentView view = panels.get(i);
            if (panelDocId.equals(view.getSession().getDocumentId())) {
                final String raw = view.getSession().getSource();
                if (pinnedDigest != null && !pinnedDigest.isEmpty()) {
                    final String currentDigest = WtiCitationStatement.shortSha256Hex(raw);
                    if (!pinnedDigest.equals(currentDigest)) {
                        return false;
                    }
                }
                final int base = statement.getSourceBaseOffset();
                return jumpExact(i, base + sliceStart, base + sliceEnd);
            }
        }
        return false;
    }

    private boolean jumpExact(int panelIdx, int rawStart, int rawEnd) {
        final WtiStructuredDocumentView view = panels.get(panelIdx);
        final String raw = view.getSession().getSource();
        if (rawStart < 0 || rawEnd > raw.length() || rawEnd < rawStart) {
            return false;
        }
        workspaceHost.setActiveView(view);
        view.getSession().jumpToMatch(rawStart, rawEnd);
        view.focusCaretBlock();
        activeLabel.setText("Active: " + view.getPanelTitle());
        return true;
    }

    private void loadPersistedOrSeedCards() {
        final List<WtiBoardManifestStore.CardSpec> saved = boardStore.loadManifest();
        if (boardStore.requiresManifestRecovery()) {
            // The absent-manifest demo is not a safe substitute for unreadable membership:
            // its IDs may name saved cards whose titles and locks we no longer know.
            countLabel.setText("Board unavailable");
            showWarning("Cannot open board: unreadable manifest. Restore the manifest and reopen.");
            return;
        }
        if (!saved.isEmpty()) {
            for (int i = 0; i < saved.size(); i++) {
                final WtiBoardManifestStore.CardSpec spec = saved.get(i);
                addPanel(spec.docId, spec.title, "", spec.readOnly);
            }
            final String savedActive = boardStore.getSavedActiveDocId();
            if (!savedActive.isEmpty() && findPanelById(savedActive) != null) {
                lastActiveDocId = savedActive;
            }
            return;
        }
        final String card2Digest = WtiCitationStatement.shortSha256Hex(CARD2_SOURCE);
        addPanel(
                "board-quest-overview",
                "Quest Overview",
                "# Multi-Panel WTI Editor\n\n"
                        + "Click any card below to edit. Toolbars appear only on focus.\n"
                        + "@alice: [@alice Comment (Read-only)](cite:panel:board-alice-comment@" + card2Digest + "#c0-47) "
                        + "\"Click Edit or Ctrl+Shift+R to unlock this note.\"\n"
                        + "Press Ctrl+Space on the citation above to resize across Card 2's sentences!\n",
                false);
        addPanel(
                "board-alice-comment",
                "@alice Comment (Read-only)",
                CARD2_SOURCE,
                true);
        addPanel(
                "board-checklist",
                "Inline Aside Checklist",
                "* Focus one card at a time\n* Right-click or Ctrl+F inside any card\n* Try [quick note]<-{nested inside card 3}\n",
                false);
        addPanel(
                "board-scratch",
                "Scratch Pad",
                "Blank scratch card \u2014 click + Panel above to test 10+ live panels.\n",
                false);
    }

    public WtiStructuredDocumentView addPanel(final String docId, final String title, String initialSource) {
        return addPanel(docId, title, initialSource, false);
    }

    public WtiStructuredDocumentView addPanel(
            final String docId,
            final String title,
            String initialSource,
            boolean startReadOnly) {
        final WtiStructuredDocumentView cardView = new WtiStructuredDocumentView(
                workspaceHost,
                WtiStructuredDocumentView.ToolbarMode.ON_FOCUS_ONLY,
                targetProvider,
                documentStore,
                new WtiStructuredDocumentView.HostListener() {
                    @Override
                    public void onSourceChanged(String source, String statusMessage) {
                        final WtiStructuredDocumentView active = workspaceHost.getActiveView();
                        if (hostListener != null && active != null
                                && docId.equals(active.getSession().getDocumentId())) {
                            hostListener.onActiveSourceChanged(active.getPanelTitle(), source, statusMessage);
                        }
                        if (!loadingInitialCards && !refreshingPinHealth) {
                            refreshSiblingPinHealth(docId);
                        }
                    }
                });
        cardView.setPanelTitle(title);
        cardView.getContextMenu().setPageNavigator(target -> {
            if (findLinkedPage(cardView, target) == null) {
                return null;
            }
            return () -> {
                final WtiStructuredDocumentView linked = findLinkedPage(cardView, target);
                return linked != null && linked.focusAndRevealPageCaret();
            };
        });
        cardView.setCitationProvider(citationProvider);
        cardView.setCitationJumpListener(new WtiStructuredDocumentView.CitationJumpListener() {
            @Override
            public void onJumpToCitationSource(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                if (statement == null) {
                    return;
                }
                if (statement.isLivePanel()
                        && jumpToPanelStatement(statement, statement.getSourceDigest(), sliceStart, sliceEnd)) {
                    return;
                }
                if (hostListener != null) {
                    hostListener.onCitationJumpRequested(statement, sliceStart, sliceEnd);
                }
            }
        });
        // Always reload saved bytes by exact card ID so launches never reset or clobber saved cards.
        final WtiBoardManifestStore.Card card = boardStore.openCard(docId, title, cardView.getSession());
        cardView.setSaveTarget(card);
        final byte[] savedBytes = card.getDiskBytes();
        final String effectiveSource = savedBytes != null
                ? new String(savedBytes, StandardCharsets.UTF_8)
                : initialSource;
        cardView.loadDocument(docId, effectiveSource, savedBytes);
        if (startReadOnly) {
            cardView.getSession().setReadOnly(true);
        }
        if (enclosingScrollPane != null) {
            cardView.setEnclosingScrollPane(enclosingScrollPane);
        }

        final WtiBoardCardFrame frame = new WtiBoardCardFrame(
                docId,
                title,
                cardView,
                theme,
                new Runnable() {
                    @Override
                    public void run() {
                        persistManifest();
                    }
                },
                new Consumer<String>() {
                    @Override
                    public void accept(String updatedTitle) {
                        renamePanel(docId, updatedTitle);
                    }
                });
        frame.setFocused(workspaceHost.getActiveView() == cardView);

        panels.add(cardView);
        frames.add(frame);
        cardsColumn.add(frame).growX().padBottom(8f).row();
        countLabel.setText(panels.size() + " panels");
        return cardView;
    }

    private void submitNewPageBar() {
        final WtiStructuredDocumentView created = createNewPage(newPageTitleField.getText());
        if (created != null) {
            closeNewPageBar(false);
        } else {
            final Stage stage = getStage();
            if (stage != null) {
                stage.setKeyboardFocus(newPageTitleField);
            }
        }
    }

    private void closeNewPageBar(boolean restoreFocus) {
        if (newPageSlot.getActor() != null) {
            newPageSlot.setActor(null).padBottom(0f);
            newPageTitleField.setText("");
            invalidateHierarchy();
        }
        if (restoreFocus) {
            final WtiStructuredDocumentView active = workspaceHost.getActiveView();
            if (active != null && panels.contains(active)) {
                active.focusCaretBlock();
            }
        }
    }

    /// Restores the board's remembered visible selection after mounting on a Stage.
    private void restoreVisibleSelection() {
        final WtiStructuredDocumentView target = findPanelById(lastActiveDocId);
        if (target != null) {
            workspaceHost.setActiveView(target);
            return;
        }
        final WtiStructuredDocumentView active = workspaceHost.getActiveView();
        if (active != null && panels.contains(active)) {
            lastActiveDocId = active.getSession().getDocumentId();
        }
    }

    private int indexOfPanelById(String docId) {
        if (docId == null || docId.isEmpty()) {
            return -1;
        }
        for (int i = 0; i < panels.size(); i++) {
            if (docId.equals(panels.get(i).getSession().getDocumentId())) {
                return i;
            }
        }
        return -1;
    }

    /// Allocates a stable `PAGE_ID`-valid canonical doc ID unused by mounted panels, manifest, or store.
    private String allocateNewPageId(String title) {
        final String slug = slugifyPageId(title);
        if (slug.isEmpty()) {
            int n = 1;
            String candidate = "page-" + n;
            while (isDocIdInUse(candidate)) {
                n++;
                candidate = "page-" + n;
            }
            return candidate;
        }
        final String base = "page-" + slug;
        if (!isDocIdInUse(base)) {
            return base;
        }
        int suffix = 2;
        String candidate = base + "-" + suffix;
        while (isDocIdInUse(candidate)) {
            suffix++;
            candidate = base + "-" + suffix;
        }
        return candidate;
    }

    private boolean isDocIdInUse(String docId) {
        if (docId == null || docId.isEmpty() || WtiBoardManifestStore.MANIFEST_DOC_ID.equals(docId)) {
            return true;
        }
        if (indexOfPanelById(docId) >= 0 || boardStore.hasCardOrListedId(docId)) {
            return true;
        }
        return documentStore != null && documentStore.exists(docId);
    }

    private static String slugifyPageId(String title) {
        final StringBuilder sb = new StringBuilder();
        boolean dash = false;
        for (int i = 0; i < title.length() && sb.length() < MAX_PAGE_ID_SLUG_LENGTH; i++) {
            final char c = Character.toLowerCase(title.charAt(i));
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
        return sb.toString();
    }

    private String activeDocIdForManifest() {
        final WtiStructuredDocumentView active = workspaceHost.getActiveView();
        if (active != null && panels.contains(active)) {
            return active.getSession().getDocumentId();
        }
        if (lastActiveDocId != null && findPanelById(lastActiveDocId) != null) {
            return lastActiveDocId;
        }
        return null;
    }

    /// Only open an already mounted, unique sibling identified by the link verbatim.
    private WtiStructuredDocumentView findLinkedPage(WtiStructuredDocumentView source, String target) {
        if (target == null || !PAGE_ID.matcher(target).matches() || getStage() == null
                || source.getStage() != getStage() || workspaceHost.getActiveView() != source) {
            return null;
        }
        WtiStructuredDocumentView found = null;
        for (WtiStructuredDocumentView panel : panels) {
            if (target.equals(panel.getSession().getDocumentId())) {
                if (found != null || panel == source || panel.getStage() != getStage()) {
                    return null;
                }
                found = panel;
            }
        }
        return found;
    }

    private void refreshAllPinHealth() {
        refreshSiblingPinHealth(null);
    }

    private void refreshSiblingPinHealth(String skipDocId) {
        if (refreshingPinHealth) {
            return;
        }
        refreshingPinHealth = true;
        try {
            for (int i = 0; i < panels.size(); i++) {
                final WtiStructuredDocumentView v = panels.get(i);
                if (skipDocId != null && skipDocId.equals(v.getSession().getDocumentId())) {
                    continue;
                }
                v.getSession().refreshPinHealth();
            }
        } finally {
            refreshingPinHealth = false;
        }
    }

    private void persistManifest() {
        final SaveAllSummary summary = boardStore.persist(false, activeDocIdForManifest());
        if (summary.hasFailures()) {
            showWarning("Board metadata unsaved. "
                    + formatFailureDetail(summary) + " " + summary.recoveryGuidance());
        } else {
            saveSummaryLabel.setVisible(false);
        }
    }

    private void persistManifestAfterNewPage(String newDocId) {
        final SaveAllSummary summary = boardStore.persist(false, activeDocIdForManifest());
        if (!summary.hasFailures()) {
            saveSummaryLabel.setVisible(false);
            return;
        }
        final String detail = formatFailureDetail(summary);
        if (summary.firstFailed < 0 && boardStore.hasDiskBaseline(newDocId)) {
            showWarning("Page added in session; board metadata pending: "
                    + detail + " " + summary.recoveryGuidance());
            return;
        }
        showWarning("Board metadata pending: " + detail + " " + summary.recoveryGuidance());
    }

    private static String formatFailureDetail(SaveAllSummary summary) {
        final StringBuilder sb = new StringBuilder(summary.failures.get(0));
        if (summary.failures.size() > 1) {
            sb.append(" (+").append(summary.failures.size() - 1).append(" more)");
        }
        final int len = sb.length();
        if (len > 0) {
            final char last = sb.charAt(len - 1);
            if (last != '.' && last != '!' && last != '?') {
                sb.append('.');
            }
        }
        return sb.toString();
    }
}
