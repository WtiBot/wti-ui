package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.Texture
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxStyle
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import net.wti.ui.demo.wtilang.renderer.WtiDemoDocStyleFactory
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme
import spock.lang.Specification
import spock.lang.Unroll

class WtiLiveEditorAppearanceSpec extends Specification {
    @Unroll
    def "dark appearance is a startup opt-in (#value)"() {
        expect:
        WtiDemoShellTheme.isDarkPreference(value) == dark

        where:
        value          | dark
        null           | false
        ''             | false
        'light'        | false
        'not-a-theme'  | false
        'dark'         | true
        ' DARK '       | true
    }

    def "dark editor ink stays readable on semantic surfaces and the light baseline is unchanged"() {
        given:
        def darkShell = shell(true)
        def dark = new WtiLiveEditorTheme(darkShell)
        def light = new WtiLiveEditorTheme(shell(false))
        def paper = tint(dark.paperBg)
        def section = tint(dark.sectionBodyBg)
        def popupSelection = tint(dark.popupRowSelectedBg)

        expect:
        contrast(dark.textInk, paper) >= 7
        contrast(dark.linkInk, tint(dark.chipBg)) >= 4.5
        contrast(dark.externalLinkInk, section) >= 4.5
        contrast(dark.codeInk, tint(dark.codePillBg)) >= 4.5
        contrast(dark.citationQuoteInk, tint(dark.citationQuoteBg)) >= 4.5
        contrast(dark.uiStyle.fontColor, popupSelection) >= 4.5
        contrast(dark.mutedStyle.fontColor, popupSelection) >= 4.5
        contrast(dark.darkMutedStyle.fontColor, tint(dark.contextMenuHoverBg)) >= 4.5
        contrast(dark.darkStatusStyle.fontColor, tint(dark.toolbarBg)) >= 4.5
        contrast(dark.makeSectionTitleStyle().fontColor, tint(dark.sectionHeaderBg)) >= 4.5
        contrast(tint(dark.borderFocused), section) >= 3
        contrast(tint(dark.caretDrawable), paper) >= 3
        contrast(dark.textInk, composite(tint(dark.selectionDrawable), section)) >= 4.5
        contrast(darkShell.docStyle.text.fontColor, paper) >= 7
        contrast(darkShell.docStyle.trigger.fontColor, paper) >= 4.5

        light.textInk == new Color(0.11f, 0.13f, 0.18f, 1f)
        light.linkInk == new Color(0.09f, 0.35f, 0.72f, 1f)
        light.makeSectionTitleStyle().fontColor == new Color(0.14f, 0.22f, 0.36f, 1f)
    }

    private WtiDemoShellTheme shell(boolean dark) {
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        def style = new LabelStyle(font, Color.WHITE)
        def texture = new Texture() {
            @Override
            int getWidth() { 16 }

            @Override
            int getHeight() { 16 }
        }
        def white = new TextureRegionDrawable(new TextureRegion(texture))
        def paper = white.tint(dark ? new Color(0x171F2DFF) : new Color(0.97f, 0.96f, 0.94f, 1f))
        def docStyle = WtiDemoDocStyleFactory.create(style, font, white, 1.5f, dark)
        new WtiDemoShellTheme(style, style, style, style, style, style, style, style, style,
                new SelectBoxStyle(), new ScrollPaneStyle(), new TextButtonStyle(),
                new TextFieldStyle(), white, white, paper, white, white, docStyle, [], dark)
    }

    private static Color tint(def drawable) {
        (drawable as SpriteDrawable).sprite.color
    }

    private static Color composite(Color foreground, Color background) {
        float alpha = foreground.a
        new Color(
                (float) (foreground.r * alpha + background.r * (1 - alpha)),
                (float) (foreground.g * alpha + background.g * (1 - alpha)),
                (float) (foreground.b * alpha + background.b * (1 - alpha)), 1f)
    }

    private static double contrast(Color a, Color b) {
        def first = luminance(a)
        def second = luminance(b)
        (Math.max(first, second) + 0.05d) / (Math.min(first, second) + 0.05d)
    }

    private static double luminance(Color c) {
        0.2126d * linear(c.r) + 0.7152d * linear(c.g) + 0.0722d * linear(c.b)
    }

    private static double linear(float c) {
        c <= 0.04045d ? c / 12.92d : Math.pow((c + 0.055d) / 1.055d, 2.4d)
    }
}
