package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/// Package-private banner surfacing parse failures and unsupported/marker-only nodes honestly.
final class WtiDemoWarningBanner extends Table {

    private final Table warningBanner;
    private final Label warningBannerLabel;
    private String warningBannerText = "";

    WtiDemoWarningBanner(WtiDemoShellTheme theme) {
        top().left();
        final Label.LabelStyle warnBase = theme.getWarning();
        this.warningBannerLabel = new Label("", new Label.LabelStyle(warnBase.font, warnBase.fontColor));
        this.warningBannerLabel.setWrap(true);
        this.warningBannerLabel.setAlignment(Align.topLeft);

        this.warningBanner = new Table();
        if (warnBase.background != null) {
            this.warningBanner.setBackground(warnBase.background);
        }
        this.warningBanner.add(warningBannerLabel).growX().minWidth(0f).top().left().pad(6f, 10f, 6f, 10f);
    }

    String getWarningBannerText() {
        return warningBannerText;
    }

    void clearWarning() {
        warningBannerText = "";
        warningBannerLabel.setText("");
        clearChildren();
    }

    void update(WtiRenderedDocument rendered) {
        final List<WtiDocUnsupported> unsupported = rendered.getUnsupportedNodes();
        final boolean hasUnsupported = unsupported != null && !unsupported.isEmpty();
        if (rendered.isSuccess() && !hasUnsupported) {
            clearWarning();
            return;
        }
        final StringBuilder message = new StringBuilder();
        if (!rendered.isSuccess()) {
            final WtiDocFailure failure = rendered.getFailure();
            message.append("Parse failed");
            if (failure != null && failure.getLine() > 0) {
                message.append(" at line ").append(failure.getLine());
                if (failure.getColumn() > 0) {
                    message.append(":").append(failure.getColumn());
                }
            }
            if (failure != null && !failure.getMessage().isEmpty()) {
                message.append(" - ").append(failure.getMessage());
            }
            message.append(". Raw text is shown below without silent edits.");
        }
        if (hasUnsupported) {
            if (message.length() > 0) {
                message.append("\n");
            }
            final Set<String> kinds = new LinkedHashSet<String>();
            for (int i = 0; i < unsupported.size(); i++) {
                kinds.add(unsupported.get(i).getKind());
            }
            message.append("Unsupported / marker-only nodes: ")
                    .append(unsupported.size())
                    .append(" (")
                    .append(WtiSourceStats.joinStrings(kinds, ", "))
                    .append("). Shown inline as faint markers.");
        }
        warningBannerText = message.toString();
        warningBannerLabel.setText(warningBannerText);
        clearChildren();
        add(warningBanner).growX();
    }
}
