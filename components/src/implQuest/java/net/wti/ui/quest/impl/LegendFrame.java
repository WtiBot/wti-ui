package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/** A thin border with its name set into the top edge, like an HTML fieldset. */
final class LegendFrame extends Table {
    private static final Color EDGE = new Color(.45f, .55f, .72f, .75f);
    private static final float INSET = 10, GAP = 5;
    private final Label legend;
    private final Drawable line;
    final Cell<Actor> body;

    LegendFrame(final Skin skin, final String name, final Actor content) {
        super(skin);
        legend = skin.has("small", Label.LabelStyle.class) ? new Label(name, skin, "small") : new Label(name, skin);
        legend.setTouchable(Touchable.disabled);
        legend.setName("legend:" + name);
        line = skin.has("white", TextureRegion.class) ? skin.newDrawable("white", EDGE) : null;
        add(legend).left().padLeft(INSET + GAP).row();
        body = add(content).growX().minWidth(0).pad(0, 1, 1, 1);
    }

    @Override protected void drawBackground(final Batch batch, final float parentAlpha, final float x, final float y) {
        super.drawBackground(batch, parentAlpha, x, y);
        if (line == null) {
            return;
        }
        batch.setColor(1, 1, 1, getColor().a * parentAlpha);
        // The top edge runs through the middle of the name and stops on both sides of it.
        final float top = y + legend.getY() + (float) Math.floor(legend.getHeight() / 2);
        final float left = x + legend.getX() - GAP, right = x + legend.getX() + legend.getPrefWidth() + GAP;
        final float end = x + getWidth();
        line.draw(batch, x, top, Math.max(0, left - x), 1);
        line.draw(batch, right, top, Math.max(0, end - right), 1);
        line.draw(batch, x, y, getWidth(), 1);
        line.draw(batch, x, y, 1, top - y);
        line.draw(batch, end - 1, y, 1, top - y);
    }
}
