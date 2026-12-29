package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;

import java.util.function.Consumer;

/// Visual card frame for one panel inside {@link WtiMultiPanelBoardView}.
///
/// Renders an unmistakable focus rail + highlighted header when active, a compact live
/// dirty/saved/conflict/pin badge, inline title rename on unlocked cards, and a 1-click
/// `Edit`/`Lock` toggle.
final class WtiBoardCardFrame extends Table {

    private final String docId;
    private String title;
    private final WtiStructuredDocumentView cardView;
    private final WtiLiveEditorTheme theme;
    private final Consumer<String> onRenameCommitted;
    private final Table cardInner;
    private final Table cardHeader;
    private final Table titleSlot;
    private final Label titleLabel;
    private final TextField renameField;
    private final Label statusBadge;
    private final Label pinBadge;
    private final TextButton renameButton;
    private final Cell<TextButton> renameCell;
    private final TextButton lockToggle;

    private boolean focused;
    private boolean renaming;

    WtiBoardCardFrame(
            String docId,
            String title,
            final WtiStructuredDocumentView cardView,
            WtiLiveEditorTheme theme,
            final Runnable onLockToggled) {
        this(docId, title, cardView, theme, onLockToggled, null);
    }

    WtiBoardCardFrame(
            String docId,
            String title,
            final WtiStructuredDocumentView cardView,
            WtiLiveEditorTheme theme,
            final Runnable onLockToggled,
            final Consumer<String> onRenameCommitted) {
        this.docId = docId;
        this.title = title == null ? "" : title;
        this.cardView = cardView;
        this.theme = theme;
        this.onRenameCommitted = onRenameCommitted;

        if (theme.getCloseRule() != null) {
            setBackground(theme.getCloseRule());
        }
        pad(1f, 3f, 1f, 1f);

        this.cardInner = new Table();
        if (theme.getPaperBg() != null) {
            this.cardInner.setBackground(theme.getPaperBg());
        }
        this.cardInner.top().left();

        this.cardHeader = new Table();
        if (theme.getSectionHeaderBg() != null) {
            this.cardHeader.setBackground(theme.getSectionHeaderBg());
        }
        this.cardHeader.pad(2f, 8f, 2f, 6f);

        this.titleLabel = new Label(this.title, theme.getDarkStatusStyle());
        this.titleLabel.setEllipsis(true);
        this.titleLabel.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (getTapCount() >= 2 && onRenameCommitted != null && !cardView.getSession().isReadOnly()) {
                    beginInlineRename();
                } else {
                    cardView.focusCaretBlock();
                }
            }
        });

        this.renameField = new TextField("", theme.getFieldStyle());
        this.renameField.setMessageText("Page title...");
        this.renameField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    commitInlineRename();
                    return true;
                }
                if (keycode == Input.Keys.ESCAPE) {
                    cancelInlineRename(true);
                    return true;
                }
                return false;
            }
        });

        this.titleSlot = new Table();
        this.titleSlot.left();
        this.titleSlot.add(titleLabel).left().growX().minWidth(40f);

        this.statusBadge = new Label(" Saved ", theme.getSavedBadgeStyle());
        this.statusBadge.setAlignment(Align.center);

        this.pinBadge = new Label("", theme.getDarkWarningStyle());
        this.pinBadge.setAlignment(Align.center);

        this.renameButton = new TextButton("Rename", theme.getInactiveChipStyle());
        this.renameButton.pad(1f, 6f, 1f, 6f);
        this.renameButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (renameButton.isDisabled() || cardView.getSession().isReadOnly()) {
                    return;
                }
                if (renaming) {
                    commitInlineRename();
                } else {
                    beginInlineRename();
                }
            }
        });

        this.lockToggle = new TextButton(
                cardView.getSession().isReadOnly() ? "Edit" : "Lock",
                theme.getInactiveChipStyle());
        this.lockToggle.pad(1f, 6f, 1f, 6f);
        this.lockToggle.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                cardView.getSession().toggleReadOnly();
                syncFromSnapshot(cardView.getSession().getSnapshot());
                if (onLockToggled != null) {
                    onLockToggled.run();
                }
                cardView.focusCaretBlock();
            }
        });

        this.cardHeader.add(titleSlot).left().growX().minWidth(40f).padRight(6f);
        this.cardHeader.add(pinBadge).right().padRight(4f);
        this.cardHeader.add(statusBadge).right().padRight(6f);
        this.renameCell = this.cardHeader.add((TextButton) null).right();
        this.cardHeader.add(lockToggle).right();

        this.cardInner.add(this.cardHeader).growX().row();
        this.cardInner.add(cardView).growX().top().left();
        add(this.cardInner).growX();

        cardView.getSession().addListener(new WtiLiveEditorSession.Listener() {
            @Override
            public void onSnapshotChanged(DocumentSnapshot snapshot) {
                syncFromSnapshot(snapshot);
            }
        });
        syncFromSnapshot(cardView.getSession().getSnapshot());
    }

    String getDocId() {
        return docId;
    }

    String getTitle() {
        return title;
    }

    void setTitle(String newTitle) {
        this.title = newTitle == null ? "" : newTitle;
        this.titleLabel.setText(this.title);
    }

    WtiStructuredDocumentView getCardView() {
        return cardView;
    }

    boolean isFocused() {
        return focused;
    }

    boolean isRenaming() {
        return renaming;
    }

    TextButton getRenameButton() {
        return renameButton;
    }

    TextField getRenameField() {
        return renameField;
    }

    /// Starts inline title editing on an unlocked card without mutating read-only cards.
    void beginInlineRename() {
        if (renaming || onRenameCommitted == null || cardView.getSession().isReadOnly()) {
            return;
        }
        renaming = true;
        cardView.getWorkspaceHost().setActiveView(cardView);
        renameField.setText(title);
        renameField.selectAll();
        titleSlot.clearChildren();
        titleSlot.add(renameField).left().growX().minWidth(80f);
        renameButton.setText("Done");
        invalidateHierarchy();
        final Stage stage = getStage();
        if (stage != null) {
            stage.setKeyboardFocus(renameField);
        }
    }

    private void commitInlineRename() {
        if (!renaming) {
            return;
        }
        final String updated = renameField.getText();
        renaming = false;
        restoreTitleLabel();
        if (onRenameCommitted != null) {
            onRenameCommitted.accept(updated);
        }
        cardView.focusCaretBlock();
    }

    void cancelInlineRename(boolean restoreFocus) {
        if (!renaming) {
            return;
        }
        renaming = false;
        restoreTitleLabel();
        if (restoreFocus) {
            cardView.focusCaretBlock();
        }
    }

    private void restoreTitleLabel() {
        titleSlot.clearChildren();
        titleSlot.add(titleLabel).left().growX().minWidth(40f);
        renameButton.setText("Rename");
        invalidateHierarchy();
    }

    void setFocused(boolean focused) {
        this.focused = focused;
        if (!focused && renaming) {
            cancelInlineRename(false);
        }
        if (focused) {
            if (theme.getBorderFocused() != null) {
                setBackground(theme.getBorderFocused());
            }
            if (theme.getFocusedCardHeaderBg() != null) {
                cardHeader.setBackground(theme.getFocusedCardHeaderBg());
            }
            pad(2f, 5f, 2f, 2f);
        } else {
            if (theme.getCloseRule() != null) {
                setBackground(theme.getCloseRule());
            }
            if (theme.getSectionHeaderBg() != null) {
                cardHeader.setBackground(theme.getSectionHeaderBg());
            }
            pad(1f, 3f, 1f, 1f);
        }
        invalidateHierarchy();
    }

    void syncFromSnapshot(DocumentSnapshot snap) {
        if (snap == null) {
            return;
        }
        final boolean locked = snap.isReadOnly();
        lockToggle.setText(locked ? "Edit" : "Lock");
        if (locked && renaming) {
            cancelInlineRename(false);
        }
        final boolean canRename = !locked && onRenameCommitted != null;
        renameButton.setDisabled(!canRename);
        final TextButton wantedRename = canRename ? renameButton : null;
        if (renameCell.getActor() != wantedRename) {
            renameCell.setActor(wantedRename).padRight(canRename ? 4f : 0f);
            cardHeader.invalidateHierarchy();
        }

        final int pinCount = snap.getPinIssues().size();
        pinBadge.setText(pinCount == 0 ? "" : (" " + pinCount + (pinCount == 1 ? " pin! " : " pins! ")));

        final WtiSaveReceipt receipt = snap.getLastSaveReceipt();
        if (receipt != null && receipt.getStatus() == WtiSaveReceipt.Status.CONFLICT) {
            statusBadge.setText(" Conflict ");
            statusBadge.setStyle(theme.getDarkWarningStyle());
        } else if (receipt != null && receipt.getStatus() == WtiSaveReceipt.Status.INVALID_SYNTAX) {
            statusBadge.setText(" Blocked ");
            statusBadge.setStyle(theme.getDarkWarningStyle());
        } else if (receipt != null && receipt.getStatus() == WtiSaveReceipt.Status.IO_ERROR) {
            statusBadge.setText(" Error ");
            statusBadge.setStyle(theme.getDarkWarningStyle());
        } else if (snap.isDirty()) {
            statusBadge.setText(snap.isBehindSavePoint() ? " Behind " : " Unsaved ");
            statusBadge.setStyle(theme.getUnsavedBadgeStyle());
        } else {
            statusBadge.setText(" Saved ");
            statusBadge.setStyle(theme.getSavedBadgeStyle());
        }
    }
}
