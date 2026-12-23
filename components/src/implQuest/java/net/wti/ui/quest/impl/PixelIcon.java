package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;

/** A picture made for the pixels it is shown with. It starts on a whole pixel, or its thin lines would blur. */
final class PixelIcon extends TextureRegionDrawable {
    private final Color shade = new Color(), before = new Color();
    /** Screen pixels per layout unit. */
    private final float density;

    PixelIcon(final TextureRegion region, final float density, final Color shade) {
        super(region);
        this.density = density;
        this.shade.set(shade);
        setMinSize(region.getRegionWidth() / density, region.getRegionHeight() / density);
    }

    PixelIcon shaded(final Color color) {
        return new PixelIcon(getRegion(), density, color);
    }

    @Override public void draw(final Batch batch, final float x, final float y, final float width, final float height) {
        before.set(batch.getColor());
        batch.setColor(before.r * shade.r, before.g * shade.g, before.b * shade.b, before.a * shade.a);
        super.draw(batch, Math.round(x * density) / density, Math.round(y * density) / density, width, height);
        batch.setColor(before);
    }
}
