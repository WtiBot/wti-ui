package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;

import java.util.Set;

/// One quest description: a single line, or the full wrapped text after a tap.
/// An ellipsis alone was easy to miss, so a brighter More or Less says when a tap does something.
final class ChecklistDescription extends Table {
    private final Label text, toggle;
    private final String full, firstLine, key;
    private final Set<String> expanded;
    private final float firstLineWidth;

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
        toggle = label(skin, "More");
        toggle.setName("description-toggle:" + definition);
        toggle.setAlignment(Align.topRight);
        add(text).growX().minWidth(0).top();
        // Always reserve the space, so showing the word never changes the width it depends on.
        add(toggle).minWidth(48).padLeft(8).top();
        final ClickListener tap = new ClickListener() {
            @Override public void clicked(final InputEvent event, final float x, final float y) {
                toggle();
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

    @Override public void layout() {
        super.layout();
        final boolean hidesLines = !firstLine.equals(full);
        final boolean cutShort = firstLineWidth > text.getWidth() + .5f;
        toggle.setVisible(hidesLines || cutShort);
    }
}
