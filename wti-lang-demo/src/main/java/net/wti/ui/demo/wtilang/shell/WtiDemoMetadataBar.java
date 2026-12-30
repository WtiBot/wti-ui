package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus;

/// Package-private collapsible metadata strip displaying example status, references,
/// expected behavior, and dialect notes.
final class WtiDemoMetadataBar extends Table {

    private final WtiDemoShellTheme theme;
    private final Label statusBadgeLabel;
    private final Label featureAreaLabel;
    private final Label referencesLabel;
    private final Label expectedLabel;
    private final Label limitationLabel;
    private final Table limitationSlot;

    WtiDemoMetadataBar(WtiDemoShellTheme theme) {
        this.theme = theme;
        this.statusBadgeLabel = new Label("", theme.getBadgeWorks());
        this.statusBadgeLabel.setAlignment(Align.center);
        this.featureAreaLabel = new Label("", theme.getHeading());
        this.featureAreaLabel.setAlignment(Align.left);
        this.referencesLabel = new Label("", theme.getMuted());
        this.referencesLabel.setAlignment(Align.left);
        this.referencesLabel.setWrap(true);
        this.expectedLabel = new Label("", theme.getUi());
        this.expectedLabel.setWrap(true);
        this.expectedLabel.setAlignment(Align.topLeft);
        this.limitationLabel = new Label("", theme.getMuted());
        this.limitationLabel.setWrap(true);
        this.limitationLabel.setAlignment(Align.topLeft);
        this.limitationSlot = new Table();
        this.limitationSlot.top().left();

        final Table headingRow = new Table();
        headingRow.left();
        headingRow.add(statusBadgeLabel).padRight(10f);
        headingRow.add(featureAreaLabel).padRight(12f);
        headingRow.add(referencesLabel).growX().minWidth(0f);

        if (theme.getPanel() != null) {
            setBackground(theme.getPanel());
        }
        pad(6f, 12f, 6f, 12f);
        add(headingRow).growX().left().row();
        add(expectedLabel).growX().left().padTop(3f).row();
        add(limitationSlot).growX().left();
    }

    void update(WtiExampleEntry entry) {
        final WtiFeatureStatus status = entry.getStatus();
        statusBadgeLabel.setText(" " + status.getDisplayLabel().toUpperCase() + " ");
        if (status == WtiFeatureStatus.WORKS) {
            statusBadgeLabel.setStyle(theme.getBadgeWorks());
        } else if (status == WtiFeatureStatus.PARTIAL) {
            statusBadgeLabel.setStyle(theme.getBadgePartial());
        } else {
            statusBadgeLabel.setStyle(theme.getBadgeUnsupported());
        }
        featureAreaLabel.setText(entry.getFeatureArea());

        final StringBuilder refs = new StringBuilder();
        if (!entry.getQuestReferences().isEmpty()) {
            refs.append(entry.getQuestReferences());
        }
        if (!entry.getTestReference().isEmpty()) {
            if (refs.length() > 0) {
                refs.append(" \u2022 ");
            }
            refs.append(entry.getTestReference());
        }
        referencesLabel.setText(refs.toString());

        expectedLabel.setText(entry.getExpectedBehavior().isEmpty()
                ? ""
                : "Expected: " + entry.getExpectedBehavior());
        limitationSlot.clearChildren();
        if (entry.getDialectLimitation().isEmpty()) {
            limitationLabel.setText("");
        } else {
            limitationLabel.setText("Dialect note: " + entry.getDialectLimitation());
            limitationSlot.add(limitationLabel).growX().left().padTop(2f);
        }
    }

    void showEmpty() {
        statusBadgeLabel.setText("EMPTY");
        statusBadgeLabel.setStyle(theme.getBadgeUnsupported());
        featureAreaLabel.setText("No examples configured");
        referencesLabel.setText("");
        expectedLabel.setText("The configured catalog returned no examples.");
        limitationLabel.setText("");
        limitationSlot.clearChildren();
    }
}
