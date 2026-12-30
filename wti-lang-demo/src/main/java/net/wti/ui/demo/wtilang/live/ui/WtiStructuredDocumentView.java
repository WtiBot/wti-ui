package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.WtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiSaveTarget;
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme;

/// Complete dynamic Scene2D host for one live structured WTI-lang editor panel.
///
/// Composes {@link WtiEditorToolbar}, {@link WtiFindReplaceBar}, {@link WtiSectionBreadcrumbBar},
/// {@link WtiStructuredFlowContainer}, and {@link WtiEditorOverlayCoordinator}, sharing a single
/// {@link WtiEditorWorkspaceHost} across many simultaneous panels.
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

    /// Receives an explicit Save request for the originating document view.
    @FunctionalInterface
    public interface SaveIntentListener {
        void onSaveRequested(WtiStructuredDocumentView view);
    }

    private final WtiEditorWorkspaceHost workspaceHost;
    private final ToolbarMode toolbarMode;
    private final WtiLiveEditorSession session;
    private final WtiDocumentStore documentStore;
    private final HostListener hostListener;
    private final WtiStructuredFlowContainer rootFlow;
    private final WtiEditorOverlayCoordinator overlays;
    private final WtiFindReplaceBar findReplaceBar;
    private final WtiSectionBreadcrumbBar breadcrumbBar;
    private final WtiEditorToolbar toolbarContent;
    private final Table toolbarSlot;

    private String panelTitle = "";
    private WtiSaveTarget saveTarget;
    private SaveIntentListener saveIntentListener;
    private boolean panelActive = true;
    private long lastStructureEpoch = -1L;
    private long lastJustExitedEmbedId = -1L;
    private int lastRevealedCaretOffset = -1;
    private String lastPublishedSource;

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

    public WtiStructuredDocumentView(
            WtiEditorWorkspaceHost workspaceHost,
            ToolbarMode toolbarMode,
            WtiLinkTargetProvider targetProvider,
            WtiDocumentStore documentStore,
            HostListener hostListener) {
        this.workspaceHost = workspaceHost;
        this.toolbarMode = toolbarMode == null ? ToolbarMode.ALWAYS_VISIBLE : toolbarMode;
        this.session = new WtiLiveEditorSession(targetProvider);
        final WtiLiveEditorTheme theme = workspaceHost.getSharedTheme();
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
            public void onHorizontalCaretMoved() {
                focusCaretBlock();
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
                overlays.showContextMenuAt(getStage(), stageX, stageY);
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
        this.overlays = new WtiEditorOverlayCoordinator(
                session,
                theme,
                new Runnable() {
                    @Override
                    public void run() {
                        // The host can replace or clear its listener during dispatch.
                        if (saveIntentListener != null) getContextMenu().preserveHostFocus();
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
        this.toolbarContent = new WtiEditorToolbar(theme, new WtiEditorToolbar.Callbacks() {
            @Override
            public void onActionActivated() {
                workspaceHost.setActiveView(WtiStructuredDocumentView.this);
            }

            @Override
            public void onSave() {
                saveDocument();
            }

            @Override
            public void onUndo() {
                undo();
            }

            @Override
            public void onRedo() {
                redo();
            }

            @Override
            public void onWrap(String prefix, String suffix) {
                session.wrapSelection(prefix, suffix);
                focusCaretBlock();
            }

            @Override
            public void onWrapLink() {
                session.wrapSelectionAsLink();
                focusCaretBlock();
            }

            @Override
            public void onInsertCitationTag() {
                session.typeChar('@');
                focusCaretBlock();
            }

            @Override
            public void onFind() {
                openFindBar(false);
            }

            @Override
            public void onToggleReadOnly() {
                session.toggleReadOnly();
                focusCaretBlock();
            }
        });

        this.toolbarSlot = new Table();
        this.toolbarSlot.left();
        refreshToolbarVisibility();

        final float bodyPadTop = toolbarMode == ToolbarMode.ON_FOCUS_ONLY ? 4f : 8f;
        final float bodyPadSide = toolbarMode == ToolbarMode.ON_FOCUS_ONLY ? 8f : 14f;
        final float bodyPadBottom = toolbarMode == ToolbarMode.ON_FOCUS_ONLY ? 6f : 16f;
        add(toolbarSlot).growX().row();
        add(findReplaceBar).growX().row();
        add(breadcrumbBar).growX().row();
        add(rootFlow).growX().top().left().pad(bodyPadTop, bodyPadSide, bodyPadBottom, bodyPadSide);

        session.addListener(new WtiLiveEditorSession.Listener() {
            @Override
            public void onSnapshotChanged(DocumentSnapshot snapshot) {
                applySnapshot(snapshot);
            }
        });
        applySnapshot(session.getSnapshot());
    }

    public WtiLiveEditorSession getSession() {
        return session;
    }

    public WtiLinkEditorPopup getLinkPopup() {
        return overlays.getLinkPopup();
    }

    public WtiCitationPopup getCitationPopup() {
        return overlays.getCitationPopup();
    }

    public WtiCitationResizerPopup getCitationResizerPopup() {
        return overlays.getCitationResizerPopup();
    }

    public WtiEditorContextMenu getContextMenu() {
        return overlays.getContextMenu();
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

    public void setCitationProvider(WtiCitationProvider provider) {
        session.setCitationProvider(provider);
    }

    public void setCitationJumpListener(CitationJumpListener citationJumpListener) {
        overlays.setCitationJumpListener(citationJumpListener);
    }

    public void setSaveTarget(WtiSaveTarget saveTarget) {
        this.saveTarget = saveTarget;
        this.session.setDefaultSaveTarget(saveTarget);
    }

    /// Routes explicit Save requests to the host. Pass null to restore the configured
    /// save target or document store. The host owns persistence while registered.
    public void setSaveIntentListener(SaveIntentListener listener) {
        this.saveIntentListener = listener;
    }

    public void setHostBinding(Object hostBinding) {
        this.session.setHostBinding(hostBinding);
    }

    public Object getHostBinding() {
        return this.session.getHostBinding();
    }

    public String getHostRevision() {
        return this.session.getHostRevision();
    }

    public boolean isBindingAwaitingLoad() {
        return this.session.isBindingAwaitingLoad();
    }

    public void setHostReadOnly(boolean hostReadOnly) {
        this.session.setHostReadOnly(hostReadOnly);
    }

    public void setHostReadOnly(boolean hostReadOnly, String reason) {
        this.session.setHostReadOnly(hostReadOnly, reason);
    }

    public boolean isHostReadOnly() {
        return this.session.isHostReadOnly();
    }

    public void setEnclosingScrollPane(ScrollPane scrollPane) {
        overlays.setEnclosingScrollPane(scrollPane);
    }

    public void setPanelActive(boolean active) {
        if (this.panelActive == active) {
            return;
        }
        this.panelActive = active;
        if (!active) {
            findReplaceBar.closeBar();
            overlays.hideAll();
        }
        refreshToolbarVisibility();
    }

    public boolean isOwnEditingActor(Actor actor) {
        if (actor == null) {
            return false;
        }
        if (actor instanceof WtiFlowTextBlock && actor.isDescendantOf(this)) {
            return true;
        }
        return overlays.isOverlayActor(actor)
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

    public void loadDocument(String documentId, String sourceText, byte[] diskBytes) {
        resetViewTrackingForLoad();
        session.loadDocument(documentId, sourceText, diskBytes);
    }

    /// Loads a document and its host-owned service CAS revision on the UI thread.
    public void loadDocument(String documentId, String sourceText, byte[] diskBytes, String hostRevision) {
        resetViewTrackingForLoad();
        session.loadDocument(documentId, sourceText, diskBytes, hostRevision);
    }

    /// Atomically binds a host identity and loads its matching document on the UI thread.
    public void loadHostDocument(Object hostBinding, String documentId, String sourceText, byte[] diskBytes) {
        resetViewTrackingForLoad();
        session.loadHostDocument(hostBinding, documentId, sourceText, diskBytes);
    }

    /// Atomically binds a host identity and loads its matching document, disk baseline, and
    /// host-owned service CAS revision on the UI thread.
    public void loadHostDocument(
            Object hostBinding,
            String documentId,
            String sourceText,
            byte[] diskBytes,
            String hostRevision) {
        resetViewTrackingForLoad();
        session.loadHostDocument(hostBinding, documentId, sourceText, diskBytes, hostRevision);
    }

    private void resetViewTrackingForLoad() {
        lastStructureEpoch = -1L;
        lastRevealedCaretOffset = -1;
        lastPublishedSource = null;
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

    boolean focusAndRevealPageCaret() {
        final Stage stage = getStage();
        final DocumentSnapshot snap = session.getSnapshot();
        final WtiFlowTextBlock target = snap == null ? null : rootFlow.findTextBlockForOffset(snap.getCaretOffset());
        if (stage == null || target == null) {
            return false;
        }
        workspaceHost.setActiveView(this);
        // Deactivation can close a find bar and restore its former text focus.
        if (!stage.setKeyboardFocus(target)) {
            return false;
        }
        overlays.scheduleRevealCaret(this, rootFlow, panelActive);
        return true;
    }

    public void saveDocument() {
        final SaveIntentListener listener = saveIntentListener;
        if (listener != null) {
            if (session.isReadOnly() || session.isBindingAwaitingLoad()) {
                toolbarContent.showSaveBlocked(session.isBindingAwaitingLoad());
            } else {
                listener.onSaveRequested(this);
            }
            return;
        }
        if (saveTarget != null) {
            if (saveTarget.isAsynchronous()) {
                session.submitSave(saveTarget);
            } else {
                session.save(saveTarget);
            }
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
            workspaceHost.unregisterView(this);
        }
        overlays.onStageChanged(oldStage, stage);
        super.setStage(stage);
        if (stage != null) {
            workspaceHost.registerView(this, stage);
        }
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

        toolbarContent.applySnapshot(snapshot);
        breadcrumbBar.syncTrail(panelActive ? snapshot.getFocusTrail() : null, snapshot.getActiveDocPath());

        if (panelActive && snapshot.getCaretOffset() != lastRevealedCaretOffset) {
            lastRevealedCaretOffset = snapshot.getCaretOffset();
            overlays.scheduleRevealCaret(this, rootFlow, panelActive);
        }
        if (panelActive) {
            overlays.refreshPopups(getStage(), snapshot, rootFlow);
        } else {
            overlays.hidePopupsOnly();
        }

        final String src = snapshot.getSource();
        if (hostListener != null && !src.equals(lastPublishedSource)) {
            lastPublishedSource = src;
            hostListener.onSourceChanged(src, snapshot.getStatusMessage());
        }
    }
}
