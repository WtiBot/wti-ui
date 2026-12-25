package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.WtiCitationHelper;
import net.wti.ui.demo.wtilang.live.model.WtiCitationIntentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;
import net.wti.ui.demo.wtilang.live.model.WtiSaveTarget;
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme;

/// Complete dynamic Scene2D host for one live structured WTI-lang editor panel.
///
/// Designed to scale cleanly to many simultaneous panels in one app by sharing a single
/// {@link WtiEditorWorkspaceHost} (one theme, one stage capture listener, at most one open
/// popover/context menu across all panels) and supporting {@link ToolbarMode#ON_FOCUS_ONLY}.
public final class WtiStructuredDocumentView extends Table {

    public enum ToolbarMode {
        ALWAYS_VISIBLE,
        ON_FOCUS_ONLY,
        HIDDEN
    }

    public interface HostListener {
        void onSourceChanged(String source, String statusMessage);
    }

    public interface CitationJumpListener {
        void onJumpToCitationSource(WtiCitationStatement statement, int sliceStart, int sliceEnd);
    }

    private final WtiEditorWorkspaceHost workspaceHost;
    private final ToolbarMode toolbarMode;
    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final WtiDocumentStore documentStore;
    private final HostListener hostListener;
    private final WtiStructuredFlowContainer rootFlow;
    private final WtiLinkEditorPopup linkPopup;
    private final WtiCitationPopup citationPopup;
    private final WtiCitationResizerPopup citationResizerPopup;
    private final WtiEditorContextMenu contextMenu;
    private CitationJumpListener citationJumpListener;
    private final WtiFindReplaceBar findReplaceBar;
    private final WtiSectionBreadcrumbBar breadcrumbBar;
    private final Table toolbarSlot;
    private final Table toolbarContent;
    private final Label savedBadgeLabel;
    private final Label readOnlyBadgeLabel;
    private final Label statusLabel;
    private final Label diagLabel;
    private final TextButton saveButton;
    private final TextButton undoButton;
    private final TextButton redoButton;

    private String panelTitle = "";
    private WtiSaveTarget saveTarget;
    private ScrollPane enclosingScrollPane;
    private boolean panelActive = true;
    private long lastStructureEpoch = -1L;
    private long lastJustExitedEmbedId = -1L;
    private int lastRevealedCaretOffset = -1;
    private String lastPublishedSource;
    private boolean scrollRevealQueued;

    /// Convenience single-panel constructor creating a private workspace host.
    public WtiStructuredDocumentView(
            WtiLinkTargetProvider targetProvider,
            WtiDocumentStore documentStore,
            WtiDemoShellTheme shellTheme,
            HostListener hostListener) {
        this(
                new WtiEditorWorkspaceHost(shellTheme),
                ToolbarMode.ALWAYS_VISIBLE,
                targetProvider,
                documentStore,
                hostListener);
    }

    /// Multi-panel constructor sharing `workspaceHost` across many live WTI panels.
    public WtiStructuredDocumentView(
            WtiEditorWorkspaceHost workspaceHost,
            ToolbarMode toolbarMode,
            WtiLinkTargetProvider targetProvider,
            WtiDocumentStore documentStore,
            HostListener hostListener) {
        this.workspaceHost = workspaceHost;
        this.toolbarMode = toolbarMode == null ? ToolbarMode.ALWAYS_VISIBLE : toolbarMode;
        this.session = new WtiLiveEditorSession(targetProvider);
        this.theme = workspaceHost.getSharedTheme();
        this.documentStore = documentStore;
        this.hostListener = hostListener;

        top().left();

        final WtiFlowTextBlock.BlockCallbacks callbacks = new WtiFlowTextBlock.BlockCallbacks() {
            @Override
            public void onSaveRequested() {
                saveDocument();
            }

            @Override
            public void onVisualLineCountChanged(WtiFlowTextBlock block, int visualLineCount) {
                final DocumentSnapshot snap = session.getSnapshot();
                if (snap != null && snap.getActiveEmbedId() > 0) {
                    final WtiSectionEditorBox box = rootFlow.findSectionBox(snap.getActiveEmbedId());
                    if (box != null) {
                        box.refreshTierChrome(box.getBodyContainer().estimateVisualLineCount());
                    }
                }
            }

            @Override
            public void onMoveToAdjacentBlock(WtiFlowTextBlock fromBlock, int deltaDir, float preferredLocalX) {
                final WtiFlowTextBlock next = rootFlow.findAdjacentTextBlock(fromBlock, deltaDir);
                if (next != null) {
                    next.focusLineAtPreferredX(deltaDir > 0, preferredLocalX);
                    final Stage stage = getStage();
                    if (stage != null) {
                        stage.setKeyboardFocus(next);
                    }
                }
            }

            @Override
            public void onContextMenuRequested(float stageX, float stageY) {
                workspaceHost.setActiveView(WtiStructuredDocumentView.this);
                showContextMenuAt(stageX, stageY);
            }

            @Override
            public void onFindRequested(boolean showReplace) {
                openFindBar(showReplace);
            }

            @Override
            public void onRenameActiveSectionRequested() {
                beginRenameActiveSection();
            }

            @Override
            public void onExtractToSectionAndRename() {
                final long newId = session.extractSelectionToSection(WtiEmbedVariant.INLINE_SMALL, "note");
                if (newId > 0) {
                    final WtiSectionEditorBox box = rootFlow.findSectionBox(newId);
                    if (box != null) {
                        box.beginInlineRename();
                    }
                }
            }
        };

        this.rootFlow = new WtiStructuredFlowContainer(session, theme, callbacks);
        this.linkPopup = new WtiLinkEditorPopup(session, theme, new Runnable() {
            @Override
            public void run() {
                focusCaretBlock();
            }
        });
        this.citationPopup = new WtiCitationPopup(session, theme, new Runnable() {
            @Override
            public void run() {
                focusCaretBlock();
            }
        });
        this.citationResizerPopup = new WtiCitationResizerPopup(session, theme, new WtiCitationResizerPopup.Callbacks() {
            @Override
            public void onJumpToSource(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                if (citationJumpListener != null && statement != null) {
                    citationJumpListener.onJumpToCitationSource(statement, sliceStart, sliceEnd);
                }
            }

            @Override
            public void onReturnFocusToEditor() {
                focusCaretBlock();
            }
        });
        this.contextMenu = new WtiEditorContextMenu(
                session,
                theme,
                new Runnable() {
                    @Override
                    public void run() {
                        saveDocument();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        openFindBar(false);
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        beginRenameActiveSection();
                    }
                },
                new Runnable() {
                    @Override
                    public void run() {
                        focusCaretBlock();
                    }
                });
        this.contextMenu.setOnJumpToCitationSource(new Runnable() {
            @Override
            public void run() {
                final WtiCitationHelper.CitationNodeInfo info = session.getCitationAtCaret();
                if (info == null || !info.hasLink() || citationJumpListener == null) {
                    return;
                }
                final WtiCitationStatement stmt = session.getCitationProvider().resolveByTarget(info.getLinkTarget());
                if (stmt == null) {
                    return;
                }
                final WtiCitationHelper.InitialSlice slice =
                        WtiCitationHelper.resolveInitialSlice(stmt, info.getLinkTarget(), info.getQuoteText());
                citationJumpListener.onJumpToCitationSource(stmt, slice.start, slice.end);
            }
        });
        this.findReplaceBar = new WtiFindReplaceBar(session, theme, new Runnable() {
            @Override
            public void run() {
                focusCaretBlock();
            }
        });
        this.breadcrumbBar = new WtiSectionBreadcrumbBar(session, theme, new Runnable() {
            @Override
            public void run() {
                focusCaretBlock();
            }
        });

        this.saveButton = makeToolbarButton("Save", new Runnable() {
            @Override
            public void run() {
                saveDocument();
            }
        });
        this.undoButton = makeToolbarButton("Undo", new Runnable() {
            @Override
            public void run() {
                undo();
            }
        });
        this.redoButton = makeToolbarButton("Redo", new Runnable() {
            @Override
            public void run() {
                redo();
            }
        });
        final TextButton boldButton = makeToolbarButton("B", new Runnable() {
            @Override
            public void run() {
                session.wrapSelection("*", "*");
                focusCaretBlock();
            }
        });
        final TextButton italicButton = makeToolbarButton("I", new Runnable() {
            @Override
            public void run() {
                session.wrapSelection("_", "_");
                focusCaretBlock();
            }
        });
        final TextButton codeButton = makeToolbarButton("`", new Runnable() {
            @Override
            public void run() {
                session.wrapSelection("`", "`");
                focusCaretBlock();
            }
        });
        final TextButton linkButton = makeToolbarButton("[]", new Runnable() {
            @Override
            public void run() {
                session.wrapSelectionAsLink();
                focusCaretBlock();
            }
        });
        final TextButton citeButton = makeToolbarButton("@", new Runnable() {
            @Override
            public void run() {
                session.typeChar('@');
                focusCaretBlock();
            }
        });

        this.savedBadgeLabel = new Label(" Saved ", theme.getSavedBadgeStyle());
        this.savedBadgeLabel.setAlignment(Align.center);

        this.readOnlyBadgeLabel = new Label(" Read-only ", theme.getReadOnlyBadgeStyle());
        this.readOnlyBadgeLabel.setAlignment(Align.center);
        this.readOnlyBadgeLabel.setVisible(false);
        this.readOnlyBadgeLabel.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                session.toggleReadOnly();
                focusCaretBlock();
            }
        });

        this.statusLabel = new Label("", theme.getDarkStatusStyle());
        this.statusLabel.setEllipsis(true);
        this.statusLabel.setAlignment(Align.left);

        this.diagLabel = new Label("", theme.getDarkWarningStyle());
        this.diagLabel.setEllipsis(true);
        this.diagLabel.setAlignment(Align.right);

        this.toolbarContent = new Table();
        if (theme.getToolbarBg() != null) {
            toolbarContent.setBackground(theme.getToolbarBg());
        }
        toolbarContent.pad(4f, 8f, 4f, 8f);
        toolbarContent.left();
        toolbarContent.add(saveButton).padRight(4f);
        toolbarContent.add(undoButton).padRight(4f);
        toolbarContent.add(redoButton).padRight(6f);
        toolbarContent.add(savedBadgeLabel).padRight(6f);
        toolbarContent.add(readOnlyBadgeLabel).padRight(8f);
        toolbarContent.add(boldButton).padRight(3f);
        toolbarContent.add(italicButton).padRight(3f);
        toolbarContent.add(codeButton).padRight(3f);
        toolbarContent.add(linkButton).padRight(3f);
        toolbarContent.add(citeButton).padRight(10f);
        toolbarContent.add(statusLabel).growX().minWidth(60f).left();
        toolbarContent.add(diagLabel).right().padLeft(6f);

        this.toolbarSlot = new Table();
        this.toolbarSlot.left();
        refreshToolbarVisibility();

        add(toolbarSlot).growX().row();
        add(findReplaceBar).growX().row();
        add(breadcrumbBar).growX().row();
        add(rootFlow).growX().top().left().pad(10f, 14f, 20f, 14f);

        session.addListener(new WtiLiveEditorSession.Listener() {
            @Override
            public void onSnapshotChanged(DocumentSnapshot snapshot) {
                applySnapshot(snapshot);
            }
        });
        applySnapshot(session.getSnapshot());
    }

    private TextButton makeToolbarButton(String label, final Runnable action) {
        final TextButton btn = new TextButton(label, theme.getLightToolbarButtonStyle());
        btn.pad(2f, 8f, 2f, 8f);
        btn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (!btn.isDisabled()) {
                    workspaceHost.setActiveView(WtiStructuredDocumentView.this);
                    action.run();
                }
            }
        });
        return btn;
    }

    public WtiLiveEditorSession getSession() {
        return session;
    }

    public WtiLinkEditorPopup getLinkPopup() {
        return linkPopup;
    }

    public WtiCitationPopup getCitationPopup() {
        return citationPopup;
    }

    public WtiCitationResizerPopup getCitationResizerPopup() {
        return citationResizerPopup;
    }

    public void setCitationProvider(WtiCitationProvider provider) {
        session.setCitationProvider(provider);
    }

    public void setCitationJumpListener(CitationJumpListener citationJumpListener) {
        this.citationJumpListener = citationJumpListener;
    }

    public WtiEditorContextMenu getContextMenu() {
        return contextMenu;
    }

    public WtiEditorWorkspaceHost getWorkspaceHost() {
        return workspaceHost;
    }

    public String getPanelTitle() {
        return panelTitle;
    }

    public void setPanelTitle(String panelTitle) {
        this.panelTitle = panelTitle == null ? "" : panelTitle;
    }

    public void setSaveTarget(WtiSaveTarget saveTarget) {
        this.saveTarget = saveTarget;
        this.session.setDefaultSaveTarget(saveTarget);
    }

    public void setEnclosingScrollPane(ScrollPane scrollPane) {
        this.enclosingScrollPane = scrollPane;
    }

    public void setPanelActive(boolean active) {
        if (this.panelActive == active) {
            return;
        }
        this.panelActive = active;
        if (!active) {
            findReplaceBar.closeBar();
            linkPopup.setVisible(false);
            citationPopup.setVisible(false);
            citationResizerPopup.setVisible(false);
            contextMenu.hideMenu(false);
        }
        refreshToolbarVisibility();
    }

    private void refreshToolbarVisibility() {
        toolbarSlot.clearChildren();
        final boolean show = toolbarMode == ToolbarMode.ALWAYS_VISIBLE
                || (toolbarMode == ToolbarMode.ON_FOCUS_ONLY && panelActive);
        if (show) {
            toolbarSlot.add(toolbarContent).growX();
        }
        invalidateHierarchy();
    }

    public boolean isOwnEditingActor(Actor actor) {
        if (actor == null) {
            return false;
        }
        if (actor instanceof WtiFlowTextBlock && actor.isDescendantOf(this)) {
            return true;
        }
        return linkPopup.containsActor(actor)
                || citationPopup.containsActor(actor)
                || citationResizerPopup.containsActor(actor)
                || contextMenu.containsActor(actor)
                || findReplaceBar.containsActor(actor)
                || rootFlow.containsInlineRenameActor(actor);
    }

    public boolean isEditingActor(Actor actor) {
        return workspaceHost.isEditingActor(actor);
    }

    public void openFindBar(boolean showReplace) {
        workspaceHost.setActiveView(this);
        findReplaceBar.open(showReplace);
    }

    public void beginRenameActiveSection() {
        final DocumentSnapshot snap = session.getSnapshot();
        if (snap == null || snap.getActiveEmbedId() <= 0) {
            return;
        }
        final WtiSectionEditorBox box = rootFlow.findSectionBox(snap.getActiveEmbedId());
        if (box != null) {
            box.beginInlineRename();
        }
    }

    private void showContextMenuAt(float stageX, float stageY) {
        final Stage stage = getStage();
        if (stage != null && contextMenu.getStage() != stage) {
            stage.addActor(contextMenu);
        }
        contextMenu.showAtStage(stageX, stageY);
    }

    public void loadDocument(String documentId, String sourceText, byte[] diskBytes) {
        lastStructureEpoch = -1L;
        lastRevealedCaretOffset = -1;
        lastPublishedSource = null;
        session.loadDocument(documentId, sourceText, diskBytes);
    }

    public void focusCaretBlock() {
        workspaceHost.setActiveView(this);
        final DocumentSnapshot snap = session.getSnapshot();
        if (snap == null) {
            return;
        }
        final WtiFlowTextBlock target = rootFlow.findTextBlockForOffset(snap.getCaretOffset());
        final Stage stage = getStage();
        if (target != null && stage != null) {
            stage.setKeyboardFocus(target);
        }
    }

    public void saveDocument() {
        if (saveTarget != null) {
            session.save(saveTarget);
        } else {
            session.save(documentStore);
        }
        focusCaretBlock();
    }

    public void undo() {
        session.undo();
        focusCaretBlock();
    }

    public void redo() {
        session.redo();
        focusCaretBlock();
    }

    @Override
    protected void setStage(Stage stage) {
        final Stage oldStage = getStage();
        if (oldStage != null && oldStage != stage) {
            linkPopup.remove();
            citationPopup.remove();
            citationResizerPopup.remove();
            contextMenu.remove();
            workspaceHost.unregisterView(this);
        }
        super.setStage(stage);
        if (stage != null) {
            if (linkPopup.getStage() != stage) {
                stage.addActor(linkPopup);
            }
            if (citationPopup.getStage() != stage) {
                stage.addActor(citationPopup);
            }
            if (citationResizerPopup.getStage() != stage) {
                stage.addActor(citationResizerPopup);
            }
            if (contextMenu.getStage() != stage) {
                stage.addActor(contextMenu);
            }
            workspaceHost.registerView(this, stage);
        }
    }

    private void applySnapshot(DocumentSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        rootFlow.syncBlock(snapshot.getRootBlock(), snapshot, false);

        final boolean structureChanged = snapshot.getStructureEpoch() != lastStructureEpoch;
        lastStructureEpoch = snapshot.getStructureEpoch();
        final boolean citationFocusActive = snapshot.getCitationIntent() != null
                && snapshot.getCitationIntent().isPopupFocused();
        if (structureChanged && panelActive && !session.isPopoverEngaged() && !citationFocusActive) {
            focusCaretBlock();
        }

        final long currentExited = snapshot.getJustExitedEmbedId();
        if (panelActive && currentExited > 0 && currentExited != lastJustExitedEmbedId) {
            final WtiFlowTextBlock landed = rootFlow.findTextBlockForOffset(snapshot.getCaretOffset());
            if (landed != null) {
                landed.triggerCaretBeacon();
            }
        }
        lastJustExitedEmbedId = currentExited;

        readOnlyBadgeLabel.setVisible(snapshot.isReadOnly());
        final WtiSaveReceipt receipt = snapshot.getLastSaveReceipt();
        if (snapshot.isDirty()) {
            savedBadgeLabel.setText(snapshot.isBehindSavePoint() ? " Behind Save " : " Unsaved ");
            savedBadgeLabel.setStyle(theme.getUnsavedBadgeStyle());
        } else if (receipt != null && receipt.isSuccess()) {
            savedBadgeLabel.setText(receipt.toBadgeLabel());
            savedBadgeLabel.setStyle(theme.getSavedBadgeStyle());
        } else {
            savedBadgeLabel.setText(" Saved ");
            savedBadgeLabel.setStyle(theme.getSavedBadgeStyle());
        }
        statusLabel.setText("L" + snapshot.getCaretLine() + ":C" + snapshot.getCaretColumn()
                + "  \u00b7  " + snapshot.getStatusMessage());
        breadcrumbBar.syncTrail(panelActive ? snapshot.getFocusTrail() : null);
        final int diagCount = snapshot.getDiagnostics().size();
        diagLabel.setText(diagCount == 0 ? "" : " " + diagCount + " issue" + (diagCount == 1 ? "" : "s") + " ");
        undoButton.setDisabled(!snapshot.canUndo());
        redoButton.setDisabled(!snapshot.canRedo());

        if (panelActive && snapshot.getCaretOffset() != lastRevealedCaretOffset) {
            lastRevealedCaretOffset = snapshot.getCaretOffset();
            scheduleRevealCaret();
        }
        if (panelActive) {
            refreshPopup(snapshot);
            refreshCitationPopups(snapshot);
        } else {
            linkPopup.setVisible(false);
            citationPopup.setVisible(false);
            citationResizerPopup.setVisible(false);
        }

        final String src = snapshot.getSource();
        if (hostListener != null && !src.equals(lastPublishedSource)) {
            lastPublishedSource = src;
            hostListener.onSourceChanged(src, snapshot.getStatusMessage());
        }
    }

    private void scheduleRevealCaret() {
        if (enclosingScrollPane == null || scrollRevealQueued) {
            return;
        }
        scrollRevealQueued = true;
        final Runnable task = new Runnable() {
            @Override
            public void run() {
                scrollRevealQueued = false;
                final DocumentSnapshot snap = session.getSnapshot();
                if (!panelActive || snap == null || enclosingScrollPane == null || getStage() == null) {
                    return;
                }
                enclosingScrollPane.validate();
                final WtiFlowTextBlock block = rootFlow.findTextBlockForOffset(snap.getCaretOffset());
                if (block == null) {
                    return;
                }
                final WtiFlowTextBlock.StageAnchor anchor = block.getStageAnchorForSourceOffset(snap.getCaretOffset());
                final Actor content = enclosingScrollPane.getActor();
                if (content == null) {
                    return;
                }
                final Vector2 local = new Vector2(anchor.x, anchor.y);
                content.stageToLocalCoordinates(local);
                final float padY = anchor.lineHeight * 1.5f;
                enclosingScrollPane.scrollTo(0f, Math.max(0f, local.y - padY), 1f, anchor.lineHeight + padY * 2f);
            }
        };
        if (Gdx.app != null) {
            Gdx.app.postRunnable(task);
        } else {
            task.run();
        }
    }

    private void refreshPopup(DocumentSnapshot snapshot) {
        if (snapshot == null) {
            linkPopup.setVisible(false);
            return;
        }
        final LinkIntentSnapshot intent = snapshot.getLinkIntent();
        if (intent == null) {
            linkPopup.setVisible(false);
            return;
        }
        final Stage stage = getStage();
        if (stage != null && linkPopup.getStage() != stage) {
            stage.addActor(linkPopup);
        }
        final WtiFlowTextBlock block = rootFlow.findTextBlockForOffset(intent.getLabelStart());
        if (block == null) {
            linkPopup.setVisible(false);
            return;
        }
        final WtiFlowTextBlock.StageAnchor anchor = block.getStageAnchorForSourceOffset(intent.getNodeStart());
        linkPopup.updateIntent(intent, anchor);
    }

    private void refreshCitationPopups(DocumentSnapshot snapshot) {
        if (snapshot == null) {
            citationPopup.setVisible(false);
            citationResizerPopup.setVisible(false);
            return;
        }
        final WtiCitationIntentSnapshot cite = snapshot.getCitationIntent();
        if (cite == null) {
            citationPopup.setVisible(false);
            citationResizerPopup.setVisible(false);
            return;
        }
        final Stage stage = getStage();
        final WtiFlowTextBlock block = rootFlow.findTextBlockForOffset(cite.getTriggerStart());
        if (block == null) {
            citationPopup.setVisible(false);
            citationResizerPopup.setVisible(false);
            return;
        }
        final WtiFlowTextBlock.StageAnchor anchor = block.getStageAnchorForSourceOffset(cite.getTriggerStart());
        if (cite.getMode() == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            citationPopup.setVisible(false);
            if (stage != null && citationResizerPopup.getStage() != stage) {
                stage.addActor(citationResizerPopup);
            }
            citationResizerPopup.updateIntent(cite, anchor);
        } else {
            citationResizerPopup.setVisible(false);
            if (stage != null && citationPopup.getStage() != stage) {
                stage.addActor(citationPopup);
            }
            citationPopup.updateIntent(cite, anchor);
        }
    }
}
