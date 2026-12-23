package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.graphics.g2d.TextureRegion;

/** Uses a skin-owned texture so the trash silhouette does not depend on emoji fonts. */
final class NoteToolbarIcon {
    enum Kind { SAVE, CANCEL, TRASH, RELOAD }
    private NoteToolbarIcon() {}

    static ImageButton create(Skin skin, Kind kind, String description, Runnable activate) {
        final String key = "lifequest-note-toolbar-" + kind.name();
        TextureRegionDrawable icon = skin.optional(key, TextureRegionDrawable.class);
        if (icon == null) {
            final Pixmap shape = new Pixmap(18, 18, Pixmap.Format.RGBA8888);
            try {
                shape.setColor(1, 1, 1, 1);
                switch (kind) {
                    case SAVE:
                        shape.fillRectangle(2, 2, 14, 14);
                        shape.setColor(0, 0, 0, 0);
                        shape.setBlending(Pixmap.Blending.None);
                        shape.fillRectangle(5, 3, 7, 4);
                        shape.fillRectangle(5, 10, 8, 5);
                        break;
                    case CANCEL:
                        shape.drawLine(4, 4, 13, 13);
                        shape.drawLine(5, 4, 14, 13);
                        shape.drawLine(4, 13, 13, 4);
                        shape.drawLine(5, 13, 14, 4);
                        break;
                    case RELOAD:
                        // A circular arrow, rasterized like the other toolbar icons because SGX lacks ↻.
                        for (double angle=.18; angle<5.60; angle+=.10) {
                            final int x=(int)Math.round(8+6*Math.cos(angle));
                            final int y=(int)Math.round(9+6*Math.sin(angle));
                            shape.fillRectangle(x,y,2,2);
                        }
                        shape.fillTriangle(10,7,16,7,16,1);
                        break;
                    case TRASH:
                        shape.fillRectangle(3, 4, 12, 2);
                        shape.fillRectangle(7, 2, 4, 2);
                        shape.drawRectangle(5, 7, 8, 9);
                        shape.drawLine(7, 9, 7, 13);
                        shape.drawLine(10, 9, 10, 13);
                        break;
                }
                final Texture texture = new Texture(shape);
                skin.add(key, texture, Texture.class);
                icon = new TextureRegionDrawable(new TextureRegion(texture));
                skin.add(key, icon, TextureRegionDrawable.class);
            } finally {
                shape.dispose();
            }
        }
        final ImageButton button = new ImageButton(new ImageButton.ImageButtonStyle(
                skin.get(TextButton.TextButtonStyle.class).up, skin.get(TextButton.TextButtonStyle.class).down,
                null, icon, icon, null));
        button.setName(description);
        NoteTooltip.attachAbove(button,skin,description,true);
        button.getImageCell().size(24);
        button.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { if(!button.isDisabled())activate.run(); }
        });
        return button;
    }
}
