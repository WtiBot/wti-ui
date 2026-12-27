package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.live.model.InMemoryWtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.InMemoryWtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiCitationRangeMath;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.ui.WtiCrossPanelCitationProvider;
import net.wti.ui.demo.wtilang.live.ui.WtiEditorWorkspaceHost;
import net.wti.ui.demo.wtilang.live.ui.WtiMultiPanelBoardView;
import net.wti.ui.demo.wtilang.live.ui.WtiStructuredDocumentView;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/// Package-private coordinator owning the R2 live-editor and multi-panel workspace modes,
/// dirty-switch guard, and cross-panel citation backlink routing for {@link WtiDemoSplitShell}.
final class WtiDemoLiveModeHost {

    interface HostCallbacks {
        void onLiveSourceChanged(String optionalPrefix, String newSource, String statusMessage);

        void onEventMessage(String message);

        void onShowCitationBanner(WtiCitationStatement statement, int sliceStart, int sliceEnd);

        void onHideCitationBanner();

        void onMountLiveActor(Actor actor, boolean showLegacyEditButton);

        void onMountReaderSnapshot(String liveText);

        void onCloseLegacyEditorIfOpen();

        void onDirtySwitchConfirmed(int targetIndex);

        void onUpdateModeButtons(String liveLabel, String multiLabel);

        void onResetRenderedScroll();
    }

    private final WtiDocumentStore documentStore;
    private final WtiEditorWorkspaceHost workspaceHost;
    private final WtiCrossPanelCitationProvider citationProvider;
    private final WtiStructuredDocumentView liveEditorView;
    private final WtiMultiPanelBoardView multiPanelView;
    private final WtiDirtySwitchBanner dirtySwitchBanner;
    private final HostCallbacks callbacks;

    private boolean liveEditorEnabled;
    private boolean multiPanelEnabled;

    WtiDemoLiveModeHost(
            boolean useR2,
            List<WtiExampleEntry> entries,
            WtiDocumentStore documentStore,
            WtiDemoShellTheme theme,
            ScrollPane enclosingScrollPane,
            final HostCallbacks callbacks) {
        this.documentStore = documentStore;
        this.callbacks = callbacks;
        this.liveEditorEnabled = useR2;
        this.dirtySwitchBanner = new WtiDirtySwitchBanner(theme, new WtiDirtySwitchBanner.Callbacks() {
            @Override
            public void onSaveAndSwitch(int targetIndex) {
                if (liveEditorView != null) {
                    final WtiLiveEditorSession.SaveResult res = liveEditorView.getSession().save(documentStore);
                    if (!res.isSaved()) {
                        callbacks.onEventMessage(res.getMessage());
                        return;
                    }
                }
                callbacks.onDirtySwitchConfirmed(targetIndex);
            }

            @Override
            public void onDiscardAndSwitch(int targetIndex) {
                if (liveEditorView != null) {
                    liveEditorView.getSession().revertToSaved();
                }
                callbacks.onDirtySwitchConfirmed(targetIndex);
            }

            @Override
            public void onCancel() {
                callbacks.onEventMessage("Kept current draft");
                if (liveEditorEnabled && liveEditorView != null) {
                    liveEditorView.focusCaretBlock();
                }
            }
        });

        if (!useR2) {
            this.workspaceHost = null;
            this.citationProvider = null;
            this.liveEditorView = null;
            this.multiPanelView = null;
            return;
        }

        final WtiLinkTargetProvider provider = new InMemoryWtiLinkTargetProvider(entries);
        this.workspaceHost = new WtiEditorWorkspaceHost(theme);
        this.citationProvider = new WtiCrossPanelCitationProvider(
                new InMemoryWtiCitationProvider(),
                this.workspaceHost);
        this.liveEditorView = new WtiStructuredDocumentView(
                this.workspaceHost,
                WtiStructuredDocumentView.ToolbarMode.ALWAYS_VISIBLE,
                provider,
                documentStore,
                new WtiStructuredDocumentView.HostListener() {
                    @Override
                    public void onSourceChanged(String newSource, String liveStatus) {
                        if (!liveEditorEnabled || multiPanelEnabled) {
                            return;
                        }
                        callbacks.onLiveSourceChanged("", newSource, liveStatus);
                    }
                });
        this.liveEditorView.setCitationProvider(this.citationProvider);
        this.liveEditorView.setCitationJumpListener(new WtiStructuredDocumentView.CitationJumpListener() {
            @Override
            public void onJumpToCitationSource(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                jumpToCitationSource(statement, sliceStart, sliceEnd);
            }
        });
        this.liveEditorView.setEnclosingScrollPane(enclosingScrollPane);

        this.multiPanelView = new WtiMultiPanelBoardView(
                this.workspaceHost,
                provider,
                this.citationProvider,
                documentStore,
                new WtiMultiPanelBoardView.HostListener() {
                    @Override
                    public void onActiveSourceChanged(String panelTitle, String newSource, String liveStatus) {
                        if (!multiPanelEnabled) {
                            return;
                        }
                        callbacks.onLiveSourceChanged(panelTitle, newSource, panelTitle + ": " + liveStatus);
                    }

                    @Override
                    public void onCitationJumpRequested(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                        callbacks.onShowCitationBanner(statement, sliceStart, sliceEnd);
                    }
                });
        this.multiPanelView.setEnclosingScrollPane(enclosingScrollPane);
    }

    WtiDirtySwitchBanner getDirtySwitchBanner() {
        return dirtySwitchBanner;
    }

    boolean supportsLiveEditor() {
        return liveEditorView != null;
    }

    WtiEditorWorkspaceHost getWorkspaceHost() {
        return workspaceHost;
    }

    boolean isMultiPanelEnabled() {
        return multiPanelEnabled && multiPanelView != null;
    }

    boolean isLiveEditorEnabled() {
        return (liveEditorEnabled && liveEditorView != null) || isMultiPanelEnabled();
    }

    String getSingleDocumentDraft() {
        return liveEditorEnabled && !multiPanelEnabled && liveEditorView != null
                ? liveEditorView.getSession().getSource() : null;
    }

    WtiStructuredDocumentView getActiveView() {
        return workspaceHost != null && workspaceHost.getActiveView() != null
                ? workspaceHost.getActiveView()
                : liveEditorView;
    }

    boolean isLiveEditorActor(Actor actor) {
        return (liveEditorEnabled || multiPanelEnabled)
                && workspaceHost != null
                && workspaceHost.isEditingActor(actor);
    }

    boolean guardDirtySwitch(WtiExampleEntry currentEntry, WtiExampleEntry nextEntry, int targetIndex) {
        if (currentEntry != null && liveEditorView != null
                && liveEditorView.getSession().getSnapshot().isDirty()) {
            if (nextEntry == currentEntry) {
                return false;
            }
            dirtySwitchBanner.showFor(currentEntry.getTitle(), targetIndex);
            callbacks.onEventMessage("Save or revert your draft in Live Editor before switching examples");
            return true;
        }
        return false;
    }

    void hideDirtyBanner() {
        dirtySwitchBanner.hideBanner();
    }

    boolean mountLiveIfActive(WtiExampleEntry entry) {
        if (!liveEditorEnabled || liveEditorView == null) {
            return false;
        }
        loadLiveExample(entry);
        callbacks.onMountLiveActor(liveEditorView, false);
        liveEditorView.focusCaretBlock();
        return true;
    }

    void loadLiveExample(WtiExampleEntry entry) {
        if (liveEditorView == null || entry == null) {
            return;
        }
        byte[] savedBytes = null;
        String initialSource = entry.getSourceText();
        try {
            if (documentStore.exists(entry.getId())) {
                savedBytes = documentStore.load(entry.getId());
                if (savedBytes != null) {
                    initialSource = new String(savedBytes, StandardCharsets.UTF_8);
                }
            }
        } catch (IOException ignored) {
            // Fall back to catalog example bytes if saved entry cannot be read.
        }
        liveEditorView.loadDocument(entry.getId(), initialSource, savedBytes);
    }

    boolean handleCitationLink(String target) {
        if (citationProvider == null || target == null || !target.startsWith("cite:")) {
            return false;
        }
        final WtiCitationStatement stmt = citationProvider.resolveByTarget(target);
        if (stmt != null) {
            final WtiCitationRangeMath.InitialSlice slice =
                    WtiCitationRangeMath.resolveInitialSlice(stmt, target, "");
            if (slice.isSourceChanged()) {
                callbacks.onEventMessage(
                        "Source changed since citation (pinned @" + slice.pinnedDigest
                                + ", current @" + slice.currentDigest + ") \u2014 pin preserved");
                return true;
            }
            jumpToCitationSource(stmt, slice.start, slice.end);
            return true;
        }
        callbacks.onEventMessage("Cited source unavailable: " + target);
        return true;
    }

    void jumpToCitationSource(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
        if (statement == null) {
            return;
        }
        if (statement.isLivePanel() && multiPanelView != null) {
            if (!multiPanelEnabled) {
                toggleMultiPanelMode(null);
            }
            if (multiPanelView.jumpToPanelStatement(statement, statement.getSourceDigest(), sliceStart, sliceEnd)) {
                callbacks.onHideCitationBanner();
                callbacks.onEventMessage("Jumped to cited panel: " + statement.getSourceLabel());
                return;
            }
        }
        callbacks.onShowCitationBanner(statement, sliceStart, sliceEnd);
    }

    void toggleMultiPanelMode(WtiExampleEntry selectedEntry) {
        if (multiPanelView == null) {
            return;
        }
        multiPanelEnabled = !multiPanelEnabled;
        if (multiPanelEnabled) {
            dirtySwitchBanner.hideBanner();
            callbacks.onCloseLegacyEditorIfOpen();
            callbacks.onUpdateModeButtons("Reader View", "Single Doc");
            callbacks.onMountLiveActor(multiPanelView, false);
            callbacks.onEventMessage(
                    "Multi-panel board (" + multiPanelView.getPanelCount() + " live panels sharing one host)");
            callbacks.onResetRenderedScroll();
        } else {
            callbacks.onUpdateModeButtons(liveEditorEnabled ? "Reader View" : "Live Editor", "Multi-Panel");
            liveEditorEnabled = false;
            toggleLiveEditorMode(selectedEntry);
        }
    }

    void toggleLiveEditorMode(WtiExampleEntry selectedEntry) {
        if (liveEditorView == null || selectedEntry == null) {
            return;
        }
        if (multiPanelEnabled) {
            multiPanelEnabled = false;
            liveEditorEnabled = false;
        }
        liveEditorEnabled = !liveEditorEnabled;
        callbacks.onUpdateModeButtons(liveEditorEnabled ? "Reader View" : "Live Editor", "Multi-Panel");
        if (liveEditorEnabled) {
            if (!selectedEntry.getId().equals(liveEditorView.getSession().getDocumentId())) {
                loadLiveExample(selectedEntry);
            }
            callbacks.onCloseLegacyEditorIfOpen();
            callbacks.onMountLiveActor(liveEditorView, false);
            liveEditorView.focusCaretBlock();
            // The other mode may have last updated the companion pane. Rebind the
            // single document even when its existing draft was mounted without reloading.
            callbacks.onLiveSourceChanged("", liveEditorView.getSession().getSource(), null);
            callbacks.onEventMessage("Live structured editor active (Ctrl+E for reader view)");
        } else {
            liveEditorView.getLinkPopup().setVisible(false);
            callbacks.onMountReaderSnapshot(liveEditorView.getSession().getSource());
            callbacks.onEventMessage("Reader view active (Ctrl+E for live editor)");
        }
        callbacks.onResetRenderedScroll();
    }
}
