package net.wti.ui.demo.wtilang.shell

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.List as GdxList
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.utils.Disposable
import net.wti.ui.components.wti.doc.WtiDoc
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocFailure
import net.wti.ui.components.wti.doc.WtiDocFormat
import net.wti.ui.components.wti.doc.WtiDocLink
import net.wti.ui.components.wti.doc.WtiDocPiece
import net.wti.ui.components.wti.doc.WtiDocRow
import net.wti.ui.components.wti.doc.WtiDocSection
import net.wti.ui.components.wti.doc.WtiDocUnsupported
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter
import net.wti.ui.demo.wtilang.api.WtiDialectPin
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog
import net.wti.ui.demo.wtilang.api.WtiExampleEntry
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument
import spock.lang.Specification
import spock.lang.Unroll

/// Headless Spock specification for {@link WtiDemoSplitShell} backed by a stub renderer
/// adapter and zero-GL bitmap font fixtures.
class WtiDemoSplitShellSpec extends Specification {

    private final Application oldApp = Gdx.app
    private final Graphics oldGraphics = Gdx.graphics

    void setup() {
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
        }
        Gdx.graphics = Stub(Graphics)
    }

    void cleanup() {
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
    }

    def "loads the first catalog entry and displays the pinned dialect summary"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def first = entry("alpha", "Alpha Note", WtiFeatureStatus.WORKS, "Hello world\nSecond line")
        def second = entry("beta", "Beta Note", WtiFeatureStatus.PARTIAL, "Other")
        def catalog = catalogOf(pin, [first, second])
        def renderer = stubRenderer(pin, [
                alpha: okRender("rev-1", [], "Clean parse"),
                beta : okRender("rev-2", [], "Clean parse")
        ])

        when:
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())

        then:
        shell.selectedExample.id == "alpha"
        shell.displayedSourceText == "Hello world\nSecond line"
        shell.sourceLabel.getText().toString() == "Hello world\nSecond line"
        shell.lineEndingSummary == "LF"
        shell.dialectPinText == pin.toSummaryLine()
        shell.warningBannerText == ""
        !shell.isOverlayOpen()
        shell.statusMessage.contains("Loaded 1/2: Alpha Note")
    }

    def "dropdown selection switches both panes and preserves exact CRLF and trailing spaces"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def crlfSource = "Line one  \r\nLine two   \r\n"
        def first = entry("one", "First", WtiFeatureStatus.WORKS, "simple")
        def second = entry("two", "CRLF Sample", WtiFeatureStatus.WORKS, crlfSource)
        def catalog = catalogOf(pin, [first, second])
        def renderer = stubRenderer(pin, [
                one: okRender("r1", [], "Clean parse"),
                two: okRender("r2", [], "Clean parse")
        ])
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())

        when:
        shell.selectBox.setSelected(second)

        then:
        shell.selectedExample.id == "two"
        shell.displayedSourceText == crlfSource
        shell.sourceLabel.getText().toString() == crlfSource
        shell.lineEndingSummary == "CRLF"
        shell.currentRender.document.revision == "r2"
    }

    def "previous and next navigation wrap cleanly across catalog boundaries"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def first = entry("a", "A", WtiFeatureStatus.WORKS, "a")
        def second = entry("b", "B", WtiFeatureStatus.WORKS, "b")
        def catalog = catalogOf(pin, [first, second])
        def renderer = stubRenderer(pin, [
                a: okRender("ra", [], "Clean"),
                b: okRender("rb", [], "Clean")
        ])
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())

        when: "stepping backwards from the first item"
        shell.selectPrevious()

        then:
        shell.selectedExample.id == "b"

        when: "stepping forwards from the last item"
        shell.selectNext()

        then:
        shell.selectedExample.id == "a"
    }

    def "collapseAll delegates to the active render and clears the open inline count"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def first = entry("inline", "Inline Embed", WtiFeatureStatus.WORKS, "(Open)<-{ body }")
        def catalog = catalogOf(pin, [first])
        def open = ["0.0"]
        def collapseCalls = 0
        def render = Stub(WtiRenderedDocument) {
            getActor() >> new Actor()
            isSuccess() >> true
            getDocument() >> WtiDoc.empty("r-inline")
            getUnsupportedNodes() >> []
            getOpenEmbedAddresses() >> { new ArrayList<String>(open) }
            collapseAll() >> {
                collapseCalls++
                open.clear()
            }
            getStatusSummary() >> "Clean parse"
        }
        def renderer = stubRenderer(pin, [inline: render])
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())

        when:
        shell.collapseAll()

        then:
        collapseCalls == 1
        shell.statusMessage.contains("Collapsed all inline embeds")
        shell.statusMessage.contains("Inline open: 0")
    }

    def "surfaces an honest warning banner for unsupported nodes"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def unsupportedNodes = [
                new WtiDocUnsupported("0.0", "command", "/todo"),
                new WtiDocUnsupported("0.1", "reference", "@note")
        ]
        def item = entry("unsup", "Unsupported", WtiFeatureStatus.UNSUPPORTED, "/todo @note")
        def catalog = catalogOf(pin, [item])
        def renderer = stubRenderer(pin, [
                unsup: okRender("r-u", unsupportedNodes, "2 unsupported markers")
        ])

        when:
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())

        then:
        shell.warningBannerText.contains("Unsupported / marker-only nodes: 2")
        shell.warningBannerText.contains("command")
        shell.warningBannerText.contains("reference")
    }

    def "surfaces an honest warning banner for parse failures"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def item = entry("bad", "Malformed", WtiFeatureStatus.PARTIAL, "broken {")
        def catalog = catalogOf(pin, [item])
        def failed = failedRender(new WtiDocFailure("Encountered EOF", 3, 9))
        def renderer = stubRenderer(pin, [bad: failed])

        when:
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())

        then:
        shell.warningBannerText.contains("Parse failed at line 3:9")
        shell.warningBannerText.contains("Encountered EOF")
        shell.warningBannerText.contains("without silent edits")
    }

    def "link activation updates the footer status message"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def item = entry("links", "Links", WtiFeatureStatus.WORKS, "[[target]]")
        def catalog = catalogOf(pin, [item])
        WtiDemoInteractionListener capturedListener = null
        def renderer = Stub(WtiDemoRendererAdapter) {
            getDialectPin() >> pin
            render(_ as WtiExampleEntry, _ as WtiDemoInteractionListener) >> { WtiExampleEntry e, WtiDemoInteractionListener l ->
                capturedListener = l
                return okRender("r-link", [], "Clean parse")
            }
        }
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())

        when:
        capturedListener.onLinkOpened(new WtiDocLink("0.0", "https://example.com", "Example", true))

        then:
        shell.statusMessage.contains("Link activated (external): https://example.com")
    }

    def "separate embed opens the overlay and closeOverlay dismisses it"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def item = entry("sep", "Separate", WtiFeatureStatus.WORKS, "[Peek]<-{ Inner }")
        def catalog = catalogOf(pin, [item])
        WtiDemoInteractionListener capturedListener = null
        def renderer = Stub(WtiDemoRendererAdapter) {
            getDialectPin() >> pin
            render(_ as WtiExampleEntry, _ as WtiDemoInteractionListener) >> { WtiExampleEntry e, WtiDemoInteractionListener l ->
                capturedListener = l
                return okRender("r-sep", [], "Clean parse")
            }
        }
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())
        def bodySection = new WtiDocSection("0.0.s0", [
                new WtiDocRow("0.0.0", [
                        new WtiDocPiece("0.0.0.0", "Inner note", WtiDocFormat.PLAIN)
                ], 0)
        ])
        def peekEmbed = new WtiDocEmbed("0.0", "Detail", false, true, [bodySection])

        when:
        capturedListener.onSeparateEmbedOpened(peekEmbed)

        then:
        shell.isOverlayOpen()
        shell.overlay.getCurrentEmbedLabel() == "Detail (peek)"
        shell.statusMessage.contains("Overlay: Detail (peek)")

        when:
        shell.closeOverlay()

        then:
        !shell.isOverlayOpen()
        shell.overlay.getCurrentEmbedLabel() == ""
        shell.statusMessage.contains("Closed separate embed overlay")
    }

    def "empty catalog renders safely without throwing"() {
        given:
        def pin = WtiDialectPin.legacyPinned()
        def catalog = catalogOf(pin, [])
        def renderer = Stub(WtiDemoRendererAdapter) {
            getDialectPin() >> pin
        }

        when:
        def shell = new WtiDemoSplitShell(catalog, renderer, headlessTheme())
        shell.selectNext()
        shell.selectPrevious()
        shell.collapseAll()

        then:
        noExceptionThrown()
        shell.selectedExample == null
        shell.currentRender == null
        shell.displayedSourceText == ""
        !shell.selectExample("missing")
        shell.statusMessage.contains("Catalog is empty")
    }

    @Unroll
    def "detectLineEndings classifies #label accurately"() {
        expect:
        WtiDemoSplitShell.detectLineEndings(input) == expected

        where:
        label      | input           || expected
        "empty"    | ""              || "None"
        "single"   | "no newline"    || "None"
        "LF"       | "a\nb\n"        || "LF"
        "CRLF"     | "a\r\nb\r\n"    || "CRLF"
        "CR"       | "a\rb"          || "CR"
        "mixed"    | "a\r\nb\nc"     || "Mixed (CRLF/LF)"
    }

    def "theme dispose releases owned disposables once"() {
        given:
        def disposable = Mock(Disposable)
        def theme = headlessTheme([disposable])

        when:
        theme.dispose()
        theme.dispose()

        then:
        1 * disposable.dispose()
    }

    private WtiExampleEntry entry(String id, String title, WtiFeatureStatus status, String source) {
        return new WtiExampleEntry(
                id,
                title,
                "Syntax",
                "WTI-UI-01",
                status,
                "Renders as expected",
                "Legacy dialect only",
                "WtiDemoSplitShellSpec",
                source)
    }

    private WtiExampleCatalog catalogOf(WtiDialectPin pin, List<WtiExampleEntry> items) {
        return Stub(WtiExampleCatalog) {
            getDialectPin() >> pin
            getEntries() >> items
            findById(_ as String) >> { String id -> items.find { it.id == id } }
        }
    }

    private WtiDemoRendererAdapter stubRenderer(WtiDialectPin pin, Map<String, WtiRenderedDocument> byId) {
        return Stub(WtiDemoRendererAdapter) {
            getDialectPin() >> pin
            render(_ as WtiExampleEntry, _ as WtiDemoInteractionListener) >> { WtiExampleEntry e, WtiDemoInteractionListener l ->
                return byId[e.id]
            }
        }
    }

    private WtiRenderedDocument okRender(String revision, List<WtiDocUnsupported> unsupported, String summary) {
        return Stub(WtiRenderedDocument) {
            getActor() >> new Actor()
            isSuccess() >> true
            getDocument() >> WtiDoc.empty(revision)
            getFailure() >> null
            getUnsupportedNodes() >> unsupported
            getOpenEmbedAddresses() >> []
            getStatusSummary() >> summary
        }
    }

    private WtiRenderedDocument failedRender(WtiDocFailure failure) {
        return Stub(WtiRenderedDocument) {
            getActor() >> new Actor()
            isSuccess() >> false
            getDocument() >> null
            getFailure() >> failure
            getUnsupportedNodes() >> []
            getOpenEmbedAddresses() >> []
            getStatusSummary() >> "Parse failed"
        }
    }

    private WtiDemoShellTheme headlessTheme(List<Disposable> owned = []) {
        def data = new BitmapFont.BitmapFontData()
        data.capHeight = 14f
        data.lineHeight = 16f
        def font = new BitmapFont(data, new TextureRegion(), false)
        def labelStyle = new Label.LabelStyle(font, Color.WHITE)
        def listStyle = new GdxList.ListStyle(font, Color.WHITE, Color.LIGHT_GRAY, new BaseDrawable())
        def scrollStyle = new ScrollPane.ScrollPaneStyle()
        def selectBoxStyle = new SelectBox.SelectBoxStyle(font, Color.WHITE, new BaseDrawable(), scrollStyle, listStyle)
        def buttonStyle = new TextButton.TextButtonStyle(new BaseDrawable(), new BaseDrawable(), null, font)
        buttonStyle.fontColor = Color.WHITE
        def docStyle = new WtiDocStyle(new Label.LabelStyle(font, Color.BLACK))
        return new WtiDemoShellTheme(
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                selectBoxStyle,
                scrollStyle,
                buttonStyle,
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                docStyle,
                owned)
    }
}
