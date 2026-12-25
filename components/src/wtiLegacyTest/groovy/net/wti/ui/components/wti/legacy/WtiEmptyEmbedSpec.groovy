package net.wti.ui.components.wti.legacy

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.view.WtiDocListener
import net.wti.ui.components.wti.view.WtiDocPage
import net.wti.ui.components.wti.view.WtiDocStyle
import spock.lang.Specification

/// X.3 through the real legacy projection and page. Only Scene2D actor state is inspected.
class WtiEmptyEmbedSpec extends Specification {
    private final oldApp = Gdx.app
    private final oldGraphics = Gdx.graphics
    private final listener = Mock(WtiDocListener)
    private WtiDocStyle style
    private WtiDocPage page

    void setup() {
        Gdx.app = Stub(Application) { getType() >> Application.ApplicationType.HeadlessDesktop }
        Gdx.graphics = Stub(Graphics)
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        style = new WtiDocStyle(new Label.LabelStyle(font, Color.WHITE))
        page = new WtiDocPage(style, listener)
    }

    void cleanup() {
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
    }

    def "empty #opener keeps its label and a quiet marker without opening"() {
        given:
        def raw = "Read ${opener}{\n}\n"
        def parsed = new WtiLegacyDocSource().parse('r1', raw)
        assert parsed.success
        def embed = parsed.doc.sections*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed }
        assert embed.body.empty

        when:
        page.show(parsed, raw)

        then:
        labels(page)*.text*.toString().containsAll(['Sample', '(empty)'])
        labels(page).find { it.text.toString() == '(empty)' }.style.is(style.marker)
        !labels(page).any { it.listeners.any { it instanceof ClickListener } }

        when: 'an older snapshot had it open'
        page.viewState.open(embed.address)
        page.rebuild()

        then:
        page.viewState.snapshot().empty
        labels(page)*.text*.toString().count('(empty)') == 1
        !page.findActor('Close')
        0 * listener._

        where:
        opener << ['(Sample)<-', '(Sample)->', '[Sample]<-', '[Sample]->']
    }

    def "a nonempty #opener still activates exactly once"() {
        given:
        def raw = "Read ${opener}{ content }\n"
        page.show(new WtiLegacyDocSource().parse('r1', raw), raw)
        def label = labels(page).find { it.text.toString() == 'Sample' }
        def clicks = label.listeners.findAll { it instanceof ClickListener }
        assert clicks.size() == 1

        when:
        clicks.first().clicked(new InputEvent(target: label, listenerActor: label), 0, 0)

        then:
        page.viewState.snapshot().size() == (inline ? 1 : 0)
        (inline ? 0 : 1) * listener.separateEmbedOpened({ it.label == 'Sample' })
        0 * listener._

        where:
        opener       | inline
        '(Sample)<-' | true
        '(Sample)->' | true
        '[Sample]<-' | false
        '[Sample]->' | false
    }

    private static List<Label> labels(Group group) {
        group.children.collectMany { child ->
            child instanceof Group ? labels(child) : child instanceof Label ? [child] : []
        }
    }

    def "a restored empty child does not give its innermost parent close rules"() {
        given:
        def raw = 'Outer (Parent)<-{ inner (Sample)<-{\n}\n}\n'
        def parsed = new WtiLegacyDocSource().parse('r1', raw)
        assert parsed.success
        def parent = parsed.doc.sections*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed }
        def child = parent.body*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed }
        assert child.body.empty
        page.show(parsed, raw)

        when:
        page.viewState.restore('r1', [parent.address, child.address])
        page.rebuild()

        then:
        page.viewState.snapshot() == [parent.address]
        labels(page)*.text*.toString().containsAll(['Parent', 'Sample', '(empty)'])
        !page.findActor('Close')
    }

    def "a nested open child gets close rules directly around its own body, not above its parent's sibling rows"() {
        given:
        def raw = 'Outer (Parent)<-{ Sibling row.\n\nOpen (Child)<-{ Added child body } }\n'
        def parsed = new WtiLegacyDocSource().parse('r1', raw)
        assert parsed.success
        def parent = parsed.doc.sections*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed }
        def child = parent.body*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed }
        page.show(parsed, raw)

        when: 'opening only the first-level small embed adds no close rules'
        def parentLabel = labels(page).find { it.text.toString() == 'Parent' }
        parentLabel.listeners.find { it instanceof ClickListener }.clicked(
            new InputEvent(target: parentLabel, listenerActor: parentLabel), 0, 0)

        then:
        page.viewState.snapshot() == [parent.address]
        page.children.count { it.name == 'Close' } == 0

        when: 'opening the nested child surrounds only the added child body with close rules'
        def childLabel = labels(page).find { it.text.toString() == 'Child' }
        childLabel.listeners.find { it instanceof ClickListener }.clicked(
            new InputEvent(target: childLabel, listenerActor: childLabel), 0, 0)
        def kids = page.children.toList()
        def closeRules = kids.findAll { it.name == 'Close' }
        def siblingIdx = kids.findIndexOf { it instanceof Group && labels(it as Group)*.text*.toString().contains('Sibling') }
        def openChildIdx = kids.findIndexOf { it instanceof Group && labels(it as Group)*.text*.toString().contains('Child') }
        def topCloseIdx = kids.indexOf(closeRules[0])
        def childBodyIdx = kids.findIndexOf { it instanceof Group && labels(it as Group)*.text*.toString().contains('Added') }
        def bottomCloseIdx = kids.indexOf(closeRules[1])

        then:
        page.viewState.snapshot() == [parent.address, child.address]
        closeRules.size() == 2
        closeRules.every { it.embedAddress == child.address }
        closeRules[0].isTop()
        !closeRules[1].isTop()
        siblingIdx >= 0
        siblingIdx < openChildIdx
        openChildIdx + 1 == topCloseIdx
        topCloseIdx < childBodyIdx
        childBodyIdx < bottomCloseIdx

        when: 'clicking the top close rule closes only the child and leaves parent open'
        closeRules[0].listeners.find { it instanceof ClickListener }.clicked(
            new InputEvent(target: closeRules[0], listenerActor: closeRules[0]), 0, 0)

        then:
        page.viewState.snapshot() == [parent.address]
        page.children.count { it.name == 'Close' } == 0

        when: 'reopening child and clicking parent label cascades closing both'
        def childAgain = labels(page).find { it.text.toString() == 'Child' }
        childAgain.listeners.find { it instanceof ClickListener }.clicked(
            new InputEvent(target: childAgain, listenerActor: childAgain), 0, 0)
        assert page.children.count { it.name == 'Close' } == 2
        def parentAgain = labels(page).find { it.text.toString() == 'Parent' }
        parentAgain.listeners.find { it instanceof ClickListener }.clicked(
            new InputEvent(target: parentAgain, listenerActor: parentAgain), 0, 0)

        then:
        page.viewState.snapshot().empty
        page.children.count { it.name == 'Close' } == 0
    }
}
