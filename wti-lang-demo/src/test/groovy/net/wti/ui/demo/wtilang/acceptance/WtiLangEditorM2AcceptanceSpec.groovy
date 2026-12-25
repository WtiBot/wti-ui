package net.wti.ui.demo.wtilang.acceptance

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.List as GdxList
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.components.wti.doc.WtiDoc
import net.wti.ui.components.wti.doc.WtiDocEmbed
import net.wti.ui.components.wti.doc.WtiDocInline
import net.wti.ui.components.wti.doc.WtiDocRow
import net.wti.ui.components.wti.doc.WtiDocSection
import net.wti.ui.components.wti.legacy.WtiLegacyDocSource
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.api.WtiDialectPin
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog
import net.wti.ui.demo.wtilang.api.WtiExampleEntry
import net.wti.ui.demo.wtilang.api.WtiFeatureStatus
import net.wti.ui.demo.wtilang.catalog.BuiltInWtiExampleCatalog
import net.wti.ui.demo.wtilang.editor.FileWtiDocumentStore
import net.wti.ui.demo.wtilang.editor.InMemoryWtiDocumentStore
import net.wti.ui.demo.wtilang.editor.WtiRegionDraftStore
import net.wti.ui.demo.wtilang.editor.WtiSaveOutcome
import net.wti.ui.demo.wtilang.editor.WtiScopedEditController
import net.wti.ui.demo.wtilang.editor.WtiLegacyEmbedSpanScanner
import net.wti.ui.demo.wtilang.renderer.WtiLegacyDemoRendererAdapter
import net.wti.ui.demo.wtilang.shell.WtiDemoRendererAdapterFactory
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme
import net.wti.ui.demo.wtilang.shell.WtiDemoSplitShell
import net.wti.ui.demo.wtilang.shell.WtiLangDemoApp
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.Arrays

/// End-to-end M2 acceptance suite exercising the real split shell, focus guard,
/// span scanner, draft store, undo/redo, malformed-draft retention, and byte-exact
/// file save/reopen across nested and duplicate inline embeds.
class WtiLangEditorM2AcceptanceSpec extends Specification {

    @TempDir
    Path tempDir

    private final Application oldApp = Gdx.app
    private final Graphics oldGraphics = Gdx.graphics
    private final Input oldInput = Gdx.input
    private final GL20 oldGl = Gdx.gl

    private WtiDemoShellTheme theme
    private Stage stage
    private boolean altPressed
    private boolean ctrlPressed

    void setup() {
        altPressed = false
        ctrlPressed = false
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
            isKeyPressed(_ as Integer) >> { int keycode ->
                if (altPressed && (keycode == Input.Keys.ALT_LEFT || keycode == Input.Keys.ALT_RIGHT)) {
                    return true
                }
                if (ctrlPressed && (keycode == Input.Keys.CONTROL_LEFT || keycode == Input.Keys.CONTROL_RIGHT)) {
                    return true
                }
                return false
            }
        }
        Gdx.gl = Stub(GL20)
        theme = headlessTheme()
        def viewport = new ScreenViewport() {
            @Override
            void update(int width, int height, boolean centerCamera) {
                setWorldSize(width, height)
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

    def "full M2 vertical slice: open, bracket guard, collapse/reopen with draft+focus, undo/redo, malformed rejection, save/reopen byte-exact"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()
        def store = new FileWtiDocumentStore(tempDir)
        def renderer = new WtiLegacyDemoRendererAdapter(theme.docStyle)
        def shell = new WtiDemoSplitShell(catalog, renderer, theme, store)
        stage.addActor(shell)
        shell.setSize(1280f, 820f)
        shell.validate()

        def app = new WtiLangDemoApp(catalog, Stub(WtiDemoRendererAdapterFactory), store)
        app.@stage = stage
        app.@shell = shell

        when: "select nested inline example and open its outer inline embed"
        assert shell.selectExample('06-nested-inline-small')
        def originalSource = shell.displayedSourceText
        def originalDoc = shell.currentRender.document
        def outerEmbed = firstInlineEmbed(originalDoc)
        assert outerEmbed != null
        assert shell.currentRender.toggleEmbed(outerEmbed.address)
        assert !shell.editEmbedButton.disabled
        assert shell.editOpenEmbed()
        stage.act(0f)

        then: "editor panel is open and holds keyboard focus"
        def panel = shell.editorPanel
        panel.isPanelOpen()
        stage.keyboardFocus.is(panel.textArea)
        app.isEditingText()

        when: "navigation shortcuts fire while the editor holds keyboard focus"
        def consumedLeftBracket = app.dispatchKeyDown(Input.Keys.LEFT_BRACKET)
        def consumedRightBracket = app.dispatchKeyDown(Input.Keys.RIGHT_BRACKET)
        altPressed = true
        def consumedAltLeft = app.dispatchKeyDown(Input.Keys.LEFT)
        def consumedAltRight = app.dispatchKeyDown(Input.Keys.RIGHT)
        altPressed = false

        then: "shortcuts yield to the editor and example selection never changes"
        !consumedLeftBracket
        !consumedRightBracket
        !consumedAltLeft
        !consumedAltRight
        shell.selectedExample.id == '06-nested-inline-small'

        when: "user edits the draft with bracket text and positions caret inside"
        def region = shell.editorBridge.controller.activeRegion
        def prefixBytes = originalSource.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8)
        def suffixBytes = originalSource.substring(region.bodySpan.end).getBytes(StandardCharsets.UTF_8)
        def draftV1 = "Edited [bracketed] nested text"
        def draftV2 = "Edited [bracketed] nested text — updated"
        panel.textArea.setText(draftV1)
        panel.textArea.setCursorPosition(10)
        shell.editorBridge.onTextChanged(draftV1, 10, 0f)
        panel.textArea.setText(draftV2)
        panel.textArea.setCursorPosition(18)
        shell.editorBridge.onTextChanged(draftV2, 18, 12f)

        and: "collapses the inline embed and then reopens it"
        assert !shell.currentRender.toggleEmbed(outerEmbed.address)
        def panelOpenWhileCollapsed = panel.isPanelOpen()
        assert shell.currentRender.toggleEmbed(outerEmbed.address)

        then: "draft text, caret, undo history, and keyboard focus survive collapse/reopen"
        !panelOpenWhileCollapsed
        panel.isPanelOpen()
        panel.textArea.text == draftV2
        panel.caretPosition == 18
        stage.keyboardFocus.is(panel.textArea)
        shell.editorBridge.controller.activeDraft.undoStack.canUndo()

        when: "undo and redo step cleanly through the draft history"
        shell.editorBridge.onUndo()
        def afterUndo = panel.textArea.text
        def caretAfterUndo = panel.caretPosition
        shell.editorBridge.onRedo()
        def afterRedo = panel.textArea.text

        then:
        afterUndo == draftV1
        caretAfterUndo == 10
        afterRedo == draftV2

        when: "entering an unclosed quote (accepted by Wti.jjt, caught by fail-closed scanner) and attempting save"
        def badQuoteDraft = 'Broken "unclosed quote'
        panel.textArea.setText(badQuoteDraft)
        shell.editorBridge.onTextChanged(badQuoteDraft, badQuoteDraft.length(), 0f)
        def badQuoteSave = shell.editorBridge.saveActive()

        then: "scanner fails closed, draft is retained verbatim, error banner visible, source & disk stay untouched"
        !badQuoteSave.saved
        badQuoteSave.status == WtiSaveOutcome.Status.REJECTED_STRUCTURAL_MISMATCH
        panel.textArea.text == badQuoteDraft
        panel.errorVisible
        shell.displayedSourceText == originalSource
        !store.exists('06-nested-inline-small')

        when: "entering genuine Wti.jjt malformed syntax (unused token '[[') and attempting save"
        def badSyntaxDraft = 'Broken [[ syntax'
        panel.textArea.setText(badSyntaxDraft)
        shell.editorBridge.onTextChanged(badSyntaxDraft, badSyntaxDraft.length(), 0f)
        def badSyntaxSave = shell.editorBridge.saveActive()

        then: "save refuses with REJECTED_PARSE_FAILURE + WtiDocFailure line/col, draft retained, source & disk untouched"
        !badSyntaxSave.saved
        badSyntaxSave.status == WtiSaveOutcome.Status.REJECTED_PARSE_FAILURE
        badSyntaxSave.failure != null
        badSyntaxSave.failure.line > 0
        panel.textArea.text == badSyntaxDraft
        panel.errorVisible
        panel.errorText.toLowerCase().contains('line')
        shell.displayedSourceText == originalSource
        !store.exists('06-nested-inline-small')

        when: "entering an unbalanced closing brace and attempting save"
        def badBraceDraft = 'escape } out of embed'
        panel.textArea.setText(badBraceDraft)
        shell.editorBridge.onTextChanged(badBraceDraft, badBraceDraft.length(), 0f)
        def badBraceSave = shell.editorBridge.saveActive()

        then: "parser refuses unbalanced closing brace with line/col and keeps the draft intact"
        !badBraceSave.saved
        badBraceSave.status == WtiSaveOutcome.Status.REJECTED_PARSE_FAILURE
        badBraceSave.failure != null
        badBraceSave.failure.line > 0
        panel.textArea.text == badBraceDraft
        panel.errorVisible
        shell.displayedSourceText == originalSource
        !store.exists('06-nested-inline-small')

        when: "fixing draft to valid text (preserving the nested child embed) and saving to disk"
        def finalBody = region.bodyText.replace('Opens directly below', 'Saved nested edit (clean)!')
        assert finalBody != region.bodyText
        panel.textArea.setText(finalBody)
        shell.editorBridge.onTextChanged(finalBody, finalBody.length(), 0f)
        def savedOutcome = shell.editorBridge.saveActive()

        then: "left pane, right pane, and FileWtiDocumentStore carry the saved edit with exact untouched bytes"
        savedOutcome.saved
        !panel.errorVisible
        store.exists('06-nested-inline-small')
        shell.displayedSourceText.contains('Saved nested edit (clean)!')
        def savedSource = shell.displayedSourceText
        Arrays.equals(
                prefixBytes,
                savedSource.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        Arrays.equals(
                suffixBytes,
                savedSource.substring(region.bodySpan.start + finalBody.length()).getBytes(StandardCharsets.UTF_8))

        when: "reopening saved bytes in a brand-new WtiDemoSplitShell instance"
        def freshShell = new WtiDemoSplitShell(catalog, new WtiLegacyDemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(freshShell)
        assert freshShell.selectExample('06-nested-inline-small')
        assert freshShell.reopenSavedDocument()

        then: "reopened document renders the saved text and keeps prefix/suffix bytes byte-for-byte identical"
        freshShell.displayedSourceText == savedSource
        Arrays.equals(
                prefixBytes,
                freshShell.displayedSourceText.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        Arrays.equals(
                suffixBytes,
                freshShell.displayedSourceText.substring(region.bodySpan.start + finalBody.length()).getBytes(StandardCharsets.UTF_8))
    }

    def "editing duplicate sibling ~1 in example 09 leaves sibling ~2 byte-for-byte intact and vice versa"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()
        def store = new InMemoryWtiDocumentStore()
        def shell = new WtiDemoSplitShell(catalog, new WtiLegacyDemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(shell)
        assert shell.selectExample('09-empty-and-duplicate-embeds')
        def original = shell.displayedSourceText
        def controller = shell.editorBridge.controller
        def first = controller.currentRegions.regions.find { it.docPath.toString().endsWith('/same~1') }
        def second = controller.currentRegions.regions.find { it.docPath.toString().endsWith('/same~2') }
        assert first != null && second != null
        def secondBytesBefore = second.bodySpan.extract(original).getBytes(StandardCharsets.UTF_8)

        when: "edit and save only sibling ~1"
        assert shell.editEmbed(first.address)
        def newFirstBody = '\n  Only sibling one changed.\n'
        shell.editorPanel.textArea.setText(newFirstBody)
        shell.editorBridge.onTextChanged(newFirstBody, newFirstBody.length(), 0f)
        def save1 = shell.editorBridge.saveActive()

        then: "sibling ~2 is byte-for-byte identical"
        save1.saved
        def afterFirst = shell.displayedSourceText
        def secondAfterFirst = controller.currentRegions.regions.find { it.docPath.toString().endsWith('/same~2') }
        Arrays.equals(
                secondBytesBefore,
                secondAfterFirst.bodySpan.extract(afterFirst).getBytes(StandardCharsets.UTF_8))
        afterFirst.contains('Only sibling one changed.')

        when: "edit and save only sibling ~2"
        def firstBytesBeforeSecond = controller.currentRegions.regions
                .find { it.docPath.toString().endsWith('/same~1') }.bodySpan.extract(afterFirst)
                .getBytes(StandardCharsets.UTF_8)
        assert shell.editEmbed(secondAfterFirst.address)
        def newSecondBody = '\n  Only sibling two changed.\n'
        shell.editorPanel.textArea.setText(newSecondBody)
        shell.editorBridge.onTextChanged(newSecondBody, newSecondBody.length(), 0f)
        def save2 = shell.editorBridge.saveActive()

        then: "sibling ~1 stays byte-for-byte identical"
        save2.saved
        def afterSecond = shell.displayedSourceText
        def firstAfterSecond = controller.currentRegions.regions.find { it.docPath.toString().endsWith('/same~1') }
        Arrays.equals(
                firstBytesBeforeSecond,
                firstAfterSecond.bodySpan.extract(afterSecond).getBytes(StandardCharsets.UTF_8))
        afterSecond.contains('Only sibling two changed.')
    }

    def "CRLF, mixed endings, and Latin-1 UTF-8 outside the edited embed stay byte-for-byte identical on save and reopen"() {
        given:
        def source = "Caf\u00e9 header\r\nIntro (Note)<-{old \u00fc text} tail\nEnd na\u00efve\r\n"
        def entry = new WtiExampleEntry(
                'crlf-doc',
                'CRLF Mixed',
                'M2',
                'WTI-M2',
                WtiFeatureStatus.WORKS,
                'Byte-exact CRLF/UTF-8 splice',
                '',
                '',
                source)
        def catalog = Stub(WtiExampleCatalog) {
            getDialectPin() >> WtiDialectPin.legacyPinned()
            getEntries() >> [entry]
            findById('crlf-doc') >> entry
        }
        def store = new FileWtiDocumentStore(tempDir)
        def shell = new WtiDemoSplitShell(catalog, new WtiLegacyDemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(shell)
        def region = shell.editorBridge.controller.currentRegions.regions[0]
        def prefixBytes = source.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8)
        def suffixBytes = source.substring(region.bodySpan.end).getBytes(StandardCharsets.UTF_8)

        when:
        assert shell.editEmbed(region.address)
        def replacement = "new \u00e9\r\nbody"
        shell.editorPanel.textArea.setText(replacement)
        shell.editorBridge.onTextChanged(replacement, replacement.length(), 0f)
        def outcome = shell.editorBridge.saveActive()
        assert shell.reopenSavedDocument()

        then:
        outcome.saved
        shell.displayedSourceText == "Caf\u00e9 header\r\nIntro (Note)<-{new \u00e9\r\nbody} tail\nEnd na\u00efve\r\n"
        Arrays.equals(
                prefixBytes,
                shell.displayedSourceText.substring(0, region.bodySpan.start).getBytes(StandardCharsets.UTF_8))
        Arrays.equals(
                suffixBytes,
                shell.displayedSourceText.substring(region.bodySpan.start + replacement.length()).getBytes(StandardCharsets.UTF_8))
    }

    def "stale revision save is refused and structural shift drops drafts with explicit warning"() {
        given:
        def docSource = new WtiLegacyDocSource()
        def scanner = new WtiLegacyEmbedSpanScanner()
        def store = new InMemoryWtiDocumentStore()
        def drafts = new WtiRegionDraftStore()
        def controller = new WtiScopedEditController(docSource, scanner, store, drafts)
        def v1 = "Alpha (Item)<-{one} Omega"
        controller.loadDocument('shift-doc', v1)
        def oldRev = controller.currentRevision
        def itemAddr = controller.currentRegions.regions[0].address
        controller.openRegion(itemAddr)
        controller.updateDraft('pending edit', 5, 0f)

        when: "saving with a stale revision"
        def staleOutcome = controller.save('shift-doc@stale')

        then: "refused without losing draft"
        !staleOutcome.saved
        staleOutcome.status == WtiSaveOutcome.Status.REJECTED_STALE_REVISION
        controller.activeDraft.draftText == 'pending edit'

        when: "document shifts structurally by inserting an earlier sibling with the same label"
        def v2 = "Alpha (Item)<-{inserted} (Item)<-{one} Omega"
        controller.loadDocument('shift-doc', v2)

        then: "prior draft is dropped with explicit warning rather than silently reattached"
        controller.lastReconcileWarning != null && !controller.lastReconcileWarning.isEmpty()
        drafts.get(oldRev, itemAddr) == null
        drafts.get(controller.currentRevision, itemAddr) == null
    }

    def "saving a child embed surfaces dropped outer draft warning and overlay clears editor focus"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()
        def store = new InMemoryWtiDocumentStore()
        def shell = new WtiDemoSplitShell(catalog, new WtiLegacyDemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(shell)
        assert shell.selectExample('06-nested-inline-small')
        def regions = shell.editorBridge.controller.currentRegions.regions
        def outerRegion = regions[0]
        def childRegion = regions[1]

        when: "outer embed has an unsaved dirty draft and child embed is saved"
        assert shell.editEmbed(outerRegion.address)
        def outerDraft = outerRegion.bodyText.replace('Opens directly below', 'Unsaved outer draft')
        shell.editorPanel.textArea.setText(outerDraft)
        shell.editorBridge.onTextChanged(outerDraft, outerDraft.length(), 0f)
        assert shell.editEmbed(childRegion.address)
        def childDraft = childRegion.bodyText.replace('While this inner', 'Edited inner')
        shell.editorPanel.textArea.setText(childDraft)
        shell.editorBridge.onTextChanged(childDraft, childDraft.length(), 0f)
        def saveChild = shell.editorBridge.saveActive()

        then: "outer draft warning is surfaced instead of swallowed"
        saveChild.saved
        shell.editorPanel.errorVisible
        shell.editorPanel.errorText.toLowerCase().contains('draft')
        shell.statusMessage.toLowerCase().contains('draft')

        when: "a separate embed overlay opens while the scoped editor has keyboard focus"
        assert shell.selectExample('08-separate-embeds')
        def doc8 = shell.currentRender.document
        def separate = doc8.sections.collectMany { it.rows }.collectMany { it.items }
                .find { it instanceof WtiDocEmbed && !((WtiDocEmbed) it).isInline() } as WtiDocEmbed
        assert separate != null
        assert shell.editEmbed(separate.address)
        assert stage.keyboardFocus.is(shell.editorPanel.textArea)
        shell.overlay.showEmbed(doc8.revision, separate)
        // Also simulate host listener path:
        shell.editorBridge.closeEditor()

        then: "editor panel closes and releases keyboard focus cleanly"
        !shell.editorPanel.isPanelOpen()
        stage.keyboardFocus == null
    }

    def "saving an empty inline embed prunes lastOpenedInlineAddress and disables Edit Open Embed"() {
        given:
        def source = "Header (Note)<-{initial body} tail"
        def entry = new WtiExampleEntry(
                'empty-after-save',
                'Empty After Save',
                'M2',
                'WTI-M2',
                WtiFeatureStatus.WORKS,
                'Disable edit button when saved embed becomes empty',
                '',
                '',
                source)
        def catalog = Stub(WtiExampleCatalog) {
            getDialectPin() >> WtiDialectPin.legacyPinned()
            getEntries() >> [entry]
            findById('empty-after-save') >> entry
        }
        def store = new InMemoryWtiDocumentStore()
        def shell = new WtiDemoSplitShell(catalog, new WtiLegacyDemoRendererAdapter(theme.docStyle), theme, store)
        stage.addActor(shell)
        def region = shell.editorBridge.controller.currentRegions.regions[0]
        assert shell.currentRender.toggleEmbed(region.address)
        assert !shell.editEmbedButton.disabled

        when: "clearing body text and saving so the embed becomes empty and cannot stay open"
        assert shell.editOpenEmbed()
        shell.editorPanel.textArea.setText('')
        shell.editorBridge.onTextChanged('', 0, 0f)
        def saved = shell.editorBridge.saveActive()

        then:
        saved.saved
        shell.editEmbedButton.disabled
        shell.currentRender.openEmbedAddresses.empty
    }

    def "reopenFromStore clears stale lastErrorMessage when no saved document exists"() {
        given:
        def controller = new WtiScopedEditController(
                new WtiLegacyDocSource(),
                new WtiLegacyEmbedSpanScanner(),
                new InMemoryWtiDocumentStore())
        controller.loadDocument('doc-a', 'Hello (Note)<-{body}')
        assert controller.openRegion('missing.addr') == null
        assert !controller.lastErrorMessage.isEmpty()

        when:
        def reopened = controller.reopenFromStore()

        then:
        !reopened
        controller.lastErrorMessage.isEmpty()
    }

    def "zoom shortcuts work while browsing and editing, ignore Alt/plain keys, update label, and survive resize"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()
        def store = new InMemoryWtiDocumentStore()
        def renderer = new WtiLegacyDemoRendererAdapter(theme.docStyle)
        def shell = new WtiDemoSplitShell(catalog, renderer, theme, store)
        stage.addActor(shell)
        def app = new WtiLangDemoApp(catalog, Stub(WtiDemoRendererAdapterFactory), store)
        app.@stage = stage
        app.@shell = shell
        shell.updateZoomLabel(app.uiScale.formatPercentLabel())

        expect:
        shell.zoomResetButton.text.toString() == "100%"

        when: "plain or Ctrl+Alt keys are ignored"
        def plainEq = app.dispatchKeyDown(Input.Keys.EQUALS)
        ctrlPressed = true
        altPressed = true
        def ctrlAltEq = app.dispatchKeyDown(Input.Keys.EQUALS)
        ctrlPressed = false
        altPressed = false

        then:
        !plainEq
        !ctrlAltEq
        shell.zoomResetButton.text.toString() == "100%"

        when: "Ctrl+= zooms in while browsing"
        ctrlPressed = true
        def zoomedIn = app.dispatchKeyDown(Input.Keys.EQUALS)
        ctrlPressed = false

        then:
        zoomedIn
        shell.zoomResetButton.text.toString() == "115%"
        Math.abs((stage.viewport as ScreenViewport).unitsPerPixel - (1.0f / 1.15f)) < 0.001f

        when: "zoom shortcuts still work while editing text in ScopedWtiTextArea"
        assert shell.selectExample('06-nested-inline-small')
        def outerEmbed = firstInlineEmbed(shell.currentRender.document)
        assert shell.currentRender.toggleEmbed(outerEmbed.address)
        assert shell.editOpenEmbed()
        assert app.isEditingText()
        ctrlPressed = true
        def editZoomIn = app.dispatchKeyDown(Input.Keys.PLUS)
        ctrlPressed = false

        then:
        editZoomIn
        shell.zoomResetButton.text.toString() == "125%"

        when: "resize preserves user zoom"
        app.resize(1600, 900)

        then:
        Math.abs(app.effectiveUiScale - 1.25f) < 0.001f
        Math.abs((stage.viewport as ScreenViewport).unitsPerPixel - (1.0f / 1.25f)) < 0.001f

        when: "Ctrl+- zooms out and Ctrl+0 resets"
        ctrlPressed = true
        def zoomedOut = app.dispatchKeyDown(Input.Keys.MINUS)
        def labelAfterOut = shell.zoomResetButton.text.toString()
        def reset = app.dispatchKeyDown(Input.Keys.NUM_0)
        ctrlPressed = false

        then:
        zoomedOut
        labelAfterOut == "115%"
        reset
        shell.zoomResetButton.text.toString() == "100%"
    }

    def "combobox keeps focus after selection and Up/Down arrows step cleanly without wrapping or stealing other shortcuts"() {
        given:
        def catalog = new BuiltInWtiExampleCatalog()
        def store = new InMemoryWtiDocumentStore()
        def renderer = new WtiLegacyDemoRendererAdapter(theme.docStyle)
        def shell = new WtiDemoSplitShell(catalog, renderer, theme, store)
        stage.addActor(shell)
        def entries = catalog.entries
        assert entries.size() >= 3

        when: "selecting an example through the combobox"
        shell.selectBox.setSelected(entries[1])

        then:
        shell.selectedExample.id == entries[1].id
        stage.keyboardFocus.is(shell.selectBox)

        when: "pressing Down and Up while the combobox holds focus"
        def downHandled = stage.keyDown(Input.Keys.DOWN)
        def afterDown = shell.selectedExample.id
        def upHandled = stage.keyDown(Input.Keys.UP)
        def afterUp = shell.selectedExample.id

        then:
        downHandled
        afterDown == entries[2].id
        upHandled
        afterUp == entries[1].id

        when: "clamping at index 0 and at the last index without wrapping"
        assert stage.keyDown(Input.Keys.UP)
        def atFirst = shell.selectedExample.id
        def pastFirstHandled = stage.keyDown(Input.Keys.UP)
        def stillFirst = shell.selectedExample.id
        shell.selectBox.setSelected(entries[entries.size() - 1])
        def pastLastHandled = stage.keyDown(Input.Keys.DOWN)
        def stillLast = shell.selectedExample.id

        then:
        atFirst == entries[0].id
        pastFirstHandled
        stillFirst == entries[0].id
        pastLastHandled
        stillLast == entries[entries.size() - 1].id

        when: "clicking the popup list item (re-selecting index 0 so no ChangeEvent fires) restores focus to selectBox"
        shell.selectBox.setSelected(entries[0])
        stage.setKeyboardFocus(null)
        def listClicks = shell.selectBox.list.listeners.findAll { it instanceof ClickListener }
        assert !listClicks.isEmpty()
        listClicks.each { ClickListener click ->
            click.clicked(new InputEvent(target: shell.selectBox.list, listenerActor: shell.selectBox.list), 0f, 0f)
        }

        then:
        shell.selectedExample.id == entries[0].id
        stage.keyboardFocus.is(shell.selectBox)

        when: "Ctrl or Alt modifiers are held"
        ctrlPressed = true
        def ctrlUp = stage.keyDown(Input.Keys.UP)
        ctrlPressed = false
        altPressed = true
        def altUp = stage.keyDown(Input.Keys.UP)
        altPressed = false

        then:
        !ctrlUp
        !altUp
        shell.selectedExample.id == entries[0].id

        when: "popup ScrollPane is open (has a parent), selectBox listener defers to the popup list"
        stage.addActor(shell.selectBox.scrollPane)
        def popupUpHandled = stage.keyDown(Input.Keys.UP)
        shell.selectBox.scrollPane.remove()

        then:
        !popupUpHandled
        shell.selectedExample.id == entries[0].id

        when: "editor holds keyboard focus, Up/Down do not change the selected example"
        assert shell.selectExample('06-nested-inline-small')
        def outerEmbed = firstInlineEmbed(shell.currentRender.document)
        assert shell.currentRender.toggleEmbed(outerEmbed.address)
        assert shell.editOpenEmbed()
        stage.keyDown(Input.Keys.DOWN)
        stage.keyDown(Input.Keys.UP)

        then:
        shell.selectedExample.id == '06-nested-inline-small'
        stage.keyboardFocus.is(shell.editorPanel.textArea)
    }

    private static WtiDocEmbed firstInlineEmbed(WtiDoc doc) {
        for (WtiDocSection section : doc.sections) {
            for (WtiDocRow row : section.rows) {
                for (WtiDocInline item : row.items) {
                    if (item instanceof WtiDocEmbed && ((WtiDocEmbed) item).isInline()) {
                        return (WtiDocEmbed) item
                    }
                }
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
