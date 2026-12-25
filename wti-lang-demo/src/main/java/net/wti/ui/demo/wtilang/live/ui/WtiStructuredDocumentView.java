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
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme;

/// Complete dynamic Scene2D host for the keyboard-first live structured WTI-lang editor.
///
/// Owns a single quiet light-paper toolbar row (`Save`, `Undo`, `Redo`, `B`, `I`, `Code`, `Link`),
/// authoritative {@link WtiLiveEditorSession}, smoothly animated {@link WtiStructuredFlowContainer},
/// stage-anchored non-stealing {@link WtiLinkEditorPopup}, and post-layout caret scroll reveal.
public final class WtiStructuredDocumentView extends Table {

    /// Host notifications back to the demo split shell (live left-pane source sync, etc.).
    public interface HostListener {
        void onSourceChanged(String source, String statusMessage);
    }

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final WtiDocumentStore documentStore;
    private final HostListener hostListener;
    private final WtiStructuredFlowContainer rootFlow;
    private final WtiLinkEditorPopup linkPopup;
    private final WtiEditorContextMenu contextMenu;
    private final WtiSectionBreadcrumbBar breadcrumbBar;
    private final Label savedBadgeLabel;
    private final Label statusLabel;
    private final Label diagLabel;
    private final TextButton saveButton;
    private final TextButton undoButton;
    private final TextButton redoButton;

    private ScrollPane enclosingScrollPane;
    private long lastStructureEpoch = -1L;
    private int lastRevealedCaretOffset = -1;
    private String lastPublishedSource;
    private boolean scrollRevealQueued;

    public WtiStructuredDocumentView(
            WtiLinkTargetProvider targetProvider,
            WtiDocumentStore documentStore,
            WtiDemoShellTheme shellTheme,
            HostListener hostListener) {
        this.session = new WtiLiveEditorSession(targetProvider);
        this.theme = new WtiLiveEditorTheme(shellTheme);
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
                showContextMenuAt(stageX, stageY);
            }
        };

        this.rootFlow = new WtiStructuredFlowContainer(session, theme, callbacks);
        this.linkPopup = new WtiLinkEditorPopup(session, theme, new Runnable() {
            @Override
            public void run() {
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

        this.savedBadgeLabel = new Label(" Saved ", theme.getSavedBadgeStyle());
        this.savedBadgeLabel.setAlignment(Align.center);

        this.statusLabel = new Label("", theme.getDarkStatusStyle());
        this.statusLabel.setEllipsis(true);
        this.statusLabel.setAlignment(Align.left);

        this.diagLabel = new Label("", theme.getDarkWarningStyle());
        this.diagLabel.setEllipsis(true);
        this.diagLabel.setAlignment(Align.right);

        final Table toolbar = new Table();
        if (theme.getToolbarBg() != null) {
            toolbar.setBackground(theme.getToolbarBg());
        }
        toolbar.pad(4f, 8f, 4f, 8f);
        toolbar.left();
        toolbar.add(saveButton).padRight(4f);
        toolbar.add(undoButton).padRight(4f);
        toolbar.add(redoButton).padRight(6f);
        toolbar.add(savedBadgeLabel).padRight(8f);
        toolbar.add(boldButton).padRight(3f);
        toolbar.add(italicButton).padRight(3f);
        toolbar.add(codeButton).padRight(3f);
        toolbar.add(linkButton).padRight(10f);
        toolbar.add(statusLabel).growX().minWidth(60f).left();
        toolbar.add(diagLabel).right().padLeft(6f);

        add(toolbar).growX().row();
        add(breadcrumbBar).growX().row();
        add(rootFlow).growX().top().left().pad(10f, 14f, 28f, 14f);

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

    public void setEnclosingScrollPane(ScrollPane scrollPane) {
        this.enclosingScrollPane = scrollPane;
    }

    public WtiEditorContextMenu getContextMenu() {
        return contextMenu;
    }

    public boolean isEditingActor(Actor actor) {
        if (actor == null) {
            return false;
        }
        return actor instanceof WtiFlowTextBlock || linkPopup.containsActor(actor) || contextMenu.containsActor(actor);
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
        session.save(documentStore);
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

    private final com.badlogic.gdx.scenes.scene2d.InputListener dismissMenuListener =
            new com.badlogic.gdx.scenes.scene2d.InputListener() {
                @Override
                public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                    if (contextMenu.isVisible() && !contextMenu.containsActor(event.getTarget())) {
                        contextMenu.hideMenu(false);
                    }
                    return false;
                }
            };

    @Override
    protected void setStage(Stage stage) {
        final Stage oldStage = getStage();
        if (oldStage != null && oldStage != stage) {
            linkPopup.remove();
            contextMenu.remove();
            oldStage.removeCaptureListener(dismissMenuListener);
        }
        super.setStage(stage);
        if (stage != null) {
            if (linkPopup.getStage() != stage) {
                stage.addActor(linkPopup);
            }
            if (contextMenu.getStage() != stage) {
                stage.addActor(contextMenu);
            }
            stage.addCaptureListener(dismissMenuListener);
        }
    }

    private void applySnapshot(DocumentSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        rootFlow.syncBlock(snapshot.getRootBlock(), snapshot, false);

        final boolean structureChanged = snapshot.getStructureEpoch() != lastStructureEpoch;
        lastStructureEpoch = snapshot.getStructureEpoch();
        if (structureChanged && !session.isPopoverEngaged()) {
            focusCaretBlock();
        }

        if (snapshot.isDirty()) {
            savedBadgeLabel.setText(" Unsaved ");
            savedBadgeLabel.setStyle(theme.getUnsavedBadgeStyle());
        } else {
            savedBadgeLabel.setText(" Saved ");
            savedBadgeLabel.setStyle(theme.getSavedBadgeStyle());
        }
        statusLabel.setText("L" + snapshot.getCaretLine() + ":C" + snapshot.getCaretColumn()
                + "  \u00b7  " + snapshot.getStatusMessage());
        breadcrumbBar.syncTrail(snapshot.getFocusTrail());
        final int diagCount = snapshot.getDiagnostics().size();
        diagLabel.setText(diagCount == 0 ? "" : " " + diagCount + " issue" + (diagCount == 1 ? "" : "s") + " ");
        undoButton.setDisabled(!snapshot.canUndo());
        redoButton.setDisabled(!snapshot.canRedo());

        if (snapshot.getCaretOffset() != lastRevealedCaretOffset) {
            lastRevealedCaretOffset = snapshot.getCaretOffset();
            scheduleRevealCaret();
        }
        refreshPopup(snapshot);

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
                if (snap == null || enclosingScrollPane == null || getStage() == null) {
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
}
