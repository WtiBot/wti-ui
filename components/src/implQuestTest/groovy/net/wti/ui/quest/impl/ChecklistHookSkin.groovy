package net.wti.ui.quest.impl

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable

/** Supply headless styles without creating textures or depending on private skin keys. */
class ChecklistHookSkin extends Skin {
    ChecklistHookSkin() {
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        font.data.lineHeight = 18f
        font.data.capHeight = 14f
        font.data.down = -18f
        font.data.spaceXadvance = 8f
        (32..126).each { code ->
            def glyph = new BitmapFont.Glyph()
            glyph.id = code
            glyph.xadvance = 8
            glyph.width = 8
            glyph.height = 14
            font.data.setGlyph(code, glyph)
        }
        add('default', new Label.LabelStyle(font, Color.WHITE))
        add('default', new TextButton.TextButtonStyle(null, null, null, font))
        add('default', new CheckBox.CheckBoxStyle(null, null, font, Color.WHITE))
        add('default', new TextField.TextFieldStyle(font, Color.WHITE, null, null, null))
        add('default', new ScrollPane.ScrollPaneStyle())
        add('default', new TextTooltip.TextTooltipStyle(get(Label.LabelStyle), null))
        add('default', new TextureRegionDrawable(new TextureRegion()))
    }

    @Override
    public <T> T optional(String name, Class<T> type) {
        T value = super.optional(name, type)
        if (value == null && (type == TextTooltip.TextTooltipStyle || type == TextureRegionDrawable)) {
            return super.optional('default', type)
        }
        return value
    }
}
