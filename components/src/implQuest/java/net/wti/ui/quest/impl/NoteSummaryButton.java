package net.wti.ui.quest.impl;

import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.utils.Align;

/** Plain note text can use ordinary Tab and keyboard activation without button chrome. */
final class NoteSummaryButton extends TextButton {
    NoteSummaryButton(String text, Skin skin) {
        super(text, style(skin));
        getLabel().setWrap(true);
        getLabel().setAlignment(Align.left);
        pad(0);
    }

    private static TextButtonStyle style(Skin skin) {
        final Label.LabelStyle label=skin.get(Label.LabelStyle.class);
        final TextButtonStyle result=new TextButtonStyle(skin.get(TextButtonStyle.class));
        result.up=result.down=result.over=result.checked=result.disabled=null;
        result.font=label.font;
        result.fontColor=label.fontColor;
        return result;
    }
}
