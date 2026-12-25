package net.wti.ui.demo.wtilang.renderer

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import net.wti.ui.components.wti.doc.WtiDoc
import net.wti.ui.components.wti.doc.WtiDocCode
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocFormat
import net.wti.ui.components.wti.doc.WtiDocLink
import net.wti.ui.components.wti.doc.WtiDocPiece
import net.wti.ui.components.wti.doc.WtiDocResult
import net.wti.ui.components.wti.doc.WtiDocSource
import net.wti.ui.components.wti.view.WtiDocPage
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener
import net.wti.ui.demo.wtilang.api.WtiDialectPin
import net.wti.ui.demo.wtilang.api.WtiExampleEntry
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus
import spock.lang.Specification

/// Exercises the real {@link net.wti.ui.components.wti.legacy.WtiLegacyDocSource} and real
/// {@link WtiDocPage} through {@link WtiLegacyDemoRendererAdapter} in a headless Scene2D setup.
class WtiLegacyDemoRendererAdapterSpec extends Specification {

    private final oldApp = Gdx.app
    private final oldGraphics = Gdx.graphics
    private final WtiDemoInteractionListener listener = Mock(WtiDemoInteractionListener)
    private Label.LabelStyle baseText
    private Drawable rule
    private WtiDocStyle style
    private WtiLegacyDemoRendererAdapter adapter

    void setup() {
        Gdx.app = Stub(Application) { getType() >> Application.ApplicationType.HeadlessDesktop }
        Gdx.graphics = Stub(Graphics)
        def data = new BitmapFont.BitmapFontData()
        data.capHeight = 14
        data.lineHeight = 16
        def font = new BitmapFont(data, new TextureRegion(), false)
        baseText = new Label.LabelStyle(font, Color.WHITE)
        rule = Stub(Drawable)
        style = WtiDemoDocStyleFactory.create(baseText, rule)
        adapter = new WtiLegacyDemoRendererAdapter(style)
    }

    void cleanup() {
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
    }

    def "style factory produces distinct light-paper styles without mutating baseText"() {
        expect:
        baseText.fontColor == Color.WHITE
        style.rule.is(rule)
        !style.text.is(baseText)
        style.text.fontColor != Color.WHITE
        style.bold.fontColor != style.text.fontColor
        style.italic.fontColor != style.text.fontColor
        style.boldItalic.fontColor != style.bold.fontColor
        style.code.fontColor != style.text.fontColor
        style.link.fontColor != style.text.fontColor
        style.triggerOpen.fontColor != style.trigger.fontColor
        style.marker.fontColor != style.text.fontColor
        adapter.dialectPin.wtiUiCommit == WtiDialectPin.WTI_UI_COMMIT
        adapter.dialectPin.grammarSha256 == WtiDialectPin.GRAMMAR_SHA256
    }

    def "formatting renders expected AST flags, Label styles, underlines, and scales"() {
        given:
        def raw = 'Text *bold* _italic_ ~underline~ +bigger+ -smaller- `code`\n'

        when:
        def rendered = adapter.render(entry('fmt', raw), listener)

        then:
        rendered.success
        rendered.actor instanceof WtiDocPage
        rendered.failure == null
        rendered.unsupportedNodes.empty
        rendered.statusSummary == 'Parsed cleanly (wti-legacy).'
        0 * listener._

        and: 'AST pieces carry the expected format flags and code node'
        def items = rendered.document.sections*.rows.flatten()*.items.flatten()
        def piece = { String word -> items.find { it instanceof WtiDocPiece && it.text.contains(word) } as WtiDocPiece }
        WtiDocFormat.has(piece('bold').format, WtiDocFormat.BOLD)
        WtiDocFormat.has(piece('italic').format, WtiDocFormat.ITALIC)
        WtiDocFormat.has(piece('underline').format, WtiDocFormat.UNDERLINE)
        WtiDocFormat.has(piece('bigger').format, WtiDocFormat.BIGGER)
        WtiDocFormat.has(piece('smaller').format, WtiDocFormat.SMALLER)
        items.any { it instanceof WtiDocCode && it.code == 'code' }

        and: 'rendered Labels reflect the configured styles, underline, and scales'
        def allLabels = labels(rendered.actor as Group)
        def labelFor = { String word -> allLabels.find { it.text.toString() == word } }
        labelFor('bold').style.is(style.bold)
        labelFor('italic').style.is(style.italic)
        labelFor('code').style.is(style.code)
        labelFor('underline') != null
        isUnderlined(labelFor('underline'))
        Math.abs(labelFor('bigger').fontScaleX - style.biggerScale) < 0.001f
        Math.abs(labelFor('smaller').fontScaleX - style.smallerScale) < 0.001f
    }

    def "nested inline small embeds promote close rules and cascade close with view-state callbacks"() {
        given:
        def raw = 'Open (outer)<-{ inner (child)<-{ x } }\n'
        def rendered = adapter.render(entry('nested-small', raw), listener)
        def page = rendered.actor as WtiDocPage
        def outer = firstEmbed(rendered.document)
        def child = firstEmbedIn(outer)

        when: 'expanding outer via its rendered label'
        clickLabel(page, 'outer')

        then:
        rendered.openEmbedAddresses == [outer.address]
        page.children.count { it.name == 'Close' } == 0
        1 * listener.onViewStateChanged([outer.address])

        when: 'expanding child inside outer promotes close rules onto outer'
        clickLabel(page, 'child')

        then:
        rendered.openEmbedAddresses == [outer.address, child.address]
        page.children.count { it.name == 'Close' } == 2
        1 * listener.onViewStateChanged([outer.address, child.address])

        when: 'closing outer from its top close rule cascades to child'
        def closeRule = page.children.find { it.name == 'Close' }
        closeRule.listeners.find { it instanceof ClickListener }.clicked(
                new InputEvent(target: closeRule, listenerActor: closeRule), 0, 0)

        then:
        rendered.openEmbedAddresses.empty
        page.children.count { it.name == 'Close' } == 0
        1 * listener.onViewStateChanged([])
        0 * listener._
    }

    def "large inline embed shows opened-below marker, close rules, and jumpTo scrolls near rule"() {
        given:
        def raw = 'Before\n' * 30 + 'Inside (large)->{ First\nSecond }\n\n' + 'After\n' * 30
        def rendered = adapter.render(entry('nested-large', raw), listener)
        def page = rendered.actor as WtiDocPage
        def pane = new ScrollPane(page, new ScrollPane.ScrollPaneStyle())
        pane.setScrollingDisabled(true, false)
        pane.setSize(320, 120)
        def large = firstEmbed(rendered.document)

        when:
        def isOpen = rendered.toggleEmbed(large.address)
        pane.validate()
        page.validate()

        then:
        isOpen
        rendered.openEmbedAddresses == [large.address]
        1 * listener.onViewStateChanged([large.address])
        labels(page)*.text*.toString().containsAll(['(opened', 'below)'])
        page.children.count { it.name == 'Close' } == 2

        when:
        def ruleActor = page.children.find { it.name == 'Close' }
        def expected = page.height - ruleActor.y - ruleActor.height
        assert expected > 0 && expected < pane.maxY
        rendered.jumpTo(large.address)

        then:
        Math.abs(pane.getScrollY() - expected) <= 1
    }

    def "empty inline embed displays (empty) marker and toggleEmbed leaves it closed"() {
        given:
        def raw = 'Read (empty)<-{}\n'
        def rendered = adapter.render(entry('empty-inline', raw), listener)
        def page = rendered.actor as WtiDocPage
        def emptyEmbed = firstEmbed(rendered.document)
        assert emptyEmbed.body.empty

        when:
        def isOpen = rendered.toggleEmbed(emptyEmbed.address)

        then:
        !isOpen
        rendered.openEmbedAddresses.empty
        labels(page)*.text*.toString().containsAll(['empty', '(empty)'])
        !page.findActor('Close')
        0 * listener._
    }

    def "separate embeds and links forward exact objects to WtiDemoInteractionListener"() {
        given:
        def raw = 'Read [page]->{ large body }, [peek]<-{ small body }, and [go](target).\n'
        def rendered = adapter.render(entry('interactions', raw), listener)
        def page = rendered.actor as WtiDocPage
        def items = rendered.document.sections*.rows.flatten()*.items.flatten()
        def expectedPage = items.find { it instanceof WtiDocEmbed && it.label == 'page' } as WtiDocEmbed
        def expectedPeek = items.find { it instanceof WtiDocEmbed && it.label == 'peek' } as WtiDocEmbed
        def expectedLink = items.find { it instanceof WtiDocLink && it.label == 'go' } as WtiDocLink

        when:
        clickLabel(page, 'page')
        clickLabel(page, 'peek')
        clickLabel(page, 'go')

        then:
        1 * listener.onSeparateEmbedOpened({ WtiDocEmbed e -> e.is(expectedPage) })
        1 * listener.onSeparateEmbedOpened({ WtiDocEmbed e -> e.is(expectedPeek) })
        1 * listener.onLinkOpened({ WtiDocLink l -> l.is(expectedLink) && l.target == 'target' })
        rendered.openEmbedAddresses.empty
        0 * listener._

        when: 'toggleEmbed is called with a separate-embed or unknown address'
        def sepResult = rendered.toggleEmbed(expectedPage.address)
        def unknownResult = rendered.toggleEmbed('0.missing')

        then:
        !sepResult
        !unknownResult
        rendered.openEmbedAddresses.empty
        0 * listener._
    }

    def "unsupported nodes including nested ones inside embed bodies are collected in order"() {
        given:
        def raw = '/center/\nSee @ref and "quote" and (wrap)<-{ nested @inner here }.\n'

        when:
        def rendered = adapter.render(entry('unsupported', raw), listener)

        then:
        rendered.success
        rendered.unsupportedNodes*.kind == ['command', 'reference', 'quote', 'reference']
        rendered.unsupportedNodes.find { it.text == '@inner' } != null
        rendered.statusSummary == 'Parsed (wti-legacy) with 4 unsupported/marker node(s): command, reference, quote.'
    }

    def "collapseAll closes multiple open embeds across nested levels and notifies once"() {
        given:
        def raw = 'First (outer)<-{ (child)<-{ leaf } }\nSecond (other)<-{ note }\n'
        def rendered = adapter.render(entry('collapse', raw), listener)
        def embeds = rendered.document.sections*.rows.flatten()*.items.flatten().findAll { it instanceof WtiDocEmbed } as List<WtiDocEmbed>
        def outer = embeds[0]
        def child = firstEmbedIn(outer)
        def other = embeds[1]
        rendered.toggleEmbed(outer.address)
        rendered.toggleEmbed(child.address)
        rendered.toggleEmbed(other.address)
        assert rendered.openEmbedAddresses == [outer.address, child.address, other.address]

        when:
        rendered.collapseAll()

        then:
        rendered.openEmbedAddresses.empty
        1 * listener.onViewStateChanged([])

        when: 'collapsing again when nothing is open'
        rendered.collapseAll()

        then:
        0 * listener.onViewStateChanged(_)
    }

    def "malformed input fails honestly and displays raw source verbatim"() {
        given:
        def raw = 'hello\n}\n'

        when:
        def rendered = adapter.render(entry('bad', raw), listener)

        then:
        !rendered.success
        rendered.document == null
        rendered.failure != null
        rendered.failure.line > 0
        rendered.unsupportedNodes.empty
        rendered.statusSummary.startsWith("Parse failed (line ${rendered.failure.line}")
        rendered.statusSummary.endsWith('showing raw source verbatim.')
        labels(rendered.actor as Group)*.text*.toString().any { it.contains('hello') && it.contains('}') }
        0 * listener._
    }

    def "null and blank source inputs render cleanly without throwing"() {
        when:
        def rendered = adapter.render(entry('blank-' + id, raw), listener)

        then:
        rendered.success
        rendered.document != null
        rendered.failure == null
        rendered.openEmbedAddresses.empty
        rendered.statusSummary == 'Parsed cleanly (wti-legacy).'

        where:
        id      | raw
        'null'  | null
        'empty' | ''
        'ws'    | '   \n\n  '
    }

    def "adapter passes source text verbatim and deterministic revision to injected WtiDocSource"() {
        given:
        def captured = []
        def exactRaw = 'Line 1  \r\nLine 2\r\n'
        WtiDocSource stubSource = { String rev, String text ->
            captured << [rev: rev, text: text]
            return WtiDocResult.of(WtiDoc.empty(rev))
        } as WtiDocSource
        def customAdapter = new WtiLegacyDemoRendererAdapter(stubSource, style)

        when:
        def first = customAdapter.render(entry('crlf', exactRaw), listener) as WtiLegacyRenderedDocument
        def second = customAdapter.render(entry('crlf', exactRaw), listener) as WtiLegacyRenderedDocument
        def changed = customAdapter.render(entry('crlf', 'Line 1\nLine 2\n'), listener) as WtiLegacyRenderedDocument

        then:
        captured[0].text == exactRaw
        first.revision.startsWith('crlf@')
        first.revision == second.revision
        first.revision != changed.revision
    }

    private static WtiExampleEntry entry(String id, String source) {
        return new WtiExampleEntry(
                id,
                'Title ' + id,
                'area',
                'WTI-UI-01',
                WtiFeatureStatus.WORKS,
                'expected',
                '',
                'spec',
                source)
    }

    private static WtiDocEmbed firstEmbed(WtiDoc doc) {
        return doc.sections*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed } as WtiDocEmbed
    }

    private static WtiDocEmbed firstEmbedIn(WtiDocEmbed embed) {
        return embed.body*.rows.flatten()*.items.flatten().find { it instanceof WtiDocEmbed } as WtiDocEmbed
    }

    private static List<Label> labels(Group group) {
        return group.children.collectMany { child ->
            child instanceof Group ? labels(child) : child instanceof Label ? [child] : []
        }
    }

    private static boolean isUnderlined(Label label) {
        def method = label.class.getDeclaredMethod('isUnderlined')
        method.accessible = true
        return method.invoke(label) as boolean
    }

    private static void clickLabel(Group root, String text) {
        def actor = labels(root).find { it.text.toString() == text }
        assert actor != null: "missing label '${text}'"
        def click = actor.listeners.find { it instanceof ClickListener } as ClickListener
        assert click != null: "label '${text}' has no ClickListener"
        click.clicked(new InputEvent(target: actor, listenerActor: actor), 0, 0)
    }
}
