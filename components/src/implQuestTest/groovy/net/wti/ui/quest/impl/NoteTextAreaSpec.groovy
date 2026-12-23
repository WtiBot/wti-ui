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

    def 'raw selection context receives exact text and range without moving focus, caret or scroll'() {
        given:
        def requests = []
        def field = mount('First\nSecond')
        field.setSelection(2, 9)
        def cursor = field.cursorPosition
        def point = field.localToStageCoordinates(new Vector2(12f, (field.height - 10f) as float))
        stage.scrollFocus = field.viewport()
        field.setSelectionContext { requests << it }

        when:
        stage.touchDown(point.x as int, point.y as int, 0, Input.Buttons.RIGHT)

        then:
        requests.empty
        field.cursorPosition == cursor
        field.selection == 'rst\nSec'

        when:
        stage.touchUp(point.x as int, point.y as int, 0, Input.Buttons.RIGHT)
        stage.keyDown(Input.Keys.MENU)

        then:
        requests.size() == 2
        requests.every {
            it.source == 'First\nSecond' && it.start == 2 && it.end == 9 && it.text() == 'rst\nSec'
        }
        field.cursorPosition == cursor
        field.selection == 'rst\nSec'
        stage.keyboardFocus.is(field)
        stage.scrollFocus.is(field.viewport())
    }

    def 'selection drift, drag, cancellation, disabled and default editors never request the action'() {
        given:
        def requests = []
        def field = mount('First\nSecond')
        def point = field.localToStageCoordinates(new Vector2(12f, (field.height - 10f) as float))
        int x = point.x as int, y = point.y as int
        field.setSelection(0, 3)

        when: 'no callback is registered, then no text is selected'
        stage.keyDown(Input.Keys.MENU)
        field.setSelectionContext { requests << it }
        field.clearSelection()
        stage.keyDown(Input.Keys.MENU)

        and: 'a gesture drags away and returns, or its selection changes before release'
        field.setSelection(0, 3)
        stage.touchDown(x, y, 0, Input.Buttons.RIGHT)
        stage.touchDragged(x + 20, y, 0)
        stage.touchUp(x, y, 0, Input.Buttons.RIGHT)
        stage.touchDown(x, y, 0, Input.Buttons.RIGHT)
        field.setSelection(1, 4)
        stage.touchUp(x, y, 0, Input.Buttons.RIGHT)

        and: 'a captured gesture is cancelled, or the editor is disabled'
        stage.touchDown(x, y, 0, Input.Buttons.RIGHT)
        stage.cancelTouchFocus()
        stage.touchUp(x, y, 0, Input.Buttons.RIGHT)
        field.disabled = true
        stage.keyDown(Input.Keys.MENU)

        then:
        requests.empty
        field.text == 'First\nSecond'
    }

    def 'the snapshot uses UTF-16 without splitting surrogate pairs or CRLF'() {
        given:
        def raw = 'A🚀\r\nB'

        when:
        def snapshot = NoteTextArea.snapshotSelection(raw, 5, 1)

        then:
        snapshot.source.is(raw)
        snapshot.start == 1
        snapshot.end == 5
        snapshot.text() == '🚀\r\n'
        NoteTextArea.snapshotSelection(raw, 1, 2) == null
        NoteTextArea.snapshotSelection(raw, 1, 4) == null
        NoteTextArea.snapshotSelection(raw, 0, 0) == null
    }
}
