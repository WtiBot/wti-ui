package net.wti.ui.quest.impl;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.ImageButton;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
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
        // Its own size is a whole number of screen pixels; stretching it would blur it.
        button.getImageCell().size(icon.getMinWidth(), icon.getMinHeight());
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
        final TextureRegionDrawable known = skin.optional(key, TextureRegionDrawable.class);
        if (known != null) {
            return known;
        }
        final float density = density();
        final int size = Math.max(1, Math.round(height(skin) * density));
        final float[] cover = shape(kind).cover(size);
        final Pixmap picture = new Pixmap(size, size, Pixmap.Format.RGBA8888);
        try {
            picture.setBlending(Pixmap.Blending.None);
            for (int i = 0; i < cover.length; i++) {
                picture.drawPixel(i % size, i / size, 0xffffff00 | Math.round(cover[i] * 255));
            }
            final Texture texture = new Texture(picture);
            texture.setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
            skin.add(key, texture, Texture.class);
            final PixelIcon icon = new PixelIcon(new TextureRegion(texture), density, Color.WHITE);
            skin.add(key, icon, TextureRegionDrawable.class);
            skin.add(disabledKey(kind), icon.shaded(Color.GRAY), Drawable.class);
            skin.add(litKey(kind), icon.shaded(LIT), Drawable.class);
            return icon;
        } finally {
            picture.dispose();
        }
    }

    private static float density() {
        final float value = Gdx.graphics == null ? 1 : Gdx.graphics.getDensity();
        return value > 0 && !Float.isInfinite(value) ? value : 1;
    }

    /// As tall as the words beside it look, which is a little less than their line.
    static float height(final Skin skin) {
        final Label.LabelStyle words = skin.optional("default", Label.LabelStyle.class);
        final float line = words == null || words.font == null ? 0 : words.font.getLineHeight();
        return line <= 0 ? 20 : Math.max(16, Math.min(28, Math.round(line * .85f)));
    }

    /// Lucide icons, on their own grid of 24 with lines 2 wide. Source and license: components/licenses/lucide.txt.
    static VectorIcon shape(final Kind kind) {
        switch (kind) {
            case PENCIL: // pencil
                return lucide("M21.174 6.812a1 1 0 0 0-3.986-3.987L3.842 16.174a2 2 0 0 0-.5.83l-1.321 4.352a.5.5 0 0 0 .623.622l4.353-1.32a2 2 0 0 0 .83-.497z",
                        "m15 5 4 4");
            case SAVE: // save
                return lucide("M15.2 3a2 2 0 0 1 1.4.6l3.8 3.8a2 2 0 0 1 .6 1.4V19a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z",
                        "M17 21v-7a1 1 0 0 0-1-1H8a1 1 0 0 0-1 1v7", "M7 3v4a1 1 0 0 0 1 1h7");
            case CANCEL: // x
                return lucide("M18 6 6 18", "m6 6 12 12");
            case TRASH: // trash-2
                return lucide("M10 11v6", "M14 11v6", "M19 6v14a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2V6", "M3 6h18",
                        "M8 6V4a2 2 0 0 1 2-2h4a2 2 0 0 1 2 2v2");
            case RELOAD: // rotate-cw
                return lucide("M21 12a9 9 0 1 1-9-9c2.52 0 4.93 1 6.74 2.74L21 8", "M21 3v5h-5");
            case RENAME: // text-cursor
                return lucide("M17 22h-1a4 4 0 0 1-4-4V6a4 4 0 0 1 4-4h1", "M7 22h1a4 4 0 0 0 4-4", "M7 2h1a4 4 0 0 1 4 4");
            case COMMENT: // message-square
                return lucide("M22 17a2 2 0 0 1-2 2H6.828a2 2 0 0 0-1.414.586l-2.202 2.202A.71.71 0 0 1 2 21.286V5a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2z");
            case OPEN: // chevron-down
                return lucide("m6 9 6 6 6-6");
            case CLOSED: // chevron-right
                return lucide("m9 18 6-6-6-6");
            case QUEST: // square-check, its rect written as a path
                return lucide("M5 3h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2z", "m16 9-5.5 5.5L8 12");
            case SHARE: // link, because sharing copies the address for now
                return lucide("m11 6 1.5-1.5a5 5 0 0 1 8.415 3.51A5 5 0 0 1 19.5 11.5L18 13",
                        "m13 18-1.5 1.5a5 5 0 0 1-8.415-3.51A5 5 0 0 1 4.5 12.5L6 11", "m9 15 6-6");
            case INFO: // info, its circle written as a path
                return lucide("M2 12a10 10 0 1 0 20 0a10 10 0 1 0-20 0", "M12 16v-4", "M12 8h.01");
            case DOT: // not an icon of the set: a point under a wide round pen
                return new VectorIcon(18, 10, "M9 9h.01");
            default:
                throw new IllegalArgumentException("No picture for " + kind);
        }
    }

    private static VectorIcon lucide(final String... paths) {
        return new VectorIcon(24, 2, paths);
    }
}
