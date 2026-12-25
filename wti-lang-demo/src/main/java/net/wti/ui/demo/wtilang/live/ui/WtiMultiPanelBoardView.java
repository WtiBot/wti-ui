package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/// Live multi-panel showcase demonstrating many independent WTI-lang editor panels rendered
/// simultaneously inside one app view, all sharing a single {@link WtiEditorWorkspaceHost}.
///
/// Each card uses {@link WtiStructuredDocumentView.ToolbarMode#ON_FOCUS_ONLY} so inactive
/// cards stay zero-chrome, clean paper blocks while clicking or typing into any card reveals
/// its toolbar and syncs its exact verbatim source to the left pane.
public final class WtiMultiPanelBoardView extends Table {

    public interface HostListener {
        void onActiveSourceChanged(String panelTitle, String source, String statusMessage);
    }

    private final WtiEditorWorkspaceHost workspaceHost;
    private final WtiLinkTargetProvider targetProvider;
    private final WtiDocumentStore documentStore;
    private final HostListener hostListener;
    private final WtiLiveEditorTheme theme;

    private final Label countLabel;
    private final Label activeLabel;
    private final Table cardsColumn;
    private final List<WtiStructuredDocumentView> panels = new ArrayList<WtiStructuredDocumentView>();
    private final List<String> panelTitles = new ArrayList<String>();
    private ScrollPane enclosingScrollPane;
    private int nextCustomIndex = 1;

    public WtiMultiPanelBoardView(
            WtiEditorWorkspaceHost workspaceHost,
            WtiLinkTargetProvider targetProvider,
            WtiDocumentStore documentStore,
            HostListener hostListener) {
        this.workspaceHost = workspaceHost;
        this.targetProvider = new WtiCrossPanelLinkTargetProvider(targetProvider, workspaceHost);
        this.documentStore = documentStore;
        this.hostListener = hostListener;
        this.theme = workspaceHost.getSharedTheme();

        top().left();

        final Table header = new Table();
        if (theme.getToolbarBg() != null) {
            header.setBackground(theme.getToolbarBg());
        }
        header.pad(6f, 10f, 6f, 10f);
        header.left();

        this.countLabel = new Label("", theme.getDarkStatusStyle());
        this.countLabel.setAlignment(Align.left);
        this.activeLabel = new Label("", theme.getDarkMutedStyle());
        this.activeLabel.setEllipsis(true);

        final TextButton addPanelButton = new TextButton("+ Add Panel", theme.getLightToolbarButtonStyle());
        addPanelButton.pad(2f, 10f, 2f, 10f);
        addPanelButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                final int n = nextCustomIndex++;
                addPanel(
                        "board-extra-" + n,
                        "Card " + (panels.size() + 1) + ": Note " + n,
                        "# Note " + n + "\n\nIndependent panel sharing one theme & focus host.\n");
            }
        });

        header.add(countLabel).padRight(10f);
        header.add(activeLabel).growX().minWidth(60f).left();
        header.add(addPanelButton).right();

        this.cardsColumn = new Table();
        this.cardsColumn.top().left();

        add(header).growX().padBottom(8f).row();
        add(cardsColumn).growX().top().left();

        workspaceHost.addActivePanelListener(new WtiEditorWorkspaceHost.ActivePanelListener() {
            @Override
            public void onActivePanelChanged(WtiStructuredDocumentView activeView) {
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

        seedDefaultCards();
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

    private void seedDefaultCards() {
        addPanel(
                "board-quest-overview",
                "Quest Overview",
                "# Multi-Panel WTI Editor\n\nClick any card below to edit. Toolbars appear only on focus.\nTry [cross-panel link]( inside any card!\n",
                false);
        addPanel(
                "board-alice-comment",
                "@alice Comment (Read-only)",
                "@alice: \"Click Edit or Ctrl+Shift+R to unlock this note — protects agent logs from accidental edits!\"\n",
                true);
        addPanel(
                "board-checklist",
                "Inline Aside Checklist",
                "* Focus one card at a time\n* Right-click or Ctrl+F inside any card\n* Try [quick note]<-{nested inside card 3}\n",
                false);
        addPanel(
                "board-scratch",
                "Scratch Pad",
                "Blank scratch card — click + Add Panel above to test 10+ live panels.\n",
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
                    }
                });
        cardView.setPanelTitle(title);
        byte[] saved = null;
        try {
            if (documentStore != null && documentStore.exists(docId)) {
                saved = documentStore.load(docId);
            }
        } catch (IOException unreadable) {
            // Keep the seed visible; Save refuses if the existing file was not loaded.
        }
        cardView.loadDocument(docId, saved == null ? initialSource : new String(saved, StandardCharsets.UTF_8), saved);
        if (startReadOnly) {
            cardView.getSession().setReadOnly(true);
        }
        if (enclosingScrollPane != null) {
            cardView.setEnclosingScrollPane(enclosingScrollPane);
        }

        final Table cardFrame = new Table();
        if (theme.getCloseRule() != null) {
            cardFrame.setBackground(theme.getCloseRule());
        }
        cardFrame.pad(1f, 3f, 1f, 1f);

        final Table cardInner = new Table();
        if (theme.getPaperBg() != null) {
            cardInner.setBackground(theme.getPaperBg());
        }
        cardInner.top().left();

        final Table cardHeader = new Table();
        if (theme.getSectionHeaderBg() != null) {
            cardHeader.setBackground(theme.getSectionHeaderBg());
        }
        cardHeader.pad(2f, 8f, 2f, 8f);
        cardHeader.add(new Label(title, theme.getDarkStatusStyle())).left().growX();
        final TextButton lockToggle = new TextButton(
                startReadOnly ? "Edit" : "Lock",
                theme.getInactiveChipStyle());
        lockToggle.pad(1f, 6f, 1f, 6f);
        lockToggle.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                cardView.getSession().toggleReadOnly();
                lockToggle.setText(cardView.getSession().isReadOnly() ? "Edit" : "Lock");
                cardView.focusCaretBlock();
            }
        });
        cardHeader.add(lockToggle).right();

        cardInner.add(cardHeader).growX().row();
        cardInner.add(cardView).growX().top().left();
        cardFrame.add(cardInner).growX();

        panels.add(cardView);
        panelTitles.add(title);
        cardsColumn.add(cardFrame).growX().padBottom(10f).row();
        countLabel.setText(panels.size() + " live panels");
        return cardView;
    }
}
