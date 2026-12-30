package net.wti.ui.demo.wtilang.r2

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.List as GdxList
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.components.wti.doc.WtiDocCode
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocUnsupported
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.api.WtiDialectPin
import net.wti.ui.demo.wtilang.editor.FileWtiDocumentStore
import net.wti.ui.demo.wtilang.live.ui.WtiFlowTextBlock
import net.wti.ui.demo.wtilang.editor.WtiSaveOutcome
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme
import net.wti.ui.demo.wtilang.shell.WtiDemoSplitShell
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.Arrays

/// End-to-end MVP regression for the default r2 parser path:
/// open/render real r2 document, expand nested region, edit in the existing UI,
/// reject malformed edits without corrupting the last good document, save/rerender
/// the live document, and reopen from disk with untouched bytes preserved identically.
class WtiLangR2MvpAcceptanceSpec extends Specification {

    @TempDir
    Path tempDir

    private final Application oldApp = Gdx.app
    private final Graphics oldGraphics = Gdx.graphics
    private final Input oldInput = Gdx.input
    private final GL20 oldGl = Gdx.gl

    private WtiDemoShellTheme theme
    private Stage stage

    void setup() {
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
        }
        Gdx.graphics = Stub(Graphics) {
            getWidth() >> 1280
            getHeight() >> 820
            getDensity() >> 1.0f
            getBackBufferScale() >> 1.0f
        }
        Gdx.input = Stub(Input) {
            isKeyPressed(_ as Integer) >> false
        }
        Gdx.gl = Stub(GL20)
        theme = headlessTheme()
        def viewport = new ScreenViewport() {
            @Override
            void update(int width, int height, boolean centerCamera) {
                setWorldSize((float) width, (float) height)
                setScreenBounds(0, 0, width, height)
            }
        }
        stage = new Stage(viewport, Stub(Batch))
        stage.viewport.update(1280, 820, true)
    }

    void cleanup() {
        stage?.dispose()
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
        Gdx.input = oldInput
        Gdx.gl = oldGl
    }

    def "r2 MVP path: render structured doc, expand nested region, reject malformed edits, save/rerender, reopen byte-exact"() {
        given:
        def catalog = new WtiR2ExampleCatalog()
        def store = new FileWtiDocumentStore(tempDir)
        def renderer = new WtiR2DemoRendererAdapter(theme.docStyle)
        def shell = new WtiDemoSplitShell(catalog, renderer, theme, store)
        assert shell.isLiveEditorEnabled()
        shell.toggleLiveEditorMode()
        stage.addActor(shell)
        shell.setSize(1280f, 820f)
        shell.validate()

        expect: "default loaded example is the pinned r2 structured document"
        shell.selectedExample.id == WtiR2ExampleCatalog.R2_MVP_EXAMPLE_ID
        shell.dialectPinText.contains(WtiDialectPin.R2_PARSER_REPO_COMMIT)
        shell.currentRender.success
        allItems(shell.currentRender.document).any { it instanceof WtiDocCode && it.code.contains('[java]') }
        allItems(shell.currentRender.document).any {
            it instanceof WtiDocUnsupported && it.kind == 'reference' && it.text.contains('@alice') && it.text.contains('quoted note')
        }

        when: "expand the nested (review note) inline region and open it in the existing editor"
        def originalSource = shell.displayedSourceText
        def originalBytes = originalSource.getBytes(StandardCharsets.UTF_8)
        def reviewEmbed = findEmbedByLabel(shell.currentRender.document, 'review note')
        assert reviewEmbed != null
        assert shell.currentRender.toggleEmbed(reviewEmbed.address)
        assert !shell.editEmbedButton.disabled
        assert shell.editOpenEmbed()
        stage.act(0f)

        def region = shell.editorBridge.controller.activeRegion
        assert region != null
        def originalPrefixBytes = originalSource.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8)
        def originalSuffixBytes = originalSource.substring(region.bodySpan.end).getBytes(StandardCharsets.UTF_8)

        then:
        shell.editorPanel.isPanelOpen()
        stage.keyboardFocus.is(shell.editorPanel.textArea)

        when: "entering an unclosed quote and attempting to save"
        def unclosedQuote = region.bodyText.replace('First editable line', '"unclosed quote')
        shell.editorPanel.textArea.setText(unclosedQuote)
        shell.editorBridge.onTextChanged(unclosedQuote, 10, 0f)
        def badQuoteOutcome = shell.editorBridge.saveActive()

        then: "malformed edit is rejected and the last good document and store remain intact"
        badQuoteOutcome.status == WtiSaveOutcome.Status.REJECTED_PARSE_FAILURE
        shell.editorPanel.isErrorVisible()
        shell.editorPanel.errorText.contains('QUOTE_NOT_CLOSED')
        shell.displayedSourceText == originalSource
        !store.exists(WtiR2ExampleCatalog.R2_MVP_EXAMPLE_ID)

        when: "entering a stray closing brace and attempting to save"
        def strayBrace = region.bodyText.replace('First editable line', 'broken } brace')
        shell.editorPanel.textArea.setText(strayBrace)
        shell.editorBridge.onTextChanged(strayBrace, 10, 0f)
        def badBraceOutcome = shell.editorBridge.saveActive()

        then: "strict r2 validation rejects the stray brace and preserves the last good document"
        !badBraceOutcome.saved
        shell.editorPanel.isErrorVisible()
        shell.displayedSourceText == originalSource
        !store.exists(WtiR2ExampleCatalog.R2_MVP_EXAMPLE_ID)

        when: "entering an unclosed nested embed and attempting to save"
        def unclosedEmbed = region.bodyText.replace('First editable line', 'broken (oops)<-{')
        shell.editorPanel.textArea.setText(unclosedEmbed)
        shell.editorBridge.onTextChanged(unclosedEmbed, 10, 0f)
        def badEmbedOutcome = shell.editorBridge.saveActive()

        then: "rejected without touching the last good document or disk store"
        !badEmbedOutcome.saved
        shell.editorPanel.isErrorVisible()
        shell.displayedSourceText == originalSource
        !store.exists(WtiR2ExampleCatalog.R2_MVP_EXAMPLE_ID)

        when: "replacing with a valid edit (keeping nested child) and saving"
        def validBody = region.bodyText.replace(
                'First editable line',
                'Saved r2 edit [brackets] café')
        shell.editorPanel.textArea.setText(validBody)
        shell.editorBridge.onTextChanged(validBody, 20, 0f)
        def saveOutcome = shell.editorBridge.saveActive()

        then: "live document reparses and rerenders with untouched bytes identical outside the edited span"
        saveOutcome.saved
        !shell.editorPanel.isErrorVisible()
        shell.displayedSourceText.contains('Saved r2 edit [brackets] café')
        def renderedAfterSave = allText(shell.currentRender.document)
        renderedAfterSave.contains('Saved r2 edit')
        renderedAfterSave.contains('brackets')
        renderedAfterSave.contains('café')
        store.exists(WtiR2ExampleCatalog.R2_MVP_EXAMPLE_ID)

        def savedBytes = store.load(WtiR2ExampleCatalog.R2_MVP_EXAMPLE_ID)
        def savedText = new String(savedBytes, StandardCharsets.UTF_8)
        def expectedSuffixStart = savedText.length() - originalSource.substring(region.bodySpan.end).length()
        Arrays.equals(
                originalPrefixBytes,
                savedText.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        Arrays.equals(
                originalSuffixBytes,
                savedText.substring(expectedSuffixStart).getBytes(StandardCharsets.UTF_8))
        savedText.substring(region.bodySpan.start, expectedSuffixStart) == validBody
        !Arrays.equals(originalBytes, savedBytes)

        when: "reopening from disk in a fresh shell backed by the same store"
        def reopenedShell = new WtiDemoSplitShell(catalog, renderer, theme, store)
        assert reopenedShell.reopenSavedDocument()

        then: "saved edit survived and untouched prefix/suffix remain byte-for-byte intact"
        reopenedShell.displayedSourceText == savedText
        def renderedAfterReopen = allText(reopenedShell.currentRender.document)
        renderedAfterReopen.contains('Saved r2 edit')
        renderedAfterReopen.contains('brackets')
        renderedAfterReopen.contains('café')
        reopenedShell.displayedSourceText.startsWith(originalSource.substring(0, region.bodySpan.start))
        reopenedShell.displayedSourceText.endsWith(originalSource.substring(region.bodySpan.end))
    }

    def "switching examples in Reader View keeps the live save bound to the selected example"() {
        given:
        def store = new FileWtiDocumentStore(tempDir)
        def shell = new WtiDemoSplitShell(new WtiR2ExampleCatalog(), new WtiR2DemoRendererAdapter(theme.docStyle), theme, store)
        def first = shell.selectedExample.id
        def session = shell.liveEditorView.session
        session.save(store)
        def baseline = store.load(first)

        when:
        shell.toggleLiveEditorMode()
        shell.selectNext()
        def second = shell.selectedExample.id
        def expectedSource = shell.displayedSourceText
        shell.toggleLiveEditorMode()
        def loadedId = session.documentId
        def loadedSource = session.source
        session.setCaret(0, false)
        session.paste('Navigation proof ')
        def saved = session.save(store)

        then:
        first != second
        loadedId == second
        loadedSource == expectedSource
        saved.saved
        new String(store.load(second), StandardCharsets.UTF_8) == 'Navigation proof ' + expectedSource
        Arrays.equals(store.load(first), baseline)
    }

    def "changing examples cannot silently discard a live draft"() {
        given:
        def store = new FileWtiDocumentStore(tempDir)
        def shell = new WtiDemoSplitShell(new WtiR2ExampleCatalog(), new WtiR2DemoRendererAdapter(theme.docStyle), theme, store)
        def first = shell.selectedExample.id
        def session = shell.liveEditorView.session
        session.setCaret(0, false)
        session.paste('Keep this draft ')
        def draft = session.source

        when:
        def changed = shell.selectIndex(1)

        then:
        !changed
        shell.selectedExample.id == first
        session.source == draft
        session.snapshot.dirty
        session.undo()
    }

    def "Enter after a section leaves the caret in the parent (#state)"() {
        given:
        def store = new FileWtiDocumentStore(tempDir)
        def shell = new WtiDemoSplitShell(new WtiR2ExampleCatalog(), new WtiR2DemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(shell)
        shell.setSize(1280f, 820f)
        shell.validate()
        def view = shell.liveEditorView
        def session = view.session
        String section = "[topic]->{private words}"
        String original = "Start " + section + " Tail"
        int afterSection = original.indexOf("}") + 1
        view.loadDocument("keyboard", original, null)
        if (state == "expanded") {
            def embed = session.snapshot.rootBlock.slices.find { it.embed != null }.embed
            session.openAndEnterEmbed(embed.embedId)
        }
        session.setCaret(afterSection, false)
        view.focusCaretBlock()
        stage.act(0f)

        when:
        stage.keyDown(Input.Keys.ENTER)
        stage.keyTyped("\n" as char)

        then:
        session.source == original.take(afterSection) + "\n" + original.drop(afterSection)
        session.snapshot.caretOffset == afterSection + 1
        session.snapshot.activeEmbedId <= 0

        where:
        state << ["closed", "expanded"]
    }

    def "arrows from visible prose never place typed text in a collapsed body (#ctrl, #direction)"() {
        given:
        def store = new FileWtiDocumentStore(tempDir)
        def shell = new WtiDemoSplitShell(new WtiR2ExampleCatalog(), new WtiR2DemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(shell)
        shell.setSize(1280f, 820f)
        shell.validate()
        def view = shell.liveEditorView
        def session = view.session
        String section = '[topic]->{HIDDEN body.}'
        String original = 'Start ' + section + ' Tail paragraph.'
        int start = original.indexOf('[')
        int end = original.indexOf('}') + 1
        view.loadDocument('keyboard', original, null)
        session.setCaret(direction == Input.Keys.LEFT ? end : start, false)
        view.focusCaretBlock()
        assert stage.keyboardFocus != null
        stage.act(0f)

        when:
        def oldInput = Gdx.input
        Gdx.input = Stub(Input) {
            isKeyPressed(Input.Keys.CONTROL_LEFT) >> ctrl
        }
        try {
            stage.keyDown(direction)
        } finally {
            Gdx.input = oldInput
        }
        int landed = session.snapshot.caretOffset
        def landedBlock = stage.keyboardFocus
        stage.keyTyped('q' as char)

        then:
        landed == (direction == Input.Keys.LEFT ? start : end)
        landedBlock instanceof WtiFlowTextBlock
        landedBlock.sourceStart <= landed && landed <= landedBlock.sourceEnd
        session.source == original.take(landed) + "q" + original.drop(landed)
        session.snapshot.activeEmbedId <= 0

        where:
        ctrl  | direction
        false | Input.Keys.LEFT
        true  | Input.Keys.LEFT
        false | Input.Keys.RIGHT
        true  | Input.Keys.RIGHT
    }

    def "Ctrl+Right enters the visible expanded body then uses ordinary word boundaries"() {
        given:
        def store = new FileWtiDocumentStore(tempDir)
        def shell = new WtiDemoSplitShell(new WtiR2ExampleCatalog(), new WtiR2DemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(shell)
        shell.setSize(1280f, 820f)
        shell.validate()
        def view = shell.liveEditorView
        def session = view.session
        String original = 'Start [topic]->{Visible words.} Tail paragraph.'
        int opener = original.indexOf('[')
        int bodyStart = original.indexOf('Visible')
        view.loadDocument('keyboard', original, null)
        def embed = session.snapshot.rootBlock.slices.find { it.embed != null }.embed
        session.openAndEnterEmbed(embed.embedId)
        session.setCaret(opener, false)
        view.focusCaretBlock()
        def previousBlock = stage.keyboardFocus
        Gdx.input = Stub(Input) {
            isKeyPressed(Input.Keys.CONTROL_LEFT) >> true
        }

        when:
        stage.keyDown(Input.Keys.RIGHT)

        then:
        session.snapshot.caretOffset == bodyStart
        session.snapshot.activeEmbedId == embed.embedId
        stage.keyboardFocus instanceof WtiFlowTextBlock
        !stage.keyboardFocus.is(previousBlock)

        when:
        stage.keyDown(Input.Keys.RIGHT)

        then:
        session.snapshot.caretOffset == bodyStart + 'Visible'.length()
        session.source == original
    }

    def "deletion cannot nick a collapsed anchor or modify a locked card (#locked, #ctrl, #key)"() {
        given:
        String anchor = '[topic]->{Hidden words.}'
        String original = 'Lead ' + anchor + ' Tail'
        def view = keyboardFixture(original)
        def session = view.session
        session.readOnly = locked
        boolean backward = key == Input.Keys.BACKSPACE
        int boundary = backward ? original.indexOf('}') + 1 : original.indexOf('[')
        int offset = locked ? (backward ? 2 : 0) : boundary
        session.setCaret(offset, false)
        view.focusCaretBlock()
        Gdx.input = Stub(Input) {
            isKeyPressed(Input.Keys.CONTROL_LEFT) >> ctrl
        }

        when:
        boolean handled = stage.keyDown(key)

        then:
        handled
        session.source == original
        session.snapshot.caretOffset == offset
        !session.snapshot.dirty
        !session.snapshot.canUndo()
        !session.snapshot.canRedo()
        session.snapshot.statusMessage.contains(locked ? 'Read-only' : 'Closed section')

        where:
        locked | ctrl  | key
        false  | false | Input.Keys.BACKSPACE
        false  | false | Input.Keys.FORWARD_DEL
        false  | true  | Input.Keys.BACKSPACE
        false  | true  | Input.Keys.FORWARD_DEL
        true   | false | Input.Keys.BACKSPACE
        true   | false | Input.Keys.FORWARD_DEL
        true   | true  | Input.Keys.BACKSPACE
        true   | true  | Input.Keys.FORWARD_DEL
    }

    def "deletion still works on adjacent prose and an explicitly selected complete section (#ctrl, #key, #wholeAnchor)"() {
        given:
        String anchor = '[topic]->{Hidden words.}'
        String original = 'Lead ' + anchor + ' Tail'
        def view = keyboardFixture(original)
        def session = view.session
        int start = original.indexOf('[')
        int end = original.indexOf('}') + 1
        session.setCaret(wholeAnchor || key == Input.Keys.BACKSPACE ? start : end, false)
        view.focusCaretBlock()

        when:
        if (wholeAnchor) {
            Gdx.input = Stub(Input) {
                isKeyPressed(Input.Keys.SHIFT_LEFT) >> true
            }
            stage.keyDown(Input.Keys.RIGHT)
            assert session.selectedText == anchor
        }
        Gdx.input = Stub(Input) {
            isKeyPressed(Input.Keys.CONTROL_LEFT) >> ctrl
        }
        stage.keyDown(key)

        then:
        session.source == expected.replace('@', anchor)
        session.snapshot.dirty
        session.snapshot.canUndo()
        session.undo()
        session.source == original

        where:
        ctrl  | key                    | wholeAnchor | expected
        false | Input.Keys.BACKSPACE   | false       | 'Lead@ Tail'
        false | Input.Keys.FORWARD_DEL | false       | 'Lead @Tail'
        true  | Input.Keys.BACKSPACE   | false       | '@ Tail'
        true  | Input.Keys.FORWARD_DEL | false       | 'Lead @'
        false | Input.Keys.FORWARD_DEL | true        | 'Lead  Tail'
    }

    def "Enter inserts a prose newline only on an editable card (locked #locked)"() {
        given:
        String original = 'Plain words here.'
        def view = keyboardFixture(original)
        def session = view.session
        session.readOnly = locked
        session.setCaret(7, false)
        view.focusCaretBlock()

        when:
        boolean handled = stage.keyDown(Input.Keys.ENTER)
        stage.keyTyped('\n' as char)

        then:
        handled
        session.source == (locked ? original : 'Plain w\nords here.')
        session.snapshot.caretOffset == (locked ? 7 : 8)
        session.snapshot.dirty == !locked
        session.snapshot.canUndo() == !locked
        !session.snapshot.canRedo()
        !locked || session.snapshot.statusMessage.contains('Read-only')

        where:
        locked << [true, false]
    }

    def "Enter still opens a nonmutating link or section on a locked card (#source)"() {
        given:
        def view = keyboardFixture(source)
        def session = view.session
        session.readOnly = true
        session.setCaret(2, false)
        view.focusCaretBlock()

        when:
        boolean handled = stage.keyDown(Input.Keys.ENTER)

        then:
        handled
        session.source == source
        !session.snapshot.dirty
        !session.snapshot.canUndo()
        (session.snapshot.linkIntent != null) == ordinaryLink
        (session.snapshot.activeEmbedId > 0) == !ordinaryLink

        where:
        source                        | ordinaryLink
        '[label](other-page)'         | true
        '[label]->{Read-only body.}'  | false
    }

    private def keyboardFixture(String source) {
        def store = new FileWtiDocumentStore(tempDir)
        def shell = new WtiDemoSplitShell(new WtiR2ExampleCatalog(), new WtiR2DemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(shell)
        shell.setSize(1280f, 820f)
        shell.validate()
        def view = shell.liveEditorView
        view.loadDocument('keyboard-delete', source, null)
        view
    }

    private static List<Object> allItems(doc) {
        def out = []
        doc.sections.each { s ->
            s.rows.each { r ->
                r.items.each { item ->
                    out.add(item)
                    if (item instanceof WtiDocEmbed) {
                        item.body.each { bs ->
                            bs.rows.each { br ->
                                out.addAll(br.items)
                            }
                        }
                    }
                }
            }
        }
        return out
    }

    private static String allText(doc) {
        def sb = new StringBuilder()
        allItems(doc).each { item ->
            if (item.metaClass.respondsTo(item, 'getText')) {
                sb.append(item.text).append(' ')
            } else if (item.metaClass.respondsTo(item, 'getLabel')) {
                sb.append(item.label).append(' ')
            }
        }
        return sb.toString()
    }

    private static WtiDocEmbed findEmbedByLabel(doc, String label) {
        for (def item : allItems(doc)) {
            if (item instanceof WtiDocEmbed && item.label == label) {
                return (WtiDocEmbed) item
            }
        }
        return null
    }

    private static WtiDemoShellTheme headlessTheme() {
        def data = new BitmapFont.BitmapFontData() {
            @Override
            BitmapFont.Glyph getGlyph(char ch) {
                if (ch < 65536 && glyphs[ch >> 9] != null && glyphs[ch >> 9][ch & 511] != null) {
                    return glyphs[ch >> 9][ch & 511]
                }
                return missingGlyph
            }
        }
        data.capHeight = 16f
        data.lineHeight = 20f
        data.down = -20f
        data.spaceXadvance = 8f
        def font = new BitmapFont(data, new TextureRegion(), false)
        (32..126).each { int code ->
            data.setGlyph(code, new BitmapFont.Glyph(id: code, xadvance: 8, width: 8, height: 16))
        }
        data.missingGlyph = data.getGlyph('?' as char)
        def labelStyle = new Label.LabelStyle(font, Color.WHITE)
        def listStyle = new GdxList.ListStyle(font, Color.WHITE, Color.LIGHT_GRAY, new BaseDrawable())
        def scrollStyle = new ScrollPane.ScrollPaneStyle()
        def selectBoxStyle = new SelectBox.SelectBoxStyle(
                font, Color.WHITE, new BaseDrawable(), scrollStyle, listStyle)
        def buttonStyle = new TextButton.TextButtonStyle(
                new BaseDrawable(), new BaseDrawable(), null, font)
        buttonStyle.fontColor = Color.WHITE
        def editorStyle = new TextField.TextFieldStyle(
                font, Color.WHITE, new BaseDrawable(), new BaseDrawable(), new BaseDrawable())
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
                editorStyle,
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                docStyle,
                Collections.emptyList())
    }
}
