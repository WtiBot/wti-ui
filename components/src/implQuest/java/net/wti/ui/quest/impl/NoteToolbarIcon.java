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
    public enum Kind { PENCIL, SAVE, CANCEL, TRASH, RELOAD, RENAME, COMMENT, OPEN, CLOSED, DOT, QUEST, SHARE, INFO }
    private static final Color LIT = new Color(.45f, .75f, 1f, 1f);
    private NoteToolbarIcon() {}

    /// Create a focusable editor action using the shared skin on the render thread.
    public static ImageButton create(Skin skin, Kind kind, String description, Runnable activate) {
        return create(skin, kind, description, description, activate);
    }

    /// As above, but the tooltip may differ from the actor name, which tests and focus code look up.
    public static ImageButton create(Skin skin, Kind kind, String description, String tooltip, Runnable activate) {
        return create(skin, kind, description, tooltip, kind != Kind.SAVE && kind != Kind.CANCEL && kind != Kind.TRASH
                && kind != Kind.QUEST, activate);
    }

    /// As above, choosing whether the tooltip opens above the button (true) or below it.
    public static ImageButton create(Skin skin, Kind kind, String description, String tooltip, boolean preferAbove,
                                     Runnable activate) {
        final Drawable icon = drawable(skin, kind);
        final Drawable lit = skin.optional(litKey(kind), Drawable.class);
        // No tile behind the icon: the tooltip is the only box a pointer brings up.
        final ImageButton.ImageButtonStyle style = new ImageButton.ImageButtonStyle(
                null, null, null, icon, lit, null);
        style.imageOver = style.imageCheckedOver = lit;
        style.focused = focusOutline(skin);
        style.disabled = new BaseDrawable();
        style.imageDisabled = skin.optional(disabledKey(kind), Drawable.class);
        final ImageButton button = new ImageButton(style);
        // The focus outline must not move the icon.
        button.pad(0);
        button.setName(description);
        if (kind == Kind.OPEN || kind == Kind.CLOSED) {
            NoteTooltip.attachInMargin(button, skin, tooltip);
        } else if (kind == Kind.INFO) {
            NoteTooltip.attachHelp(button, skin, tooltip);
        } else {
            NoteTooltip.attach(button, skin, tooltip, true, preferAbove);
        }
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

    /// A text button that behaves like the icons beside it: no tile, lit words under the pointer, an outline for focus.
    public static TextButton.TextButtonStyle flat(final Skin skin, final TextButton.TextButtonStyle source) {
        final TextButton.TextButtonStyle style = new TextButton.TextButtonStyle(source);
        style.up = style.over = style.down = null;
        style.checked = style.checkedOver = style.checkedDown = null;
        style.checkedFocused = style.focused = focusOutline(skin);
        // A no-op drawable stops a disabled button from falling back to the focus outline.
        style.disabled = new BaseDrawable();
        style.overFontColor = style.downFontColor = style.checkedOverFontColor = LIT;
        if (style.disabledFontColor == null) {
            style.disabledFontColor = Color.GRAY;
        }
        return style;
    }

    /// One pixel around the button, so the keyboard position shows without looking like a second box.
    private static Drawable focusOutline(final Skin skin) {
        return OutlineDrawable.of(skin, LIT);
    }

    private static String litKey(final Kind kind) {
        return key(kind) + "-lit";
    }

    private static String key(final Kind kind) {
        return "lifequest-note-toolbar-" + kind.name();
    }

    private static String disabledKey(final Kind kind) {
        return key(kind) + "-disabled";
    }

    /// The shared picture alone, drawn once per skin.
    static Drawable drawable(final Skin skin, final Kind kind) {
        final String key = key(kind);
        TextureRegionDrawable icon = skin.optional(key, TextureRegionDrawable.class);
        if (icon == null) {
            final int size = 18;
            final Pixmap shape = new Pixmap(size, size, Pixmap.Format.RGBA8888);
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
                        // An outlined speech bubble. The number of comments stands beside it.
                        shape.fillRectangle(3, 2, 12, 2);
                        shape.fillRectangle(3, 11, 12, 2);
                        shape.fillRectangle(1, 4, 2, 7);
                        shape.fillRectangle(15, 4, 2, 7);
                        shape.fillTriangle(4, 12, 9, 12, 4, 16);
                        break;
                    case OPEN:
                        shape.drawLine(4, 6, 9, 11);
                        shape.drawLine(4, 7, 9, 12);
                        shape.drawLine(14, 6, 9, 11);
                        shape.drawLine(14, 7, 9, 12);
                        break;
                    case CLOSED:
                        shape.drawLine(6, 4, 11, 9);
                        shape.drawLine(7, 4, 12, 9);
                        shape.drawLine(6, 14, 11, 9);
                        shape.drawLine(7, 14, 12, 9);
                        break;
                    case DOT:
                        shape.fillCircle(9, 9, 5);
                        break;
                    case QUEST:
                        // The checkbox a comment gets when it becomes a quest.
                        shape.drawRectangle(2, 2, 14, 14);
                        shape.drawRectangle(3, 3, 12, 12);
                        shape.drawLine(6, 9, 8, 11);
                        shape.drawLine(6, 10, 8, 12);
                        shape.drawLine(8, 11, 12, 6);
                        shape.drawLine(8, 12, 12, 7);
                        break;
                    case SHARE:
                        // Two links of a chain: for now sharing means copying a link.
                        for (int thick = 0; thick < 2; thick++) {
                            shape.drawRectangle(1 + thick, 6 + thick, 9 - 2 * thick, 6 - 2 * thick);
                            shape.drawRectangle(8 + thick, 6 + thick, 9 - 2 * thick, 6 - 2 * thick);
                        }
                        break;
                    case INFO:
                        shape.drawCircle(9, 9, 7);
                        shape.drawCircle(9, 9, 8);
                        shape.fillRectangle(8, 5, 2, 2);
                        shape.fillRectangle(8, 8, 2, 6);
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
                skin.add(disabledKey(kind), icon.tint(Color.GRAY), Drawable.class);
                skin.add(litKey(kind), icon.tint(LIT), Drawable.class);
            } finally {
                shape.dispose();
            }
        }
        return icon;
    }
}
