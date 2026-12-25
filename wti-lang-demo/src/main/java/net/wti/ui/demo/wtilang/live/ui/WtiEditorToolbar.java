package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;

/// Package-private compact toolbar strip for {@link WtiStructuredDocumentView}.
final class WtiEditorToolbar extends Table {

    interface Callbacks {
        void onActionActivated();

        void onSave();

        void onUndo();

        void onRedo();

        void onWrap(String prefix, String suffix);

        void onWrapLink();

        void onInsertCitationTag();

        void onToggleReadOnly();
    }

    private final WtiLiveEditorTheme theme;
    private final Callbacks callbacks;
    private final TextButton saveButton;
    private final TextButton undoButton;
    private final TextButton redoButton;
    private final Label savedBadgeLabel;
    private final Label readOnlyBadgeLabel;
    private final Label statusLabel;
    private final Label diagLabel;

    WtiEditorToolbar(WtiLiveEditorTheme theme, final Callbacks callbacks) {
        this.theme = theme;
        this.callbacks = callbacks;

        if (theme.getToolbarBg() != null) {
            setBackground(theme.getToolbarBg());
        }
        pad(4f, 8f, 4f, 8f);
        left();

        this.saveButton = makeButton("Save", new Runnable() {
            @Override
            public void run() {
                callbacks.onSave();
            }
        });
        this.undoButton = makeButton("Undo", new Runnable() {
            @Override
            public void run() {
                callbacks.onUndo();
            }
        });
        this.redoButton = makeButton("Redo", new Runnable() {
            @Override
            public void run() {
                callbacks.onRedo();
            }
        });
        final TextButton boldButton = makeButton("B", new Runnable() {
            @Override
            public void run() {
                callbacks.onWrap("*", "*");
            }
        });
        final TextButton italicButton = makeButton("I", new Runnable() {
            @Override
            public void run() {
                callbacks.onWrap("_", "_");
            }
        });
        final TextButton codeButton = makeButton("`", new Runnable() {
            @Override
            public void run() {
                callbacks.onWrap("`", "`");
            }
        });
        final TextButton linkButton = makeButton("[]", new Runnable() {
            @Override
            public void run() {
                callbacks.onWrapLink();
            }
        });
        final TextButton citeButton = makeButton("@", new Runnable() {
            @Override
            public void run() {
                callbacks.onInsertCitationTag();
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
                callbacks.onToggleReadOnly();
            }
        });

        this.statusLabel = new Label("", theme.getDarkStatusStyle());
        this.statusLabel.setEllipsis(true);
        this.statusLabel.setAlignment(Align.left);

        this.diagLabel = new Label("", theme.getDarkWarningStyle());
        this.diagLabel.setEllipsis(true);
        this.diagLabel.setAlignment(Align.right);

        add(saveButton).padRight(4f);
        add(undoButton).padRight(4f);
        add(redoButton).padRight(6f);
        add(savedBadgeLabel).padRight(6f);
        add(readOnlyBadgeLabel).padRight(8f);
        add(boldButton).padRight(3f);
        add(italicButton).padRight(3f);
        add(codeButton).padRight(3f);
        add(linkButton).padRight(3f);
        add(citeButton).padRight(10f);
        add(statusLabel).growX().minWidth(60f).left();
        add(diagLabel).right().padLeft(6f);
    }

    void applySnapshot(DocumentSnapshot snapshot) {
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
        final int diagCount = snapshot.getDiagnostics().size();
        diagLabel.setText(diagCount == 0 ? "" : " " + diagCount + " issue" + (diagCount == 1 ? "" : "s") + " ");
        undoButton.setDisabled(!snapshot.canUndo());
        redoButton.setDisabled(!snapshot.canRedo());
    }

    private TextButton makeButton(String label, final Runnable action) {
        final TextButton btn = new TextButton(label, theme.getLightToolbarButtonStyle());
        btn.pad(2f, 8f, 2f, 8f);
        btn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (!btn.isDisabled()) {
                    callbacks.onActionActivated();
                    action.run();
                }
            }
        });
        return btn;
    }
}
