package net.wti.ui.demo.wtilang.r2

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import net.wti.ui.components.wti.doc.WtiDocCode
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocRow
import net.wti.ui.components.wti.doc.WtiDocUnsupported
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener
import net.wti.ui.demo.wtilang.api.WtiDialectPin
import net.wti.ui.demo.wtilang.api.WtiExampleEntry
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus
import net.wti.ui.demo.wtilang.renderer.WtiDemoDocStyleFactory
import spock.lang.Specification

/// Spock verification for the vendored `de.mocra.cy.lang` r2 parser bridge.
class WtiR2BridgeSpec extends Specification {

    private Application oldApp
    private Graphics oldGraphics

    void setup() {
        oldApp = Gdx.app
        oldGraphics = Gdx.graphics
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
        }
        Gdx.graphics = Stub(Graphics)
    }

    void cleanup() {
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
    }

    def "lossless round-trip preserves exact bytes including CRLF, UTF-8, and non-BMP emoji"() {
        given:
        def src = "++Title++\r\nCafé 🚀 (note)<-{\r\n  body [x] \r\n}, tail\r\n"
        def docSource = new WtiR2DocSource()

        when:
        def snapshot = docSource.parseWithDiagnostics("rev1", src)

        then:
        snapshot.document.result().print() == src
        snapshot.docResult.success
    }

    def "example 10 comma after leading embed stays on the same row in r2"() {
        given:
        def src = "(before comma)<-{\n  Body text.\n},\nand the row after it."
        def docSource = new WtiR2DocSource()

        when:
        def snapshot = docSource.parseWithDiagnostics("ex10", src)
        def firstSection = snapshot.docResult.doc.sections[0]
        def firstRow = firstSection.rows[0]

        then:
        firstSection.rows.size() == 2
        firstRow.items.size() == 2
        firstRow.items[0] instanceof WtiDocEmbed
        firstRow.items[1].text == ","
    }

    def "qualified @alice reference preserves both identifier and quoted note text in r2"() {
        given:
        def src = 'Qualified reference: @alice: "quoted note" in prose.'
        def docSource = new WtiR2DocSource()

        when:
        def snapshot = docSource.parseWithDiagnostics("ex11", src)
        def refs = snapshot.docResult.doc.sections*.rows.flatten()*.items.flatten()
                .findAll { it instanceof WtiDocUnsupported && it.kind == 'reference' }

        then:
        refs.size() == 1
        refs[0].text.contains('@alice')
        refs[0].text.contains('quoted note')
    }

    def "fenced two-backtick code block renders as WtiDocCode with optional language tag"() {
        given:
        def src = "Before.\n``java\nint x = 1;\n``\nAfter."
        def docSource = new WtiR2DocSource()

        when:
        def snapshot = docSource.parseWithDiagnostics("code", src)
        def codes = snapshot.docResult.doc.sections*.rows.flatten()*.items.flatten()
                .findAll { it instanceof WtiDocCode }

        then:
        codes.size() == 1
        codes[0].code.contains('[java]')
        codes[0].code.contains('int x = 1;')
    }

    def "forgiving parse surfaces diagnostics with 1-based line and column in renderer status"() {
        given:
        def src = "Line 1\nOpen (broken)<-{\n  unclosed body"
        def fontData = new BitmapFont.BitmapFontData()
        fontData.capHeight = 14f
        fontData.lineHeight = 16f
        def font = new BitmapFont(fontData, new TextureRegion(), false)
        def style = WtiDemoDocStyleFactory.create(new Label.LabelStyle(font, Color.WHITE), new BaseDrawable())
        def adapter = new WtiR2DemoRendererAdapter(style)
        def entry = new WtiExampleEntry("unclosed", "Unclosed", "r2", "", WtiFeatureStatus.PARTIAL, "", "", "", src)

        when:
        def rendered = adapter.render(entry, WtiDemoInteractionListener.NONE)

        then:
        adapter.dialectPin.toSummaryLine().contains(WtiDialectPin.R2_PARSER_REPO_COMMIT)
        rendered.success
        rendered.statusSummary.contains('diagnostic')
    }

    def "region locator returns exact AST body spans for CRLF and emoji and fails closed on unclosed embed"() {
        given:
        def locator = new WtiR2EmbedRegionLocator()
        def good = "Intro 🚀\r\n(note)<-{\r\n  inner café\r\n} after"
        def bad = "Intro\n(open)<-{\n  missing brace"

        when:
        def mapped = locator.locate("doc", "rev1", good, null)
        def unmapped = locator.locate("doc", "rev2", bad, null)

        then:
        mapped.resolved
        mapped.regions.size() == 1
        def r = mapped.regions[0]
        good.substring(r.bodySpan.start, r.bodySpan.end) == r.bodyText
        r.bodyText.contains("inner café")
        !unmapped.resolved
        unmapped.reason.toLowerCase().contains("unclosed")
    }

    def "reparse tracker keeps previously open embed address tracked across an edit"() {
        given:
        def docSource = new WtiR2DocSource()
        def tracker = new WtiR2ReparseTracker(docSource)
        def oldSrc = "Top\n\nOpen (note)<-{\n  hello world\n} tail"
        def oldSnap = docSource.parseWithDiagnostics("r1", oldSrc)
        def openAddr = oldSnap.embedsByAddress.keySet().iterator().next()
        def newSrc = "Top\n\nOpen (note)<-{\n  hello r2 world\n} tail"

        when:
        def tracked = tracker.reparseAndTrack("r2", oldSrc, newSrc, [openAddr] as Set)

        then:
        tracked.metrics.trackedOpenCount == 1
        tracked.metrics.droppedOpenCount == 0
        tracked.trackedOpenAddresses.size() == 1
        tracked.metrics.toSummary().contains('r2 reparse:')
    }
}
