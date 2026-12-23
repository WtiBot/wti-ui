package net.wti.ui.components.wti.legacy

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.view.WtiDocPage
import net.wti.ui.components.wti.view.WtiDocStyle
import spock.lang.Specification

class WtiJumpSpec extends Specification {
    private final oldApp = Gdx.app
    private final oldGraphics = Gdx.graphics

    void setup() {
        Gdx.app = Stub(Application) { getType() >> Application.ApplicationType.HeadlessDesktop }
        Gdx.graphics = Stub(Graphics)
    }

    void cleanup() {
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
    }

    def "opened below jumps to the top of the rule with a #height pixel viewport"() {
        given:
        def data = new BitmapFont.BitmapFontData()
        data.capHeight = 14
        data.lineHeight = 16
        def font = new BitmapFont(data, new TextureRegion(), false)
        def style = new WtiDocStyle(new Label.LabelStyle(font, Color.WHITE))
        def page = new WtiDocPage(style, null)
        def pane = new ScrollPane(page, new ScrollPane.ScrollPaneStyle())
        pane.setScrollingDisabled(true, false)
        pane.setSize(320, height)
        def raw = 'Before\n' * 30 + 'Inside (Open)->{ First\nSecond }\n\n' + 'After\n' * 30
        def parsed = new WtiLegacyDocSource().parse('r1', raw)
        assert parsed.success
        def embed = parsed.doc.sections*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed }
        page.show(parsed, raw)
        page.toggle(embed.address)
        pane.validate()
        page.validate()
        def rule = page.children.find { it.name == 'Close' }
        def expected = page.height - rule.y - rule.height
        assert expected > 0 && expected < pane.maxY

        when:
        page.jumpTo(embed.address)

        then:
        Math.abs(pane.getScrollY() - expected) <= 1

        where:
        height << [100, 240]
    }
}
