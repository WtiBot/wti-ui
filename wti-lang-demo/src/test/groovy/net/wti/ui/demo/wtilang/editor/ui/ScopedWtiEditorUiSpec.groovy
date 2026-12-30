package net.wti.ui.demo.wtilang.editor.ui

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.List as GdxList
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.Clipboard
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.components.wti.doc.WtiDocPath
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.editor.WtiEditableRegion
import net.wti.ui.demo.wtilang.editor.WtiSourceSpan
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme
import spock.lang.Specification

/// Headless Spock specification for {@link ScopedWtiTextArea} and {@link WtiScopedEditorPanel}.
class ScopedWtiEditorUiSpec extends Specification {

    private final Application oldApp = Gdx.app
    private final Graphics oldGraphics = Gdx.graphics
    private final Input oldInput = Gdx.input

    private boolean ctrlPressed
    private boolean shiftPressed
    private Stage stage
    private WtiDemoShellTheme theme
    private WtiScopedEditorPanel.Listener listener

    void setup() {
        ctrlPressed = false
        shiftPressed = false
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
            getClipboard() >> Stub(Clipboard)
        }
        Gdx.graphics = Stub(Graphics) {
            getWidth() >> 800
            getHeight() >> 600
        }
        Gdx.input = Stub(Input) {
            isKeyPressed(_ as Integer) >> { int keycode ->
                if (keycode == Input.Keys.CONTROL_LEFT || keycode == Input.Keys.CONTROL_RIGHT) {
                    return ctrlPressed
                }
                if (keycode == Input.Keys.SHIFT_LEFT || keycode == Input.Keys.SHIFT_RIGHT) {
                    return shiftPressed
                }
                return false
            }
        }
        theme = headlessTheme()
        listener = Mock(WtiScopedEditorPanel.Listener)

        def viewport = new ScreenViewport() {
            @Override
            void update(int width, int height, boolean centerCamera) {
                setWorldSize(width, height)
                setScreenBounds(0, 0, width, height)
            }
        }
        stage = new Stage(viewport, Stub(Batch)) {
            @Override
            Vector2 screenToStageCoordinates(Vector2 screenCoords) {
                return screenCoords
            }
        }
    }

    void cleanup() {
        stage?.dispose()
        Gdx.input = oldInput
        Gdx.graphics = oldGraphics
        Gdx.app = oldApp
    }

    def "setOnlyFontChars(false) preserves brackets, UTF-8, and non-BMP emoji"() {
        given:
        def panel = mountPanel(520f, 360f)
        def raw = "[Peek]<-{ café (inline) & naïve }\r\nEmoji: \uD83D\uDE80 \uD83D\uDE00 — •"
        def region = sampleRegion("Notes", raw)

        when:
        panel.showRegion(region, raw, raw.length(), 0f, false, false, false, null)

        then:
        def field = TextField.getDeclaredField("onlyFontChars")
        field.setAccessible(true)
        !field.getBoolean(panel.textArea)
        panel.textArea.text == raw
        panel.caretPosition == raw.length()
        0 * listener.onTextChanged(_, _, _)
    }

    def "showRegion and setEditorContent restore exact text, caret, and scrollY without spurious onTextChanged"() {
        given:
        def panel = mountPanel(460f, 360f)
        def longDraft = (1..30).collect { "Line $it with sample content" }.join("\n")
        def region = sampleRegion("LongSection", longDraft)

        when:
        panel.showRegion(region, longDraft, 38, 64f, true, true, false, null)

        then:
        panel.isPanelOpen()
        panel.textArea.text == longDraft
        panel.caretPosition == 38
        Math.abs(panel.viewportScrollY - 64f) <= 0.5f
        panel.dirty
        panel.headerText.contains("LongSection")
        panel.headerText.contains(region.docPath.toString())
        panel.headerText.endsWith("*")
        0 * listener.onTextChanged(_, _, _)

        when: "programmatic update replaces draft for undo/redo/reopen"
        def updated = longDraft.replace("Line 1", "Line One")
        panel.setEditorContent(updated, 12, 20f)

        then:
        panel.textArea.text == updated
        panel.caretPosition == 12
        Math.abs(panel.viewportScrollY - 20f) <= 0.5f
        0 * listener.onTextChanged(_, _, _)

        when: "user actually types inside the focused editor"
        panel.focusEditor()
        stage.keyTyped('!' as char)

        then:
        1 * listener.onTextChanged({ String t -> t.contains("!") }, _, _)
    }

    def "shortcut test seam and Stage keyDown dispatch Ctrl+Z, Ctrl+Shift+Z, Ctrl+Y, Ctrl+S, and Esc without intercepting brackets or plain typing"() {
        given:
        def panel = mountPanel(520f, 360f)
        def region = sampleRegion("Shortcuts", "alpha")
        panel.showRegion(region, "alpha", 5, 0f, false, true, true, null)
        panel.focusEditor()

        when: "exercising handleShortcutKey directly for all editor shortcuts"
        def undoHandled = panel.textArea.handleShortcutKey(Input.Keys.Z, true, false)
        def redoShiftZHandled = panel.textArea.handleShortcutKey(Input.Keys.Z, true, true)
        def redoYHandled = panel.textArea.handleShortcutKey(Input.Keys.Y, true, false)
        def saveHandled = panel.textArea.handleShortcutKey(Input.Keys.S, true, false)
        def escHandled = panel.textArea.handleShortcutKey(Input.Keys.ESCAPE, false, false)

        then:
        undoHandled
        redoShiftZHandled
        redoYHandled
        saveHandled
        escHandled
        1 * listener.onUndo()
        2 * listener.onRedo()
        1 * listener.onSave()
        1 * listener.onCloseEditor()

        when: "brackets and plain typing keys are tested"
        def leftBracket = panel.textArea.handleShortcutKey(Input.Keys.LEFT_BRACKET, false, false)
        def rightBracket = panel.textArea.handleShortcutKey(Input.Keys.RIGHT_BRACKET, false, false)
        def plainZ = panel.textArea.handleShortcutKey(Input.Keys.Z, false, false)
        def plainY = panel.textArea.handleShortcutKey(Input.Keys.Y, false, false)
        def plainS = panel.textArea.handleShortcutKey(Input.Keys.S, false, false)
        def plainA = panel.textArea.handleShortcutKey(Input.Keys.A, false, false)

        then:
        !leftBracket
        !rightBracket
        !plainZ
        !plainY
        !plainS
        !plainA
        0 * listener.onUndo()
        0 * listener.onRedo()
        0 * listener.onSave()
        0 * listener.onCloseEditor()

        when: "typing brackets via Stage actually inserts them into TextArea"
        stage.keyTyped('[' as char)
        stage.keyTyped(']' as char)

        then:
        panel.textArea.text == "alpha[]"

        when: "Ctrl+S arrives via Stage.keyDown"
        ctrlPressed = true
        def stageSave = stage.keyDown(Input.Keys.S)
        ctrlPressed = false

        then:
        stageSave
        1 * listener.onSave()
    }

    def "error banner displays exact line:col message and collapses to zero height when cleared"() {
        given:
        def panel = mountPanel(520f, 360f)
        def region = sampleRegion("ParseErr", "broken {")
        panel.showRegion(region, "broken {", 0, 0f, true, false, false, null)
        panel.validate()
        def baseHeight = panel.prefHeight

        when:
        panel.showError("Parse failed at line 4:12 - Unexpected closing brace")
        panel.validate()
        def errorHeight = panel.prefHeight

        then:
        panel.isErrorVisible()
        panel.errorText == "Parse failed at line 4:12 - Unexpected closing brace"
        errorHeight > baseHeight

        when:
        panel.clearError()
        panel.validate()

        then:
        !panel.isErrorVisible()
        panel.errorText == ""
        panel.prefHeight == baseHeight

        when: "showError receives null or blank string"
        panel.showError("Temporary warning")
        panel.showError("   ")

        then:
        !panel.isErrorVisible()
        panel.errorText == ""
    }

    def "focusEditor sets keyboard focus on ScopedWtiTextArea and hidePanel clears focus and collapses panel"() {
        given:
        def panel = mountPanel(500f, 360f)
        def region = sampleRegion("FocusTarget", "draft text")

        expect:
        !panel.isPanelOpen()
        !panel.visible
        panel.getTouchable() == Touchable.disabled
        panel.prefHeight == 0f

        when:
        panel.showRegion(region, "draft text", 3, 0f, true, false, false, null)
        panel.focusEditor()

        then:
        panel.isPanelOpen()
        panel.visible
        panel.getTouchable() == Touchable.enabled
        panel.prefHeight > 0f
        stage.keyboardFocus.is(panel.textArea)

        when:
        panel.hidePanel()

        then:
        !panel.isPanelOpen()
        !panel.visible
        panel.getTouchable() == Touchable.disabled
        panel.prefHeight == 0f
        stage.keyboardFocus == null
        panel.textArea.text == "draft text"
    }

    def "Undo and Redo buttons reflect updateUndoRedoState and guard disabled clicks"() {
        given:
        def panel = mountPanel(520f, 360f)
        def region = sampleRegion("History", "body")
        panel.showRegion(region, "body", 0, 0f, false, false, false, null)

        expect:
        panel.undoButton.disabled
        panel.redoButton.disabled
        !panel.dirty
        panel.headerText.endsWith("Saved")

        when: "clicking disabled Undo and Redo does nothing"
        clickButton(panel.undoButton)
        clickButton(panel.redoButton)

        then:
        0 * listener.onUndo()
        0 * listener.onRedo()

        when:
        panel.updateUndoRedoState(true, true, true)
        clickButton(panel.undoButton)
        clickButton(panel.redoButton)
        clickButton(panel.saveButton)
        clickButton(panel.reopenButton)
        clickButton(panel.closeButton)

        then:
        !panel.undoButton.disabled
        !panel.redoButton.disabled
        panel.dirty
        panel.headerText.endsWith("*")
        1 * listener.onUndo()
        1 * listener.onRedo()
        1 * listener.onSave()
        1 * listener.onReopen()
        1 * listener.onCloseEditor()
    }

    def "ScopedWtiTextArea bounds height to 4..12 rows, bubbles wheel scroll at limits, and stops left touchDown"() {
        given:
        def panel = new WtiScopedEditorPanel(theme, listener)
        def content = new Table()
        content.add(panel).growX().minWidth(0f).row()
        content.add().height(600f)
        def outerPane = new ScrollPane(content, theme.scrollPane)
        outerPane.setScrollingDisabled(true, false)
        outerPane.setSize(360f, 340f)
        stage.addActor(outerPane)
        def region = sampleRegion("Scrollable", "short")
        panel.showRegion(region, "short", 0, 0f, false, false, false, null)
        outerPane.validate()
        def viewport = panel.textArea.viewport
        def minViewportHeight = viewport.height

        when: "text grows beyond MAX_ROWS (12)"
        def manyLines = (1..25).collect { "Line $it" }.join("\n")
        panel.setEditorContent(manyLines, 0, 0f)
        outerPane.validate()

        then:
        viewport.height > minViewportHeight
        viewport.maxY > 0f

        when: "hovering claims scroll focus and scrolling down consumes within viewport"
        panel.textArea.fire(new InputEvent(type: InputEvent.Type.enter, pointer: -1))
        stage.scrolled(0f, 1f)

        then:
        stage.scrollFocus.is(viewport)
        viewport.getScrollY() > 0f
        outerPane.getScrollY() == 0f

        when: "scrolling back above top limit bubbles excess motion to outer ScrollPane"
        viewport.setScrollY(0f)
        viewport.updateVisualScroll()
        outerPane.setScrollY(40f)
        outerPane.updateVisualScroll()
        stage.scrolled(0f, -1f)

        then:
        outerPane.getScrollY() < 40f

        when: "exiting restores outer ScrollPane as scroll focus"
        panel.textArea.fire(new InputEvent(type: InputEvent.Type.exit, pointer: -1))

        then:
        stage.scrollFocus.is(outerPane)

        when: "left touchDown hits the text area"
        def parentSawTouch = false
        outerPane.addListener(new InputListener() {
            @Override
            boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                parentSawTouch = true
                return false
            }
        })
        def touchEvent = new InputEvent(
                type: InputEvent.Type.touchDown,
                pointer: 0,
                button: Input.Buttons.LEFT)
        panel.textArea.fire(touchEvent)

        then:
        touchEvent.stopped
        !parentSawTouch
    }

    private WtiScopedEditorPanel mountPanel(float width, float height) {
        def panel = new WtiScopedEditorPanel(theme, listener)
        panel.setSize(width, height)
        stage.addActor(panel)
        panel.validate()
        return panel
    }

    private static WtiEditableRegion sampleRegion(String label, String bodyText) {
        def prefix = "(${label})<-{"
        def full = prefix + bodyText + "}"
        def outerSpan = new WtiSourceSpan(0, full.length())
        def bodySpan = new WtiSourceSpan(prefix.length(), prefix.length() + bodyText.length())
        def docPath = WtiDocPath.parse("doc1/" + WtiDocPath.encode(label))
        return new WtiEditableRegion(
                "doc1",
                "rev-1",
                "0.0",
                docPath,
                label,
                true,
                true,
                outerSpan,
                bodySpan,
                bodyText)
    }

    private static void clickButton(TextButton button) {
        def clicks = button.listeners.findAll { it instanceof ClickListener }
        assert !clicks.isEmpty()
        clicks.each { ClickListener click ->
            click.clicked(new InputEvent(target: button, listenerActor: button), 0f, 0f)
        }
    }

    /// Shared by headless Scene2D editor specifications.
    static WtiDemoShellTheme headlessTheme() {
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
        // Populate glyph metrics after constructing BitmapFont so load()/setGlyphRegion()
        // never dereferences a null GL Texture in headless unit tests.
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
                font,
                Color.WHITE,
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable())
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
