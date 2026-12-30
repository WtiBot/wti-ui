package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import net.wti.ui.demo.wtilang.live.model.WtiCitationHelper;
import net.wti.ui.demo.wtilang.live.model.WtiCitationIntentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiCitationRangeMath;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

/// Package-private coordinator owning stage-anchored popups (`WtiLinkEditorPopup`,
/// `WtiCitationPopup`, `WtiCitationResizerPopup`, `WtiEditorContextMenu`) and
/// post-layout {@link ScrollPane} caret reveal for {@link WtiStructuredDocumentView}.
final class WtiEditorOverlayCoordinator {

    private final WtiLiveEditorSession session;
    private final WtiLinkEditorPopup linkPopup;
    private final WtiCitationPopup citationPopup;
    private final WtiCitationResizerPopup citationResizerPopup;
    private final WtiEditorContextMenu contextMenu;

    private WtiStructuredDocumentView.CitationJumpListener citationJumpListener;
    private ScrollPane enclosingScrollPane;
    private boolean scrollRevealQueued;

    WtiEditorOverlayCoordinator(
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            Runnable onSaveRequested,
            Runnable onFindRequested,
            Runnable onRenameActiveRequested,
            Runnable returnFocusToEditor) {
        this.session = session;
        this.linkPopup = new WtiLinkEditorPopup(session, theme, returnFocusToEditor);
        this.citationPopup = new WtiCitationPopup(session, theme, returnFocusToEditor);
        this.citationResizerPopup = new WtiCitationResizerPopup(
                session,
                theme,
                new WtiCitationResizerPopup.Callbacks() {
                    @Override
                    public void onJumpToSource(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
                        if (citationJumpListener != null && statement != null) {
                            citationJumpListener.onJumpToCitationSource(statement, sliceStart, sliceEnd);
                        }
                    }

                    @Override
                    public void onReturnFocusToEditor() {
                        if (returnFocusToEditor != null) {
                            returnFocusToEditor.run();
                        }
                    }
                });
        this.contextMenu = new WtiEditorContextMenu(
                session,
                theme,
                onSaveRequested,
                onFindRequested,
                onRenameActiveRequested,
                returnFocusToEditor);
        this.contextMenu.setOnJumpToCitationSource(new Runnable() {
            @Override
            public void run() {
                final WtiCitationHelper.CitationNodeInfo info = session.getCitationAtCaret();
                if (info == null || !info.hasLink() || citationJumpListener == null) {
                    return;
                }
                final WtiCitationStatement stmt =
                        session.getCitationProvider().resolveByTarget(info.getLinkTarget());
                if (stmt == null) {
                    return;
                }
                final WtiCitationRangeMath.InitialSlice slice =
                        WtiCitationRangeMath.resolveInitialSlice(stmt, info.getLinkTarget(), info.getQuoteText());
                if (slice.hasUsableRange()) {
                    citationJumpListener.onJumpToCitationSource(stmt, slice.start, slice.end);
                }
            }
        });
    }

    WtiLinkEditorPopup getLinkPopup() {
        return linkPopup;
    }

    WtiCitationPopup getCitationPopup() {
        return citationPopup;
    }

    WtiCitationResizerPopup getCitationResizerPopup() {
        return citationResizerPopup;
    }

    WtiEditorContextMenu getContextMenu() {
        return contextMenu;
    }

    void setCitationJumpListener(WtiStructuredDocumentView.CitationJumpListener listener) {
        this.citationJumpListener = listener;
    }

    void setEnclosingScrollPane(ScrollPane scrollPane) {
        this.enclosingScrollPane = scrollPane;
    }

    boolean isOverlayActor(Actor actor) {
        return linkPopup.containsActor(actor)
                || citationPopup.containsActor(actor)
                || citationResizerPopup.containsActor(actor)
                || contextMenu.containsActor(actor);
    }

    void hideAll() {
        linkPopup.setVisible(false);
        citationPopup.setVisible(false);
        citationResizerPopup.setVisible(false);
        contextMenu.hideMenu(false);
    }

    void hidePopupsOnly() {
        linkPopup.setVisible(false);
        citationPopup.setVisible(false);
        citationResizerPopup.setVisible(false);
    }

    void showContextMenuAt(Stage stage, float stageX, float stageY) {
        if (stage != null && contextMenu.getStage() != stage) {
            stage.addActor(contextMenu);
        }
        contextMenu.showAtStage(stageX, stageY);
    }

    void onStageChanged(Stage oldStage, Stage newStage) {
        if (oldStage != null && oldStage != newStage) {
            linkPopup.remove();
            citationPopup.remove();
            citationResizerPopup.remove();
            contextMenu.remove();
        }
        if (newStage != null) {
            attach(newStage, linkPopup);
            attach(newStage, citationPopup);
            attach(newStage, citationResizerPopup);
            attach(newStage, contextMenu);
        }
    }

    void refreshPopups(Stage stage, DocumentSnapshot snapshot, WtiStructuredFlowContainer rootFlow) {
        if (snapshot == null) {
            hidePopupsOnly();
            return;
        }
        refreshLinkPopup(stage, snapshot, rootFlow);
        refreshCitationPopups(stage, snapshot, rootFlow);
    }

    void scheduleRevealCaret(
            final WtiStructuredDocumentView owner,
            final WtiStructuredFlowContainer rootFlow,
            final boolean isPanelActive) {
        if (enclosingScrollPane == null || scrollRevealQueued) {
            return;
        }
        scrollRevealQueued = true;
        final Runnable task = new Runnable() {
            @Override
            public void run() {
                scrollRevealQueued = false;
                final DocumentSnapshot snap = session.getSnapshot();
                if (!isPanelActive || snap == null || enclosingScrollPane == null || owner.getStage() == null) {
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

    private void refreshLinkPopup(Stage stage, DocumentSnapshot snapshot, WtiStructuredFlowContainer rootFlow) {
        final LinkIntentSnapshot intent = snapshot.getLinkIntent();
        if (intent == null) {
            linkPopup.setVisible(false);
            return;
        }
        attach(stage, linkPopup);
        final WtiFlowTextBlock block = rootFlow.findTextBlockForOffset(intent.getLabelStart());
        if (block == null) {
            linkPopup.setVisible(false);
            return;
        }
        linkPopup.updateIntent(intent, block.getStageAnchorForSourceOffset(intent.getNodeStart()));
    }

    private void refreshCitationPopups(Stage stage, DocumentSnapshot snapshot, WtiStructuredFlowContainer rootFlow) {
        final WtiCitationIntentSnapshot cite = snapshot.getCitationIntent();
        if (cite == null) {
            citationPopup.setVisible(false);
            citationResizerPopup.setVisible(false);
            return;
        }
        final WtiFlowTextBlock block = rootFlow.findTextBlockForOffset(cite.getTriggerStart());
        if (block == null) {
            citationPopup.setVisible(false);
            citationResizerPopup.setVisible(false);
            return;
        }
        final WtiFlowTextBlock.StageAnchor anchor = block.getStageAnchorForSourceOffset(cite.getTriggerStart());
        if (cite.getMode() == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            citationPopup.setVisible(false);
            attach(stage, citationResizerPopup);
            citationResizerPopup.updateIntent(cite, anchor);
        } else {
            citationResizerPopup.setVisible(false);
            attach(stage, citationPopup);
            citationPopup.updateIntent(cite, anchor);
        }
    }

    private static void attach(Stage stage, Actor actor) {
        if (stage != null && actor.getStage() != stage) {
            stage.addActor(actor);
        }
    }
}
