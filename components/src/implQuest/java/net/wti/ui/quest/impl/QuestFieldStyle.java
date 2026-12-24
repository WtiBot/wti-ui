package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/** Text fields that sit inside a quest row and follow its dark colours instead of the skin's light form field. */
public final class QuestFieldStyle {
    private static final Color FILL = new Color(0f, 0f, 0f, .32f);
    private static final Color SELECTION = new Color(.22f, .42f, .75f, .8f);
    private static final Color HINT = new Color(.62f, .68f, .78f, 1f);

    private QuestFieldStyle() {}

    /** Same font as comment text, with a small inner margin. */
    static TextField.TextFieldStyle comment(final Skin skin) {
        return dark(skin, 8, 6);
    }

    /** How far the box of a title editor reaches past the title's own place on each side, so its words stay where they were. */
    public static final float TITLE_OVERHANG = 4;

    /** A quest title being edited: same font and colour as the title, with some room around the words. */
    public static TextField.TextFieldStyle title(final Skin skin) {
        return dark(skin, 4 + TITLE_OVERHANG, 4);
    }

    private static TextField.TextFieldStyle dark(final Skin skin, final float side, final float edge) {
        final TextField.TextFieldStyle style = new TextField.TextFieldStyle(skin.get(TextField.TextFieldStyle.class));
        final Label.LabelStyle label = skin.optional("default", Label.LabelStyle.class);
        if (label != null) {
            style.font = label.font;
        }
        style.fontColor = label == null || label.fontColor == null ? Color.WHITE : label.fontColor;
        style.focusedFontColor = Color.WHITE;
        style.disabledFontColor = style.fontColor;
        style.messageFont = null;
        style.messageFontColor = HINT;
        style.background = padded(plain(skin, FILL), side, edge);
        style.focusedBackground = style.disabledBackground = null;
        final Drawable cursor = plain(skin, Color.WHITE);
        if (cursor != null) {
            cursor.setMinWidth(1);
            style.cursor = cursor;
            style.selection = plain(skin, SELECTION);
        }
        return style;
    }

    private static Drawable plain(final Skin skin, final Color color) {
        return skin.has("white", TextureRegion.class) ? skin.newDrawable("white", color) : null;
    }

    private static Drawable padded(final Drawable drawable, final float side, final float edge) {
        if (drawable != null) {
            drawable.setLeftWidth(side);
            drawable.setRightWidth(side);
            drawable.setTopHeight(edge);
            drawable.setBottomHeight(edge);
        }
        return drawable;
    }
}
