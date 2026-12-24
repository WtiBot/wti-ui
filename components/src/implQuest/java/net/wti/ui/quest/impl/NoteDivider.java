package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;

/** One light rule between saved notes. A skin without a plain white region keeps only the spacing. */
final class NoteDivider extends Image {
    NoteDivider(final Skin skin) {
        super(skin.has("white", TextureRegion.class) ? skin.newDrawable("white", new Color(1f, 1f, 1f, .22f)) : null);
        setName("note-divider");
        setTouchable(Touchable.disabled);
    }
}
