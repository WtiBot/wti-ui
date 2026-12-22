package net.wti.ui.quest.impl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import net.wti.quest.api.ChecklistSnapshot
import spock.lang.Specification

import java.util.function.Consumer

/**
 * R022: a new-note draft survives Esc and switching to another row's notes, on the separate-row-actions panel the
 * LifeQuest board uses. Cancel, a confirmed add, and a save still in flight keep their old meaning.
 */
class ChecklistNoteDraftSpec extends Specification {
    def previousApp, previousGraphics, previousInput
    Skin skin
    Stage stage
    ChecklistTreeView view
    ChecklistTreeView.Notes notes = Mock()

    def setup() {
        previousApp = Gdx.app; previousGraphics = Gdx.graphics; previousInput = Gdx.input
        Gdx.app = Stub(com.badlogic.gdx.Application) { getType() >> com.badlogic.gdx.Application.ApplicationType.HeadlessDesktop }
        Gdx.graphics = Stub(com.badlogic.gdx.Graphics) { getWidth() >> 320; getHeight() >> 600 }
        Gdx.input = null
        skin = new Skin()
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        font.data.lineHeight = 18f; font.data.capHeight = 14f; font.data.down = -18f; font.data.spaceXadvance = 8f
        (32..126).each { code ->
            def glyph = new BitmapFont.Glyph(); glyph.id = code; glyph.xadvance = 8; glyph.width = 8; glyph.height = 14
            font.data.setGlyph(code, glyph)
        }
        skin.add('default', new Label.LabelStyle(font, null))
        skin.add('default', new TextButton.TextButtonStyle(null, null, null, font))
        skin.add('default', new CheckBox.CheckBoxStyle(null, null, font, null))
        skin.add('default', new ScrollPane.ScrollPaneStyle())
        skin.add('default', new TextTooltip.TextTooltipStyle(skin.get(Label.LabelStyle), null))
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(skin.get(Label.LabelStyle), null))
        skin.add('default', new TextField.TextFieldStyle(font, com.badlogic.gdx.graphics.Color.WHITE, null, null, null))
        // Skin-owned toolbar icons, so the panel never draws its fallback Pixmaps (no natives in a unit test).
        NoteToolbarIcon.Kind.values().each { kind ->
            skin.add('lifequest-note-toolbar-' + kind.name(), new TextureRegionDrawable(new TextureRegion()), TextureRegionDrawable)
        }
        def viewport = new com.badlogic.gdx.utils.viewport.ScreenViewport() {
            @Override void update(int width, int height, boolean center) { setWorldSize(width, height); setScreenBounds(0, 0, width, height) }
        }
        stage = new Stage(viewport, Stub(com.badlogic.gdx.graphics.g2d.Batch))
        view = new ChecklistTreeView(skin, { }, notes, true)
        def root = new ChecklistSnapshot.Entry('trip', 'trip-live', 'Trip', null, 1, null, false, false)
        def a = new ChecklistSnapshot.Entry('a', 'live-a', 'Pack', null, 1, null, false, false, 'member-a')
        def b = new ChecklistSnapshot.Entry('b', 'live-b', 'Book', null, 1, null, false, false, 'member-b')
        view.setGoal('trip', new ChecklistSnapshot(root, [a, b], true))
        stage.addActor(view)
    }

    def cleanup() {
        stage.dispose()
        Gdx.app = previousApp; Gdx.graphics = previousGraphics; Gdx.input = previousInput
    }

    static java.util.List actors(Group group) { group.children.toList().collectMany { [it] + (it instanceof Group ? actors(it) : []) } }
    def find(String name) { actors(view).find { it.name == name } }
    void press(String name) { find(name).fire(new ChangeListener.ChangeEvent()) }
    TextArea body() { find('quest-note-text') as TextArea }
    String status() { (find('quest-note-status') as Label)?.text?.toString() }

    void type(String text) {
        def area = body()
        area.text = text
        area.fire(new ChangeListener.ChangeEvent())
    }

    void escape() {
        def event = new InputEvent()
        event.type = InputEvent.Type.keyDown
        event.keyCode = Input.Keys.ESCAPE
        body().fire(event)
    }

    /** Opens a row's notes; the load answers at once with no saved notes. */
    void open(String row, String member) {
        press('open:task:' + row)
    }

    def 'Esc puts the form away but keeps the draft; Add note brings it back as typed'() {
        given:
        notes.load(*_) >> { String r, String m, Consumer done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        open('a', 'member-a')
        press('note-pane-add')
        type('Remember the charger')

        when:
        escape()

        then:
        body() == null // The form is put away...
        status() == 'Draft kept.'

        when:
        press('note-pane-add')

        then:
        body().text == 'Remember the charger' // ...and comes back exactly as typed.
        0 * notes.append(*_)
    }

    def 'switching to another row keeps the draft, and coming back restores it with the form open'() {
        given:
        notes.load(*_) >> { String r, String m, Consumer done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        open('a', 'member-a')
        press('note-pane-add')
        type('Remember the charger')

        when: 'the other row opens, which closes this panel instead of refusing'
        open('b', 'member-b')
        press('note-pane-add')

        then:
        body().text == ''

        when:
        open('a', 'member-a')

        then:
        body().text == 'Remember the charger'
        status() == 'Draft kept.'
        0 * notes.append(*_)
    }

    def 'Esc on an empty form just closes it'() {
        given:
        notes.load(*_) >> { String r, String m, Consumer done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        open('a', 'member-a')
        press('note-pane-add')

        when:
        escape()
        open('b', 'member-b')
        open('a', 'member-a')
        press('note-pane-add')

        then:
        body().text == ''
        status() in [null, '']
    }

    def 'Cancel still discards the draft, so it does not come back'() {
        given:
        notes.load(*_) >> { String r, String m, Consumer done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        open('a', 'member-a')
        press('note-pane-add')
        type('Not this one')

        when:
        press('Cancel')
        open('b', 'member-b')
        open('a', 'member-a')
        press('note-pane-add')

        then:
        body().text == ''
    }

    def 'a confirmed add clears the kept draft'() {
        given:
        notes.load(*_) >> { String r, String m, Consumer done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        open('a', 'member-a')
        press('note-pane-add')
        type('Remember the charger')

        when:
        press('Save')
        open('b', 'member-b')
        open('a', 'member-a')
        press('note-pane-add')

        then:
        1 * notes.append('trip', 'member-a', 0L, _, 'Remember the charger', _) >> {
            String r, String m, long rev, String id, String text, Consumer done ->
                done.accept(new ChecklistTreeView.NoteResult(1L, [new ChecklistTreeView.NoteItem(id, 1L, text)], null, id))
        }
        body().text == ''
    }

    def 'an add still in flight keeps the panel: the other row does not open'() {
        given:
        notes.load(*_) >> { String r, String m, Consumer done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        open('a', 'member-a')
        press('note-pane-add')
        type('Remember the charger')

        when:
        press('Save')
        open('b', 'member-b')

        then:
        1 * notes.append(*_) // Never answers.
        0 * notes.load('trip', 'member-b', _)
        body().text == 'Remember the charger'
        status() == 'Waiting for save…'
    }
}
