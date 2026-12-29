package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Value;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.quest.api.ChecklistSnapshot;

import java.util.Set;

/// One quest description: a single line, or the full wrapped text after a tap.
/// An ellipsis alone was easy to miss, so a quiet More or Less below it says when a tap does something.
final class ChecklistDescription extends Table {
    private static final Color QUIET = new Color(.58f, .58f, .58f, 1f);
    private final Label text, toggle;
    private final Cell<Label> toggleCell;
    private final String full, firstLine, key;
    private final Set<String> expanded;
    private final float firstLineWidth;
    /// Opens or closes the whole quest. Null when the row has nothing else to open.
    private Runnable whole;

    /// Keep the recorded/editable occurrence in its usual details, and label the differing source.
    static String displayText(final ChecklistSnapshot.Entry entry) {
        final ChecklistSnapshot.DefinitionText current = entry.getCurrentDefinitionText();
        final String original = entry.getDescription();
        if (current == null) return original;
        final String recorded = original == null || original.trim().isEmpty() ? "No description for this run" : original;
        final StringBuilder text = new StringBuilder(recorded).append("\n\nCurrent quest definition (read only)");
        if (current.getTitle() != null && !current.getTitle().equals(entry.getTitle())) {
            text.append("\n").append(current.getTitle());
        }
        final String description = current.getDescription();
        if (current.descriptionDiffersFrom(original)) {
            if (description == null || description.trim().isEmpty()) text.append("\nNo description");
            else text.append("\n").append(description);
        }
        return text.toString();
    }

    /// `expanded` is owned by the goal view, so the choice survives a rebuild of this actor.
    ChecklistDescription(final Skin skin, final String definition, final String full, final String key,
                         final Set<String> expanded) {
        this.full = full;
        this.key = key;
        this.expanded = expanded;
        firstLine = full.split("\\R", 2)[0];
        text = label(skin, firstLine);
        text.setName("description:" + definition);
        text.setColor(Color.LIGHT_GRAY);
        text.setAlignment(Align.topLeft);
        firstLineWidth = new GlyphLayout(text.getStyle().font, firstLine).width * text.getFontScaleX();
        toggle = skin.has("small-white", Label.LabelStyle.class)
                ? new Label("More", skin, "small-white") : label(skin, "More");
        toggle.setColor(QUIET);
        toggle.setName("description-toggle:" + definition);
        toggle.setAlignment(Align.center);
        add(text).growX().minWidth(0).top().row();
        // A line of its own, only when there is something to show or fold.
        toggleCell = add(toggle).growX().minWidth(0);
        toggle.setVisible(!hidesLines());
        offerToggle(hidesLines());
        final ClickListener tap = new ClickListener() {
            @Override public void clicked(final InputEvent event, final float x, final float y) {
                if (whole == null) toggle();
                else whole.run();
            }
        };
        text.addListener(tap);
        toggle.addListener(tap);
        apply();
    }

    private static Label label(final Skin skin, final String value) {
        return skin.has("small", Label.LabelStyle.class) ? new Label(value, skin, "small") : new Label(value, skin);
    }

    private boolean isOpen() {
        return expanded.contains(key);
    }

    /// The text and the comments of a quest open and close together, whichever of them is pressed.
    void opens(final Runnable action) {
        whole = action;
    }

    void showFull(final boolean full) {
        if (full != isOpen()) toggle();
    }

    private void toggle() {
        if (!expanded.remove(key)) {
            expanded.add(key);
        }
        apply();
        text.invalidateHierarchy();
    }

    private void apply() {
        final boolean open = isOpen();
        text.setText(open ? full : firstLine);
        text.setWrap(open);
        text.setEllipsis(open ? null : "...");
        toggle.setText(open ? "Less" : "More");
    }

    private boolean hidesLines() {
        return !firstLine.equals(full);
    }

    private void offerToggle(final boolean offered) {
        if (toggle.isVisible() == offered) {
            return;
        }
        toggle.setVisible(offered);
        toggleCell.height(offered ? Value.prefHeight : Value.zero);
        invalidateHierarchy();
    }

    @Override public void layout() {
        super.layout();
        final boolean cutShort = firstLineWidth > text.getWidth() + .5f;
        offerToggle(hidesLines() || cutShort);
    }
}
