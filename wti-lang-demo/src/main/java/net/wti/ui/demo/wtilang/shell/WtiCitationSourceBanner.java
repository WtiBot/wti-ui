package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;

/// Package-private dismissible banner displaying a cited source statement with the exact
/// cited chunk bracketed (`⟦...⟧`) and an optional `Open Panel ↗` button for live cards.
final class WtiCitationSourceBanner extends Table {

    interface OpenPanelListener {
        void onOpenPanel(WtiCitationStatement statement, int sliceStart, int sliceEnd);
    }

    private final Table banner;
    private final Label messageLabel;
    private final TextButton openPanelButton;
    private WtiCitationStatement shownStatement;
    private int shownStart;
    private int shownEnd;

    WtiCitationSourceBanner(WtiDemoShellTheme theme, final OpenPanelListener openPanelListener) {
        top().left();
        final Label.LabelStyle statusBase = theme.getStatus();
        this.messageLabel = new Label("", new Label.LabelStyle(statusBase.font, statusBase.fontColor));
        this.messageLabel.setWrap(true);
        this.messageLabel.setAlignment(Align.topLeft);

        this.openPanelButton = new TextButton("Open Panel \u2197", theme.getButton());
        this.openPanelButton.setVisible(false);
        this.openPanelButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (shownStatement != null && shownStatement.isLivePanel() && openPanelListener != null) {
                    openPanelListener.onOpenPanel(shownStatement, shownStart, shownEnd);
                }
            }
        });

        final TextButton closeButton = new TextButton("Close", theme.getButton());
        closeButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                hide();
            }
        });

        this.banner = new Table();
        if (theme.getBar() != null) {
            this.banner.setBackground(theme.getBar());
        }
        this.banner.pad(6f, 10f, 6f, 10f);
        this.banner.add(messageLabel).growX().minWidth(0f).left().padRight(8f);
        this.banner.add(openPanelButton).padRight(4f);
        this.banner.add(closeButton).right();
    }

    void show(WtiCitationStatement statement, int sliceStart, int sliceEnd) {
        if (statement == null) {
            return;
        }
        this.shownStatement = statement;
        this.shownStart = sliceStart;
        this.shownEnd = sliceEnd;
        final String full = statement.getFullText();
        final int s = Math.max(0, Math.min(sliceStart, full.length()));
        final int e = Math.max(s, Math.min(sliceEnd, full.length()));
        final String highlighted = full.substring(0, s)
                + "\u27e6" + full.substring(s, e) + "\u27e7"
                + full.substring(e);
        final String ts = statement.getTimestampLabel().isEmpty() ? "" : (" \u00b7 " + statement.getTimestampLabel());
        messageLabel.setText(
                "Cited source \u00b7 @" + statement.getAuthorHandle()
                        + " \u00b7 " + statement.getSourceLabel() + ts + "\n" + highlighted);
        openPanelButton.setVisible(statement.isLivePanel());
        clearChildren();
        add(banner).growX();
        invalidateHierarchy();
    }

    void hide() {
        shownStatement = null;
        clearChildren();
        invalidateHierarchy();
    }
}
