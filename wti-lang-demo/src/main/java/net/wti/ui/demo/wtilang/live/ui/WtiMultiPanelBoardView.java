package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.InMemoryWtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.LocalStoreWtiSaveTarget;
import net.wti.ui.demo.wtilang.live.model.WtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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

        SaveAllSummary(int savedCount, int unchangedCount, List<String> failures) {
            this.savedCount = savedCount;
            this.unchangedCount = unchangedCount;
            this.failures = Collections.unmodifiableList(new ArrayList<String>(failures));
        }

        public boolean hasFailures() {
            return !failures.isEmpty();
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
                        .append(")");
            }
            return sb.toString();
        }
    }

    private static final String CARD2_SOURCE =
            "@alice: \"Click Edit or Ctrl+Shift+R to unlock this note. "
                    + "That protects agent logs and review notes from accidental edits.\"\n";

    private final WtiEditorWorkspaceHost workspaceHost;
    private final WtiLinkTargetProvider targetProvider;
    private final WtiCitationProvider citationProvider;
    private final WtiDocumentStore documentStore;
    private final HostListener hostListener;
    private final WtiLiveEditorTheme theme;

    private final Label countLabel;
    private final Label activeLabel;
    private final Label saveSummaryLabel;
    private final Table cardsColumn;
    private final List<WtiStructuredDocumentView> panels = new ArrayList<WtiStructuredDocumentView>();
    private final List<WtiBoardCardFrame> frames = new ArrayList<WtiBoardCardFrame>();
    private final List<String> panelTitles = new ArrayList<String>();
    private ScrollPane enclosingScrollPane;
    private int nextCustomIndex = 1;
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

        final TextButton addPanelButton = new TextButton("+ Panel", theme.getLightToolbarButtonStyle());
        addPanelButton.pad(2f, 8f, 2f, 8f);
        addPanelButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                final int n = nextCustomIndex++;
                addPanel(
                        "board-extra-" + n,
                        "Card " + (panels.size() + 1) + ": Note " + n,
                        "# Note " + n + "\n\nIndependent panel sharing one theme & focus host.\n");
                persistManifest();
            }
        });

        this.saveSummaryLabel = new Label("", theme.getDarkStatusStyle());
        this.saveSummaryLabel.setWrap(true);
        this.saveSummaryLabel.setAlignment(Align.left);
        this.saveSummaryLabel.setVisible(false);

        header.add(countLabel).padRight(8f);
        header.add(activeLabel).growX().minWidth(60f).left().padRight(6f);
        header.add(saveAllButton).padRight(4f);
        header.add(addPanelButton).right();

        this.cardsColumn = new Table();
        this.cardsColumn.top().left();

        add(header).growX().padBottom(4f).row();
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
                    final String title = panelTitles.get(idx);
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

    public SaveAllSummary saveAllPanels() {
        int savedCount = 0;
        int unchangedCount = 0;
        final List<String> failures = new ArrayList<String>();
        WtiStructuredDocumentView firstFailedView = null;
        final LocalStoreWtiSaveTarget target = new LocalStoreWtiSaveTarget(documentStore);

        for (int i = 0; i < frames.size(); i++) {
            final WtiBoardCardFrame frame = frames.get(i);
            final WtiStructuredDocumentView view = frame.getCardView();
            if (!view.getSession().getSnapshot().isDirty()) {
                unchangedCount++;
                continue;
            }
            final WtiSaveReceipt receipt = view.getSession().save(target);
            frame.syncFromSnapshot(view.getSession().getSnapshot());
            if (receipt.isSuccess()) {
                if (receipt.getStatus() == WtiSaveReceipt.Status.NOTHING_NEW) {
                    unchangedCount++;
                } else {
                    savedCount++;
                }
            } else {
                failures.add(frame.getTitle() + ": " + receipt.getMessage());
                if (firstFailedView == null) {
                    firstFailedView = view;
                }
            }
        }
        persistManifest();
        final SaveAllSummary summary = new SaveAllSummary(savedCount, unchangedCount, failures);
        saveSummaryLabel.setText(summary.toSummaryLine());
        saveSummaryLabel.setStyle(summary.hasFailures() ? theme.getDarkWarningStyle() : theme.getDarkStatusStyle());
        saveSummaryLabel.setVisible(true);
        if (firstFailedView != null) {
            workspaceHost.setActiveView(firstFailedView);
            firstFailedView.focusCaretBlock();
        }
        return summary;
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
        activeLabel.setText("Active: " + panelTitles.get(panelIdx));
        return true;
    }

    private void loadPersistedOrSeedCards() {
        final List<WtiBoardManifestStore.CardSpec> saved = WtiBoardManifestStore.loadManifest(documentStore);
        if (!saved.isEmpty()) {
            for (int i = 0; i < saved.size(); i++) {
                final WtiBoardManifestStore.CardSpec spec = saved.get(i);
                addPanel(spec.docId, spec.title, "", spec.readOnly);
                if (spec.docId.startsWith("board-extra-")) {
                    try {
                        final int n = Integer.parseInt(spec.docId.substring("board-extra-".length()));
                        nextCustomIndex = Math.max(nextCustomIndex, n + 1);
                    } catch (NumberFormatException ignored) {
                        // Ignore non-numeric custom suffix.
                    }
                }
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
                        if (hostListener != null && workspaceHost.getActiveView() != null
                                && docId.equals(workspaceHost.getActiveView().getSession().getDocumentId())) {
                            hostListener.onActiveSourceChanged(title, source, statusMessage);
                        }
                        if (!loadingInitialCards && !refreshingPinHealth) {
                            refreshSiblingPinHealth(docId);
                        }
                    }
                });
        cardView.setPanelTitle(title);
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
        final byte[] savedBytes = WtiBoardManifestStore.loadCardBytes(documentStore, docId);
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

        final WtiBoardCardFrame frame = new WtiBoardCardFrame(docId, title, cardView, theme, new Runnable() {
            @Override
            public void run() {
                persistManifest();
            }
        });
        frame.setFocused(workspaceHost.getActiveView() == cardView);

        panels.add(cardView);
        frames.add(frame);
        panelTitles.add(title);
        cardsColumn.add(frame).growX().padBottom(8f).row();
        countLabel.setText(panels.size() + " panels");
        return cardView;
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
        final List<WtiBoardManifestStore.CardSpec> specs =
                new ArrayList<WtiBoardManifestStore.CardSpec>(frames.size());
        for (int i = 0; i < frames.size(); i++) {
            final WtiBoardCardFrame f = frames.get(i);
            specs.add(new WtiBoardManifestStore.CardSpec(
                    f.getDocId(),
                    f.getTitle(),
                    f.getCardView().getSession().isReadOnly()));
        }
        WtiBoardManifestStore.saveManifest(documentStore, specs);
    }
}
