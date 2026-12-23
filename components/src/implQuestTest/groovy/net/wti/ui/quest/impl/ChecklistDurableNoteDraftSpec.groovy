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
 * Durable local new-note Composer, on the separate-row-actions panel the
 * LifeQuest board uses. Cancel, a confirmed add, and a save still in flight keep their old meaning.
 */
class ChecklistDurableNoteDraftSpec extends Specification {
    def previousApp, previousGraphics, previousInput
    Skin skin
    Stage stage
    ChecklistTreeView view
    ChecklistTreeView.DurableNotes notes = Mock()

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

    void local(Map<String, ChecklistTreeView.NoteDraft> disk) {
        notes.supportsDurableDrafts() >> true
        notes.load(*_) >> { String r, String m, Consumer done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        notes.loadDraft(*_) >> { String r, String m, Consumer done -> done.accept(disk[m] ?: ChecklistTreeView.NoteDraft.empty()) }
        notes.storeDraft(*_) >> { String r, String m, ChecklistTreeView.NoteDraft value, Consumer done ->
            disk[m] = value
            done.accept(value)
        }
        notes.clearDraft(*_) >> { String r, String m, String version, Consumer done ->
            if (disk[m]?.version == version) disk.remove(m)
            done.accept(disk[m] ?: ChecklistTreeView.NoteDraft.empty())
        }
    }

    def 'typing saves only the local draft; Esc and returning to the row restore its exact lines'() {
        given:
        def disk = [:]
        local(disk)
        open('a', 'member-a')
        press('note-pane-add')

        when:
        type('prefix')
        type('one\ntwo')
        view.act(.15f)
        assert disk.isEmpty()
        assert status() != 'Saving draft on this device.'
        view.act(.25f)
        escape()
        open('b', 'member-b')
        open('a', 'member-a')

        then:
        disk['member-a'].text == 'one\ntwo'
        body().text == 'one\ntwo'
        status() == 'Draft saved on this device.'
        0 * notes.append(*_)
    }

    def 'explicit Save records its attempt then posts once; matching ACK removes only that draft'() {
        given:
        def disk = [:]
        local(disk)
        open('a', 'member-a')
        press('note-pane-add')
        type('prefix')
        type('one\ntwo')

        when:
        press('Save')

        then:
        1 * notes.append('trip', 'member-a', 0L, _, 'one\ntwo', _) >> {
            String root, String member, long revision, String id, String text, Consumer done ->
                assert disk[member].attemptId == id
                done.accept(new ChecklistTreeView.NoteResult(1L, [new ChecklistTreeView.NoteItem(id, 1L, text)], null, id))
        }
        !disk.containsKey('member-a')
    }

    def 'switch flushes latest text immediately without waiting for quiet timer'() {
        given:
        def disk = [:]
        local(disk)
        open('a', 'member-a')
        press('note-pane-add')
        type('early')
        type('latest')
        assert disk.isEmpty()

        when:
        open('b', 'member-b')

        then:
        disk['member-a'].text == 'latest'
        0 * notes.append(*_)
    }

    def 'failed local persistence never reports Draft saved and explicit Save posts nothing'() {
        given:
        notes.supportsDurableDrafts() >> true
        notes.load(*_) >> { String r, String m, Consumer done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        notes.loadDraft(*_) >> { String r, String m, Consumer done -> done.accept(ChecklistTreeView.NoteDraft.empty()) }
        notes.storeDraft(*_) >> { String r, String m, ChecklistTreeView.NoteDraft value, Consumer done ->
            done.accept(ChecklistTreeView.NoteDraft.unavailable())
        }
        open('a', 'member-a')
        press('note-pane-add')
        type('keep me')
        view.act(.4f)
        assert status() == 'Draft is not saved on this device.'

        when:
        press('Save')

        then:
        status() == 'Draft could not be saved locally; nothing was posted.'
        body().text == 'keep me'
        0 * notes.append(*_)
    }

    @spock.util.environment.RestoreSystemProperties
    def 'the compact field starts small, grows in use, and stays ready after a save'() {
        given:
        System.setProperty('lifequest.practice.noteEditorFirst', 'true')
        def disk = [:]
        local(disk)
        view.setSize(320, 600)
        def settle = { view.act(0f); view.validate(); body().parent.validate() }

        when:
        open('a', 'member-a'); settle()
        def small = [body().parent.width, body().parent.height]

        then:
        stage.keyboardFocus == null && !find('Save note') && !find('Help')
        small[1] < 60

        when:
        stage.setKeyboardFocus(body()); settle()

        then:
        body().parent.width == small[0] && body().parent.height > small[1]
        find('Help')

        when:
        def dot = find('quest-note-dot') as DraftDot
        def unedited = dot.color.a
        type('first')
        def changed = dot.color.cpy()
        view.act(.4f)
        def kept = dot.color.cpy()
        view.act(4f)

        then: 'brown while it is unsaved, green once kept, then gone, and no word that could look posted'
        unedited == 0f
        changed == DraftDot.CHANGED
        [kept.r, kept.g, kept.b] == [DraftDot.KEPT.r, DraftDot.KEPT.g, DraftDot.KEPT.b] && kept.a > 0f
        dot.color.a == 0f
        !find('quest-note-status')
        !actors(view).any { it instanceof Label && it.text.toString() in ['Saved', 'Wait'] }

        when:
        type('first note')

        then:
        !find('quest-note-status')

        when:
        press('Save note'); settle()

        then:
        1 * notes.append('trip', 'member-a', 0L, _, 'first note', _) >> {
            String root, String member, long revision, String id, String text, Consumer done ->
                done.accept(new ChecklistTreeView.NoteResult(1L, [new ChecklistTreeView.NoteItem('old', 1L, 'old'),
                                                                  new ChecklistTreeView.NoteItem(id, 1L, text)], null, id))
        }
        body().text == '' && !body().disabled && stage.keyboardFocus.is(body())
        actors(view).count { it.name == 'note-divider' } == 1

        when:
        escape(); settle()

        then:
        stage.keyboardFocus == null && body().parent.width == small[0]
    }

    @spock.util.environment.RestoreSystemProperties
    def 'a save that finishes after the user moved on does not take focus back'() {
        given:
        System.setProperty('lifequest.practice.noteEditorFirst', 'true')
        local([:])
        Consumer reply = null
        String attempt = null
        open('a', 'member-a')
        stage.setKeyboardFocus(body())
        type('note')
        def elsewhere = find('goal:trip')

        when:
        press('Save note')
        stage.setKeyboardFocus(elsewhere)
        reply.accept(new ChecklistTreeView.NoteResult(1L, [new ChecklistTreeView.NoteItem(attempt, 1L, 'note')], null, attempt))

        then:
        1 * notes.append(*_) >> { args -> reply = args[5] as Consumer; attempt = args[3] }
        stage.keyboardFocus.is(elsewhere)
    }

    @spock.util.environment.RestoreSystemProperties
    def 'the word bubble puts the cursor in the comment field, after a kept draft and above saved comments'() {
        given:
        System.setProperty('lifequest.practice.noteEditorFirst', 'true')
        Consumer draft = null
        notes.supportsDurableDrafts() >> true
        notes.loadDraft(*_) >> { String r, String m, Consumer done -> draft = done }
        notes.load(*_) >> { String r, String m, Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [new ChecklistTreeView.NoteItem('old', 1L, 'old')], null))
        }

        when:
        press('comments:task:a')

        then: 'the field takes no typing until the draft is read'
        body().disabled && stage.keyboardFocus == null

        when:
        draft.accept(new ChecklistTreeView.NoteDraft('v1', 'half', null, null, null))

        then:
        stage.keyboardFocus.is(body())
        body().text == 'half' && body().cursorPosition == 4
        (find('quest-note-dot') as DraftDot).color.a == 0f
    }

    @spock.util.environment.RestoreSystemProperties
    def 'discarding a draft leaves no dot'() {
        given:
        System.setProperty('lifequest.practice.noteEditorFirst', 'true')
        local([:])
        open('a', 'member-a')
        stage.setKeyboardFocus(body())
        type('note')
        def dot = find('quest-note-dot') as DraftDot

        when:
        press('Cancel')

        then:
        dot.color.a == 0f
    }
}
