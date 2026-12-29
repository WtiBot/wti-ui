package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt;

/// Visual card frame for one panel inside {@link WtiMultiPanelBoardView}.
///
/// Renders an unmistakable focus rail + highlighted header when active, a compact live
/// dirty/saved/conflict/pin badge, and a 1-click `Edit`/`Lock` toggle.
final class WtiBoardCardFrame extends Table {

    private final String docId;
    private final String title;
    private final WtiStructuredDocumentView cardView;
    private final WtiLiveEditorTheme theme;
    private final Table cardInner;
    private final Table cardHeader;
    private final Label statusBadge;
    private final Label pinBadge;
    private final TextButton lockToggle;

    WtiBoardCardFrame(
            String docId,
            String title,
            final WtiStructuredDocumentView cardView,
            WtiLiveEditorTheme theme,
            final Runnable onLockToggled) {
        this.docId = docId;
        this.title = title;
        this.cardView = cardView;
        this.theme = theme;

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

        final Label titleLabel = new Label(title, theme.getDarkStatusStyle());
        titleLabel.setEllipsis(true);

        this.statusBadge = new Label(" Saved ", theme.getSavedBadgeStyle());
        this.statusBadge.setAlignment(Align.center);

        this.pinBadge = new Label("", theme.getDarkWarningStyle());
        this.pinBadge.setAlignment(Align.center);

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

        this.cardHeader.add(titleLabel).left().growX().minWidth(40f).padRight(6f);
        this.cardHeader.add(pinBadge).right().padRight(4f);
        this.cardHeader.add(statusBadge).right().padRight(6f);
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

    WtiStructuredDocumentView getCardView() {
        return cardView;
    }

    void setFocused(boolean focused) {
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
        lockToggle.setText(snap.isReadOnly() ? "Edit" : "Lock");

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
