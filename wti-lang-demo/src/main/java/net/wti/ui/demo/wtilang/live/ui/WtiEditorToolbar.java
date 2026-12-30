package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;

/// Package-private compact icons-over-words toolbar strip for {@link WtiStructuredDocumentView}.
final class WtiEditorToolbar extends Table {

    interface Callbacks {
        void onActionActivated();

        void onSave();

        void onUndo();

        void onRedo();

        void onWrap(String prefix, String suffix);

        void onWrapLink();

        void onInsertCitationTag();

        void onFind();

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
    private final Label pinBadgeLabel;
    private final Label diagLabel;

    WtiEditorToolbar(WtiLiveEditorTheme theme, final Callbacks callbacks) {
        this.theme = theme;
        this.callbacks = callbacks;

        if (theme.getToolbarBg() != null) {
            setBackground(theme.getToolbarBg());
        }
        pad(3f, 6f, 3f, 6f);
        left();

        this.saveButton = makeButton("Save", new Runnable() {
            @Override
            public void run() {
                callbacks.onSave();
            }
        });
        this.undoButton = makeButton("\u21b6", new Runnable() {
            @Override
            public void run() {
                callbacks.onUndo();
            }
        });
        this.redoButton = makeButton("\u21b7", new Runnable() {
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
        final TextButton underlineButton = makeButton("U", new Runnable() {
            @Override
            public void run() {
                callbacks.onWrap("__", "__");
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
        final TextButton findButton = makeButton("\u2315", new Runnable() {
            @Override
            public void run() {
                callbacks.onFind();
            }
        });

        this.savedBadgeLabel = new Label(" Saved ", theme.getSavedBadgeStyle());
        this.savedBadgeLabel.setAlignment(Align.center);

        this.readOnlyBadgeLabel = new Label(" Locked ", theme.getReadOnlyBadgeStyle());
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

        this.pinBadgeLabel = new Label("", theme.getDarkWarningStyle());
        this.pinBadgeLabel.setEllipsis(true);
        this.pinBadgeLabel.setAlignment(Align.right);

        this.diagLabel = new Label("", theme.getDarkWarningStyle());
        this.diagLabel.setEllipsis(true);
        this.diagLabel.setAlignment(Align.right);

        add(saveButton).padRight(3f);
        add(undoButton).padRight(2f);
        add(redoButton).padRight(5f);
        add(savedBadgeLabel).padRight(5f);
        add(readOnlyBadgeLabel).padRight(6f);
        add(boldButton).padRight(2f);
        add(italicButton).padRight(2f);
        add(underlineButton).padRight(2f);
        add(codeButton).padRight(2f);
        add(linkButton).padRight(2f);
        add(citeButton).padRight(2f);
        add(findButton).padRight(8f);
        add(statusLabel).growX().minWidth(40f).left();
        add(pinBadgeLabel).right().padLeft(4f);
        add(diagLabel).right().padLeft(4f);
    }

    /// A transient notice only. The next snapshot restores ordinary document status.
    void showSaveBlocked(boolean awaitingLoad) {
        statusLabel.setText(awaitingLoad ? "Load the document before saving" : "Read-only document");
    }

    void applySnapshot(DocumentSnapshot snapshot) {
        readOnlyBadgeLabel.setVisible(snapshot.isReadOnly());
        final WtiSaveReceipt receipt = snapshot.getLastSaveReceipt();
        if (snapshot.isDirty()) {
            savedBadgeLabel.setText(snapshot.isBehindSavePoint() ? " Behind " : " Unsaved ");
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

        final int pinCount = snapshot.getPinIssues().size();
        if (pinCount == 0) {
            pinBadgeLabel.setText("");
        } else {
            pinBadgeLabel.setText(" " + pinCount + (pinCount == 1 ? " pin!" : " pins!") + " ");
        }

        final int diagCount = snapshot.getDiagnostics().size();
        diagLabel.setText(diagCount == 0 ? "" : " " + diagCount + " issue" + (diagCount == 1 ? "" : "s") + " ");
        undoButton.setDisabled(!snapshot.canUndo());
        redoButton.setDisabled(!snapshot.canRedo());
    }

    private TextButton makeButton(String label, final Runnable action) {
        final TextButton btn = new TextButton(label, theme.getLightToolbarButtonStyle());
        btn.pad(2f, 6f, 2f, 6f);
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
