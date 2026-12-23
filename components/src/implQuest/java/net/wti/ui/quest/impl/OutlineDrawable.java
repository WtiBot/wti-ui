package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/** One pixel around the edge and nothing inside. */
final class OutlineDrawable extends BaseDrawable {
    private final Drawable line;

    private OutlineDrawable(final Drawable line) {
        this.line = line;
    }

    /** Null when the skin has no plain region to draw with. */
    static Drawable of(final Skin skin, final Color color) {
        return skin.has("white", TextureRegion.class) ? new OutlineDrawable(skin.newDrawable("white", color)) : null;
    }

    @Override public void draw(final Batch batch, final float x, final float y, final float width, final float height) {
        line.draw(batch, x, y, width, 1);
        line.draw(batch, x, y + height - 1, width, 1);
        line.draw(batch, x, y, 1, height);
        line.draw(batch, x + width - 1, y, 1, height);
    }
}
