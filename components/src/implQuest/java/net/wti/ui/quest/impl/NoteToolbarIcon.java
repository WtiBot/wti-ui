package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;

/// Skin-owned note icons render independently of the selected font's glyph coverage.
public final class NoteToolbarIcon {
    public enum Kind { PENCIL, SAVE, CANCEL, TRASH, RELOAD, RENAME, COMMENT }
    private NoteToolbarIcon() {}

    /// Create a focusable editor action using the shared skin on the render thread.
    public static ImageButton create(Skin skin, Kind kind, String description, Runnable activate) {
        return create(skin, kind, description, description, activate);
    }

    /// As above, but the tooltip may differ from the actor name, which tests and focus code look up.
    public static ImageButton create(Skin skin, Kind kind, String description, String tooltip, Runnable activate) {
        return create(skin, kind, description, tooltip, kind != Kind.SAVE && kind != Kind.CANCEL && kind != Kind.TRASH, activate);
    }

    /// As above, choosing whether the tooltip opens above the button (true) or below it.
    public static ImageButton create(Skin skin, Kind kind, String description, String tooltip, boolean preferAbove,
                                     Runnable activate) {
        final TextureRegionDrawable icon = drawable(skin, kind);
        final String disabledKey = "lifequest-note-toolbar-" + kind.name() + "-disabled";
        final TextButton.TextButtonStyle source = skin.get(TextButton.TextButtonStyle.class);
        final ImageButton.ImageButtonStyle style = new ImageButton.ImageButtonStyle(
                null, source.down, null, icon, icon, null);
        style.over = source.over != null ? source.over : source.up;
        style.focused = source.focused != null ? source.focused : style.over;
        style.disabled = new BaseDrawable();
        style.imageDisabled = skin.optional(disabledKey, Drawable.class);
        final ImageButton button = new ImageButton(style);
        // Swapping the hover or focus background must not move the icon.
        button.pad(0);
        button.setName(description);
        NoteTooltip.attach(button,skin,tooltip,true,preferAbove);
        button.getImageCell().size(24);
        button.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (!button.isDisabled()) {
                    activate.run();
                }
            }
        });
        return button;
    }

    /// The icon alone, rasterized once per skin, for actors that are not buttons.
    public static TextureRegionDrawable drawable(Skin skin, Kind kind) {
        final String key = "lifequest-note-toolbar-" + kind.name();
        final String disabledKey = key + "-disabled";
        TextureRegionDrawable icon = skin.optional(key, TextureRegionDrawable.class);
        if (icon == null) {
            final Pixmap shape = new Pixmap(18, 18, Pixmap.Format.RGBA8888);
            try {
                shape.setColor(1, 1, 1, 1);
                switch (kind) {
                    case PENCIL:
                        // Keep a diagonal gap at the tip and cap at small display sizes.
                        shape.fillTriangle(1, 16, 2, 12, 5, 15);
                        shape.fillTriangle(3, 10, 10, 3, 14, 7);
                        shape.fillTriangle(3, 10, 14, 7, 7, 14);
                        shape.drawLine(12, 2, 15, 5);
                        shape.drawLine(12, 1, 16, 5);
                        shape.drawLine(13, 1, 16, 4);
                        break;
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
                    case RENAME:
                        // Text-cursor I-beam: a 2px bar with serifs, distinct from the note pencil.
                        shape.fillRectangle(8, 3, 2, 12);
                        shape.fillRectangle(5, 2, 8, 2);
                        shape.fillRectangle(5, 14, 8, 2);
                        break;
                    case COMMENT:
                        // A speech bubble: the comment box's legend, drawn like the other icons.
                        shape.drawRectangle(1, 2, 16, 11);
                        shape.drawRectangle(2, 3, 14, 9);
                        shape.fillTriangle(4, 12, 4, 17, 9, 12);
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
                skin.add(disabledKey, icon.tint(Color.GRAY), Drawable.class);
            } finally {
                shape.dispose();
            }
        }
        return icon;
    }
}
