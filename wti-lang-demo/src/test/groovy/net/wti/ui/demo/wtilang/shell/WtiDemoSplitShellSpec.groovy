package net.wti.ui.demo.wtilang.shell

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.List as GdxList
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.Table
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
import net.wti.ui.components.wti.view.WtiDocPage
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter
import net.wti.ui.demo.wtilang.api.WtiDialectPin
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog
import net.wti.ui.demo.wtilang.api.WtiExampleEntry
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument
import net.wti.ui.demo.wtilang.editor.InMemoryWtiDocumentStore
import net.wti.ui.demo.wtilang.live.ui.WtiStructuredDocumentView
import net.wti.ui.demo.wtilang.r2.WtiR2DemoRendererAdapter
import spock.lang.Specification
import spock.lang.Unroll

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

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

    def "companion preview renders the current exact unsaved draft using the real reader"() {
        given:
        String original = "*Bold* original\r\ntrailing spaces  \r\n"
        def pin = WtiDialectPin.r2Pinned()
        def theme = headlessTheme()
        def store = new InMemoryWtiDocumentStore()
        def shell = new WtiDemoSplitShell(
                catalogOf(pin, [entry("draft-demo", "Draft", WtiFeatureStatus.WORKS, original)]),
                new WtiR2DemoRendererAdapter(theme.docStyle), theme, store)
        shell.setSize(1280f, 820f)
        def session = shell.liveEditorView.session
        def raw = shell.sourceScrollPane.actor

        when:
        shell.toggleSourcePreview()
        def firstPage = companionPreviewPage(shell)

        then:
        firstPage.document.revision == draftRevision("draft-demo", original)
        firstPage.document.pieces().collect { it.text }.join("").contains("Bold original")
        !firstPage.document.pieces().collect { it.text }.join("").contains("*Bold*")

        when:
        session.setCaret(original.indexOf("original"), false)
        session.typeChar('X' as char)
        session.typeChar('Y' as char)
        shell.act(0.02f)
        def latestPage = companionPreviewPage(shell)
        String latest = original.replace("original", "XYoriginal")

        then:
        latestPage.document.revision == draftRevision("draft-demo", latest)
        latestPage.document.pieces().collect { it.text }.join("").contains("XYoriginal")
        session.source == latest
        session.snapshot.dirty
        !store.exists("draft-demo")

        when: "caret motion alone and returning to verbatim source"
        session.setCaret(0, false)
        shell.act(0.02f)

        then:
        companionPreviewPage(shell).is(latestPage)

        when:
        shell.toggleSourcePreview()

        then:
        shell.sourceScrollPane.actor.is(raw)
        shell.sourceLabel.text.toString() == latest
        shell.lineEndingSummary == "CRLF"
        session.source == latest
        session.snapshot.dirty
    }

    def "narrow widths and Reader View suspend preview without reloading the live draft"() {
        given:
        def theme = headlessTheme()
        def shell = new WtiDemoSplitShell(
                catalogOf(WtiDialectPin.r2Pinned(),
                        [entry("draft-demo", "Draft", WtiFeatureStatus.WORKS, "Original.\n")]),
                new WtiR2DemoRendererAdapter(theme.docStyle), theme, new InMemoryWtiDocumentStore())
        shell.setSize(1280f, 820f)
        def raw = shell.sourceScrollPane.actor
        def editor = shell.liveEditorView
        def mountedEditor = editor.parent
        def session = editor.session
        session.typeChar('A' as char)
        shell.toggleSourcePreview()

        when:
        shell.setSize(800f, 820f)
        shell.act(0.02f)
        session.typeChar('B' as char)

        then:
        !shell.isSourcePaneVisible()
        shell.sourceScrollPane.actor.is(raw)
        editor.parent.is(mountedEditor)
        session.snapshot.dirty

        when:
        shell.setSize(1280f, 820f)
        shell.act(0.02f)

        then:
        shell.isSourcePaneVisible()
        companionPreviewPage(shell).document.revision == draftRevision("draft-demo", session.source)
        editor.parent.is(mountedEditor)

        when:
        shell.toggleLiveEditorMode()
        shell.act(0.02f)

        then:
        !shell.isLiveEditorEnabled()
        shell.sourceScrollPane.actor.is(raw)
        shell.displayedSourceText == session.source
        session.snapshot.dirty

        when:
        shell.toggleLiveEditorMode()
        shell.act(0.02f)

        then:
        shell.liveEditorView.is(editor)
        companionPreviewPage(shell).document.revision == draftRevision("draft-demo", session.source)
        session.snapshot.dirty
    }

    def "returning from the board restores the exact source mirror of the existing draft"() {
        given:
        def theme = headlessTheme()
        def shell = new WtiDemoSplitShell(
                catalogOf(WtiDialectPin.r2Pinned(),
                        [entry("draft-demo", "Draft", WtiFeatureStatus.WORKS, "Original.\r\n")]),
                new WtiR2DemoRendererAdapter(theme.docStyle), theme, new InMemoryWtiDocumentStore())
        shell.setSize(1280f, 820f)
        def editor = shell.liveEditorView
        editor.session.typeChar('A' as char)
        String draft = editor.session.source
        shell.toggleSourcePreview()

        when:
        shell.toggleMultiPanelMode()
        firstMountedEditor(shell.renderedScrollPane.actor).focusCaretBlock()
        shell.act(0.02f)

        then:
        shell.isMultiPanelEnabled()
        shell.displayedSourceText != draft

        when:
        shell.toggleMultiPanelMode()
        shell.act(0.02f)
        shell.toggleSourcePreview()

        then:
        shell.liveEditorView.is(editor)
        editor.session.snapshot.dirty
        shell.sourceLabel.text.toString() == draft
        shell.lineEndingSummary == "CRLF"
    }

    private static WtiStructuredDocumentView firstMountedEditor(Actor actor) {
        if (actor instanceof WtiStructuredDocumentView) {
            return actor as WtiStructuredDocumentView
        }
        if (actor instanceof Group) {
            for (Actor child : ((Group) actor).children) {
                def editor = firstMountedEditor(child)
                if (editor != null) {
                    return editor
                }
            }
        }
        return null
    }

    private static WtiDocPage companionPreviewPage(WtiDemoSplitShell shell) {
        return ((Table) shell.sourceScrollPane.actor).children.first() as WtiDocPage
    }

    private static String draftRevision(String id, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8)
        return id + "@" + MessageDigest.getInstance("SHA-256").digest(bytes).encodeHex().toString()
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
