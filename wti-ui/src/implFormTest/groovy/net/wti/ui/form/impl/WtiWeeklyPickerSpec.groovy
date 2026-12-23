package net.wti.ui.form.impl

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import net.wti.ui.gdx.theme.GdxTheme
import spock.lang.Specification

class WtiWeeklyPickerSpec extends Specification {
    def originalApp = Gdx.app
    def originalInput = Gdx.input
    Skin skin = new Skin()
    GdxTheme theme

    def setup() {
        Gdx.app = Stub(Application) { getType() >> Application.ApplicationType.HeadlessDesktop }
        Gdx.input = Stub(Input)
        def data = new BitmapFont.BitmapFontData(lineHeight: 18, capHeight: 14, spaceXadvance: 8)
        (32..126).each { code ->
            data.setGlyph(code, new BitmapFont.Glyph(id: code, xadvance: 8, width: 8, height: 14))
        }
        def font = new BitmapFont(data, new TextureRegion(), false) {
            @Override protected void load(BitmapFont.BitmapFontData ignored) {}
        }
        def background = new BaseDrawable()
        def list = new com.badlogic.gdx.scenes.scene2d.ui.List.ListStyle(font, Color.WHITE, Color.WHITE, background)
        skin.add('default-font', font)
        skin.add('default', new Label.LabelStyle(font, Color.WHITE))
        skin.add('default', new TextButton.TextButtonStyle(background, null, null, font))
        skin.add('default', new TextField.TextFieldStyle(font, Color.WHITE, background, null, background))
        skin.add('default', new SelectBox.SelectBoxStyle(font, Color.WHITE, background, new ScrollPane.ScrollPaneStyle(), list))
        theme = Stub(GdxTheme) { getSkin() >> skin }
    }

    def cleanup() {
        skin.dispose()
        Gdx.app = originalApp
        Gdx.input = originalInput
    }

    def "the embedded picker applies one fortnight draft and Cancel restores the accepted fields"() {
        given:
        def written = []
        def monday = new FormDate(2027, 1, 4)
        def picker = new WtiWeeklyPicker(theme, 1, 17, monday, 420, 'UTC',
                { int weeks, int days, FormDate anchor, int time, String zone ->
                    written << [weeks, days, anchor, time, zone]
                    null
                }, false)

        when:
        picker.intervalEditor.text = '2'
        picker.timeEditor.text = '07:45'
        picker.zoneEditor.text = 'America/Regina'

        then:
        written.empty
        picker.commit()
        picker.commit()
        written == [[2, 17, monday, 465, 'America/Regina']]

        when:
        picker.intervalEditor.text = '0'
        def accepted = picker.commit()
        picker.cancel()

        then:
        !accepted
        picker.intervalEditor.text == '2'
        picker.timeEditor.text == '07:45'
        written.size() == 1
    }

    def "the host can reject an invalid Monday without replacing the last accepted draft"() {
        given:
        def calls = []
        def monday = new FormDate(2027, 1, 4)
        def picker = new WtiWeeklyPicker(theme, 2, 31, monday, 480, 'UTC',
                { int weeks, int mask, FormDate day, int minute, String zone ->
                    calls << day
                    'Choose a Monday'
                })

        when:
        picker.mondayEditor.text = '2027-01-05'

        then:
        !picker.commit()
        calls == [new FormDate(2027, 1, 5)]
        picker.errorMessage.text.toString() == 'Choose a Monday'

        when:
        picker.cancel()

        then:
        picker.mondayEditor.text == '2027-01-04'
        picker.commit()
        calls.size() == 1
    }
}
