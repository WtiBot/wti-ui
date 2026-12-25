package net.wti.ui.demo.wtilang.live.ui;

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
/// Owns the authoritative {@link WtiLiveEditorSession}, recursive {@link WtiStructuredFlowContainer},
/// stage-anchored non-stealing {@link WtiLinkEditorPopup}, compact status/action bar, and
/// smooth caret reveal inside the enclosing {@link ScrollPane}.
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
    private final Label statusLabel;
    private final Label diagLabel;
    private final TextButton saveButton;
    private final TextButton undoButton;
    private final TextButton redoButton;

    private ScrollPane enclosingScrollPane;
    private long lastStructureEpoch = -1L;
    private String lastPublishedSource;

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
            public void onCaretStageMoved(WtiFlowTextBlock.StageAnchor anchor) {
                revealAnchorInScrollPane(anchor);
                refreshPopup(session.getSnapshot());
            }
        };

        this.rootFlow = new WtiStructuredFlowContainer(session, theme, callbacks);
        this.linkPopup = new WtiLinkEditorPopup(session, theme, new Runnable() {
            @Override
            public void run() {
                focusCaretBlock();
            }
        });

        this.saveButton = new TextButton("Save", theme.getButtonStyle());
        saveButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                saveDocument();
            }
        });
        this.undoButton = new TextButton("Undo", theme.getButtonStyle());
        undoButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                session.undo();
                focusCaretBlock();
            }
        });
        this.redoButton = new TextButton("Redo", theme.getButtonStyle());
        redoButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                session.redo();
                focusCaretBlock();
            }
        });

        this.statusLabel = new Label("", theme.getStatusStyle());
        this.statusLabel.setEllipsis(true);
        this.statusLabel.setAlignment(Align.left);

        this.diagLabel = new Label("", theme.getWarningStyle());
        this.diagLabel.setEllipsis(true);
        this.diagLabel.setAlignment(Align.right);

        final Table toolbar = new Table();
        toolbar.pad(4f, 6f, 4f, 6f);
        toolbar.left();
        toolbar.add(saveButton).padRight(4f);
        toolbar.add(undoButton).padRight(4f);
        toolbar.add(redoButton).padRight(8f);
        toolbar.add(statusLabel).growX().minWidth(80f).left();
        toolbar.add(diagLabel).right().padLeft(6f);

        add(toolbar).growX().row();
        add(rootFlow).growX().top().left().pad(8f, 12f, 24f, 12f);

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
        return linkPopup;
    }

    public void setEnclosingScrollPane(ScrollPane scrollPane) {
        this.enclosingScrollPane = scrollPane;
    }

    public boolean isEditingActor(Actor actor) {
        if (actor == null) {
            return false;
        }
        return actor instanceof WtiFlowTextBlock || linkPopup.containsActor(actor);
    }

    public void loadDocument(String documentId, String sourceText, byte[] diskBytes) {
        lastStructureEpoch = -1L;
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

    @Override
    protected void setStage(Stage stage) {
        final Stage oldStage = getStage();
        if (oldStage != null && oldStage != stage) {
            linkPopup.remove();
        }
        super.setStage(stage);
        if (stage != null && linkPopup.getStage() != stage) {
            stage.addActor(linkPopup);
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

        final String dirtyDot = snapshot.isDirty() ? "* " : "";
        statusLabel.setText(dirtyDot + "L" + snapshot.getCaretLine() + ":C" + snapshot.getCaretColumn()
                + "  |  " + snapshot.getStatusMessage());
        final int diagCount = snapshot.getDiagnostics().size();
        diagLabel.setText(diagCount == 0 ? "" : diagCount + " issue" + (diagCount == 1 ? "" : "s"));
        undoButton.setDisabled(!snapshot.canUndo());
        redoButton.setDisabled(!snapshot.canRedo());

        refreshPopup(snapshot);

        final String src = snapshot.getSource();
        if (hostListener != null && !src.equals(lastPublishedSource)) {
            lastPublishedSource = src;
            hostListener.onSourceChanged(src, snapshot.getStatusMessage());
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

    private void revealAnchorInScrollPane(WtiFlowTextBlock.StageAnchor anchor) {
        if (enclosingScrollPane == null || anchor == null) {
            return;
        }
        final com.badlogic.gdx.math.Vector2 local = new com.badlogic.gdx.math.Vector2(anchor.x, anchor.y);
        screenToLocalSafe(enclosingScrollPane.getActor(), local);
        enclosingScrollPane.scrollTo(0f, Math.max(0f, local.y - anchor.lineHeight * 2f), 10f, anchor.lineHeight * 5f);
    }

    private static void screenToLocalSafe(Actor widget, com.badlogic.gdx.math.Vector2 stagePos) {
        if (widget != null && widget.getStage() != null) {
            widget.stageToLocalCoordinates(stagePos);
        }
    }
}
