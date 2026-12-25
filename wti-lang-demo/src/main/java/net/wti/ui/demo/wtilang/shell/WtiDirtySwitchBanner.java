package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;

/// Compact inline confirmation banner shown when switching examples while a live draft is dirty.
///
/// Preserves the non-destructive `selectIndex(...) == false` contract while giving users
/// one-click `Save & Switch`, `Discard & Switch`, and `Cancel` actions.
public final class WtiDirtySwitchBanner extends Table {

    public interface Callbacks {
        void onSaveAndSwitch(int targetIndex);

        void onDiscardAndSwitch(int targetIndex);

        void onCancel();
    }

    private final Label messageLabel;
    private int pendingTargetIndex = -1;

    public WtiDirtySwitchBanner(WtiDemoShellTheme theme, final Callbacks callbacks) {
        if (theme.getWarning().background != null) {
            setBackground(theme.getWarning().background);
        }
        pad(5f, 10f, 5f, 10f);
        left();
        setVisible(false);

        final Label.LabelStyle textStyle = new Label.LabelStyle(theme.getWarning());
        textStyle.background = null;
        this.messageLabel = new Label("", textStyle);
        this.messageLabel.setWrap(true);
        this.messageLabel.setAlignment(Align.left);

        final TextButton saveSwitchBtn = makeBtn("Save & Switch", theme, new Runnable() {
            @Override
            public void run() {
                final int idx = pendingTargetIndex;
                hideBanner();
                if (callbacks != null && idx >= 0) {
                    callbacks.onSaveAndSwitch(idx);
                }
            }
        });
        final TextButton discardBtn = makeBtn("Discard & Switch", theme, new Runnable() {
            @Override
            public void run() {
                final int idx = pendingTargetIndex;
                hideBanner();
                if (callbacks != null && idx >= 0) {
                    callbacks.onDiscardAndSwitch(idx);
                }
            }
        });
        final TextButton cancelBtn = makeBtn("Cancel", theme, new Runnable() {
            @Override
            public void run() {
                hideBanner();
                if (callbacks != null) {
                    callbacks.onCancel();
                }
            }
        });

        add(messageLabel).growX().minWidth(120f).left().padRight(8f);
        add(saveSwitchBtn).padRight(4f);
        add(discardBtn).padRight(4f);
        add(cancelBtn);
    }

    public void showFor(String currentTitle, int targetIndex) {
        this.pendingTargetIndex = targetIndex;
        messageLabel.setText("Unsaved changes in \"" + currentTitle + "\". Save or discard before switching?");
        setVisible(true);
        invalidateHierarchy();
    }

    public void hideBanner() {
        pendingTargetIndex = -1;
        if (isVisible()) {
            setVisible(false);
            invalidateHierarchy();
        }
    }

    private static TextButton makeBtn(String label, WtiDemoShellTheme theme, final Runnable action) {
        final TextButton btn = new TextButton(label, theme.getButton());
        btn.pad(2f, 8f, 2f, 8f);
        btn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                action.run();
            }
        });
        return btn;
    }
}
