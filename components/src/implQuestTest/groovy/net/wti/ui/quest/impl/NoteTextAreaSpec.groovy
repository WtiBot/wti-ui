package net.wti.ui.quest.impl

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.controls.focus.HoverScrollFocus
import spock.lang.Specification

class NoteTextAreaSpec extends Specification {
    def previousApp = Gdx.app
    def previousGraphics = Gdx.graphics
    def previousInput = Gdx.input
    Skin skin = new Skin()
    Stage stage
    ScrollPane board

    def setup() {
        Gdx.app = Stub(Application) { getType() >> Application.ApplicationType.HeadlessDesktop }
        Gdx.graphics = Stub(Graphics) { getWidth() >> 640; getHeight() >> 480 }
        Gdx.input = Stub(Input)
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        font.data.lineHeight = 20f
        font.data.capHeight = 16f
        font.data.down = -20f
        font.data.spaceXadvance = 8f
        (32..126).each { code ->
            font.data.setGlyph(code, new BitmapFont.Glyph(id: code, xadvance: 8, width: 8, height: 16))
        }
        skin.add('default', new TextField.TextFieldStyle(font, Color.WHITE, null, null, null))
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(width, height)
                setScreenBounds(0, 0, width, height)
            }
        }
        stage = new Stage(viewport, Stub(Batch)) {
            @Override Vector2 screenToStageCoordinates(Vector2 point) { point }
        }
    }

    def cleanup() {
        stage?.dispose()
        Gdx.input = previousInput
        Gdx.graphics = previousGraphics
        Gdx.app = previousApp
    }

    private NoteTextArea mount(String text) {
        def field = new NoteTextArea(text, skin)
        def content = new Table()
        content.add(field.viewport()).growX().minWidth(0).minHeight(80).row()
        content.add().height(600)
        board = new ScrollPane(content)
        board.setScrollingDisabled(true, false)
        board.setSize(320, 280)
        HoverScrollFocus.attach(board)
        stage.addActor(board)
        stage.setKeyboardFocus(field)
        board.validate()
        field
    }

    def 'raw WTI source survives opening, editing, and reopening with a limited font'() {
        given:
        def original = "++Notes++\r\n\t// café\r\nOpen (Child)<-{ text }\r\n"
        def field = mount(original)

        expect:
        field.text == original

        when:
        def changed = original.replace(" text ", " revised ")
        field.text = changed
        def reopened = new NoteTextArea(field.text, skin)

        then:
        reopened.text == changed
    }

    def 'the note editor grows with wrapped lines, caps its viewport and shrinks without changing the draft'() {
        given:
        def field = mount('')
        def pane = field.viewport()
        def initial = pane.height
        def draft = 'word ' * 40

        when:
        field.text = draft
        board.validate()
        def expanded = pane.height

        then:
        expanded > initial
        pane.maxY == 0

        when:
        board.setWidth(160)
        board.validate()

        then:
        expanded < pane.height && pane.height <= board.height - 48
        pane.maxY > 0
        field.text == draft

        when:
        field.text = 'short'
        board.validate()

        then:
        pane.height == initial
        pane.maxY == 0
    }

    def 'a long saved note scrolls independently and caret navigation follows the text again'() {
        given:
        def saved = (1..24).collect { "Line $it" }.join('\n')
        def field = mount(saved)
        def pane = field.viewport()
        field.setSelection(0, 4)

        when:
        field.fire(new InputEvent(type: InputEvent.Type.enter, pointer: -1))
        stage.scrolled(0, 1)

        then:
        pane.getScrollY() > 0
        board.getScrollY() == 0
        field.selection == 'Line'
        stage.keyboardFocus.is(field)

        when:
        stage.keyDown(Input.Keys.DOWN)
        stage.keyUp(Input.Keys.DOWN)
        field.act(0f)

        then:
        field.cursorLine == 1
        pane.getScrollY() <= field.style.font.lineHeight

        when:
        field.setCursorPosition(saved.length())
        field.act(0f)

        then:
        field.cursorLine == 23
        pane.getScrollY() == pane.maxY

        when:
        field.fire(new InputEvent(type: InputEvent.Type.exit, pointer: -1))
        stage.scrolled(0, -1)

        then:
        stage.scrollFocus.is(board)
        pane.getScrollY() == pane.maxY

        when:
        stage.scrolled(0, 1)

        then:
        board.getScrollY() > 0
        field.text == saved
        stage.keyboardFocus.is(field)
    }

    def 'the hint of a focused empty field leaves the color of the shared font alone'() {
        given:
        def field = mount('')
        field.messageText = 'Add comment'
        field.collapsed = true
        stage.keyboardFocus = field
        def font = field.style.font
        font.setColor(0.2f, 0.4f, 0.6f, 1f)

        when:
        field.draw(Stub(Batch) { getColor() >> new Color(Color.WHITE) }, 0.5f)

        then:
        font.color == new Color(0.2f, 0.4f, 0.6f, 1f)
    }
}
