package net.wti.ui.quest.impl

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.ui.TextTooltip
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.quest.api.ChecklistSnapshot
import net.wti.quest.api.QuestStatus
import spock.lang.Specification

import java.util.function.Consumer

/** Renaming where the title stands, comments on every quest, and folding, as the LifeQuest board uses them. */
class ChecklistRowEditingSpec extends Specification {
    static final String LONG = 'Carry every one of the blue boxes up to the attic and label them before the weekend starts'
    def previousApp = Gdx.app
    def previousGraphics = Gdx.graphics
    def previousEditor = System.setProperty('lifequest.practice.noteEditorFirst', 'true')
    Skin skin
    Stage stage
    ChecklistTreeView view
    Notes notes = new Notes()

    static class Notes implements ChecklistTreeView.Notes, ChecklistTreeView.CommentSummary {
        Map<String, List<ChecklistTreeView.NoteItem>> saved = [:]
        List<Map> asked = []
        List<String> loads = []

        @Override void load(String root, String member, Consumer<ChecklistTreeView.NoteResult> done) {
            loads << member
            final list = saved[member] ?: []
            done.accept(new ChecklistTreeView.NoteResult(list.size(), list, null))
        }
        @Override void append(String root, String member, long revision, String id, String text,
                              Consumer<ChecklistTreeView.NoteResult> done) {
            saved[member] = [new ChecklistTreeView.NoteItem(id, revision + 1, text)] + (saved[member] ?: [])
            done.accept(new ChecklistTreeView.NoteResult(revision + 1, saved[member], null, id))
        }
        @Override void change(String root, String member, long revision, String id, String target, String text,
                              boolean delete, Consumer<ChecklistTreeView.NoteResult> done) {}
        @Override String rootMember() { '_root' }
        @Override void counts(Map<String, List<String>> members, Consumer<Map<String, Map<String, Integer>>> done) {
            asked << members
            done.accept(members.collectEntries { root, list ->
                [root, list.findAll { saved[it] }.collectEntries { [it, saved[it].size()] }]
            })
        }
    }

    def setup() {
        Gdx.app = Stub(Application) { getType() >> Application.ApplicationType.HeadlessDesktop }
        Gdx.graphics = Stub(Graphics) { getWidth() >> 640; getHeight() >> 900 }
        skin = new Skin()
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        font.data.lineHeight = 18f; font.data.capHeight = 14f; font.data.down = -18f; font.data.spaceXadvance = 8f
        (32..126).each { code ->
            font.data.setGlyph(code, new BitmapFont.Glyph(id: code, xadvance: 8, width: 8, height: 14))
        }
        skin.add('default', new Label.LabelStyle(font, null))
        skin.add('default', new TextButton.TextButtonStyle(null, null, null, font))
        skin.add('default', new CheckBox.CheckBoxStyle(null, null, font, null))
        skin.add('default', new ScrollPane.ScrollPaneStyle())
        skin.add('default', new TextField.TextFieldStyle(font, Color.WHITE, null, null, null))
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(skin.get(Label.LabelStyle), null))
        NoteToolbarIcon.Kind.values().each { skin.add('lifequest-note-toolbar-' + it.name(), new TextureRegionDrawable()) }
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(width, height); setScreenBounds(0, 0, width, height)
            }
        }
        stage = new Stage(viewport, Stub(Batch))
        view = new ChecklistTreeView(skin, {}, notes, true)
        view.setUncheck {}
        view.setSize(640, 900)
        stage.addActor(view)
    }

    def cleanup() {
        stage?.dispose()
        Gdx.app = previousApp
        Gdx.graphics = previousGraphics
        if (previousEditor == null) System.clearProperty('lifequest.practice.noteEditorFirst')
        else System.setProperty('lifequest.practice.noteEditorFirst', previousEditor)
    }

    static entry(String id, int depth = 0, QuestStatus status = null, String title = null) {
        new ChecklistSnapshot.Entry(id, "live-$id", title ?: "Item $id", null, 1, status, false, status == null,
                "m-$id", depth, false, status == QuestStatus.FINISHED ? 5L : null)
    }
    static goal(String title, List entries) {
        new ChecklistSnapshot(new ChecklistSnapshot.Entry('g', 'live-g', title, null, 1, null, false, true), entries, true)
    }
    def find(String name) { view.findActor(name) }
    void press(String name) { find(name).fire(new ChangeListener.ChangeEvent()) }
    void settle() { view.act(.01f); view.validate(); view.validate() }
    Vector2 at(actor) { actor.localToStageCoordinates(new Vector2()) }

    QuestTitleArea editor(String title) {
        def area = new QuestTitleArea(skin)
        area.name = 'rename-quest-inline'
        area.text = title
        area
    }

    def 'a #place title becomes its own editor and nothing around it moves'() {
        given:
        view.setGoal('g', goal(place == 'nested' ? 'Goal' : LONG, place == 'lone' ? []
                : [entry('a'), entry('b', 1, null, LONG), entry('c')]))
        def icons = new TextButton('+', skin)
        view.setGoalAuthoring('g', member, icons, null)
        settle()
        def title = find(shown)
        def before = [title.width, title.height, at(title).x, at(title).y]
        def height = view.prefHeight
        def next = place == 'lone' ? null : at(find('task:c')).y
        def area = editor(LONG)

        when:
        view.setGoalAuthoring('g', member, icons, area)
        settle()

        then: 'the words are where they were, wrapped over the same lines'
        !find(shown)
        Math.abs(at(area).x + area.width - before[2] - before[0]) <= 1
        Math.abs(at(area).y + area.height / 2 - before[3] - before[1] / 2) <= 1
        area.lines * 18 <= before[1]
        area.lines > 1
        view.prefHeight == height
        place == 'lone' || at(find('task:c')).y == next

        when:
        view.setGoalAuthoring('g', member, icons, null)
        settle()

        then:
        find(shown).is(title) || find(shown)
        !area.stage
        view.prefHeight == height

        where:
        place    | member | shown
        'nested' | 'b'    | 'open:task:b'
        'group'  | null   | 'goal:g'
        'lone'   | null   | 'open:task:g'
    }

    def 'a top-level quest #kind children has comments and shows how many'() {
        given:
        notes.saved['_root'] = [new ChecklistTreeView.NoteItem('n1', 1, 'First'), new ChecklistTreeView.NoteItem('n2', 2, 'Second')]
        view.setLoading(true)
        view.setGoal('g', goal('Goal', children))
        view.setLoading(false)

        when:
        settle()

        then: 'one question for the whole board'
        notes.asked == [[g: ['_root'] + children*.memberId]]
        find("comment-count:$row").text.toString() == '2'
        notes.loads.empty

        when:
        press("comments:$row")
        settle()

        then:
        notes.loads == ['_root']
        find('quest-saved-note:n1') && find('quest-note-text') && !find('legend:Comments')

        when:
        find('quest-note-text').text = 'Third'
        find('quest-note-text').fire(new ChangeListener.ChangeEvent())
        press('Save note')

        then:
        find("comment-count:$row").text.toString() == '3'

        when:
        press("comments:$row")

        then:
        !find('quest-note-text')

        where:
        kind      | row      | children
        'without' | 'task:g' | []
        'with'    | 'goal:g' | [entry('a'), entry('b', 1)]
    }

    def 'the comment field starts at the title column and is as wide as the row allows'() {
        given:
        view.setGoal('g', goal('Goal', [entry('a')]))
        settle()

        when:
        press('comments:task:a')
        settle()
        def frame = find('quest-note-frame')

        then:
        Math.abs(at(frame).x - at(find('open:task:a')).x - 4) <= 1
        frame.width > 480
    }

    def 'the bubble is under the checkbox, level with the end of the description, and comments open beside it'() {
        given:
        def a = new ChecklistSnapshot.Entry('a', 'live-a', 'Item a', text, 1, null, false, true, 'm-a', 0, false, null)
        view.setGoal('g', goal('Goal', [a, entry('b')]))
        settle()
        def bubble = { find('comments:task:a') }
        def middle = { actor -> at(actor).x + actor.width / 2 }

        expect:
        Math.abs(middle(bubble()) - middle(find('task:a'))) <= 1
        at(bubble()).y + bubble().height <= at(find('task:a')).y + 1

        when:
        press('comments:task:a')
        settle()
        def frame = find('quest-note-frame')

        then:
        stage.keyboardFocus.is(find('quest-note-text'))
        at(frame).x >= at(bubble()).x + bubble().width
        // Opening shows the whole description, which is now taller than the bubble.
        !text || Math.abs(at(bubble()).y - at(find('description:a').parent).y) <= 1
        text ? at(frame).y + frame.height <= at(bubble()).y + 1
             : Math.abs(at(frame).y + frame.height - at(bubble()).y - bubble().height) <= 1

        where:
        text << [null, 'First line\nsecond line\nthird line']
    }

    def 'an undone check reopens the comments it closed, but never over other open comments'() {
        given:
        view.setGoal('g', goal('Goal', [entry('a'), entry('b')]))
        settle()
        press('open:task:a')

        when:
        press('task:a')
        view.setGoal('g', goal('Goal', [entry('a', 0, QuestStatus.FINISHED), entry('b')]))
        view.setPending('g', false)

        then:
        !find('quest-note-text')

        when:
        if (other) press('open:task:b')
        view.setGoal('g', goal('Goal', [entry('a'), entry('b')]))

        then:
        notes.loads == loads
        find('quest-note-text').isDescendantOf(find((other ? 'open:task:b' : 'open:task:a')).parent.parent)

        where:
        other | loads
        false | ['m-a', 'm-a']
        true  | ['m-a', 'm-b']
    }

    String hint(String name) { find(name).listeners.find { it instanceof NoteTooltip }.actor.text.toString() }

    def 'a parent counts its direct children and folds them without moving its checkbox column'() {
        given:
        view.setGoal('g', goal('Goal', [entry('a'), entry('b', 1, QuestStatus.FINISHED), entry('c', 1), entry('d', 2), entry('e')]))
        settle()

        expect:
        find('children:task:a').text.toString() == '1/2'
        find('children:task:c').text.toString() == '0/1'
        !find('children:task:e')
        at(find('task:a')).x == at(find('task:e')).x
        // A child's arrow stands under its parent's checkbox.
        at(find('fold:task:c')).x == at(find('task:a')).x
        hint('fold:task:a') == 'Close'

        when:
        press('fold:task:a')
        settle()

        then:
        !find('task:b') && !find('task:d') && find('task:e') && find('children:task:a')
        hint('fold:task:a') == 'Open'

        when: 'a completion elsewhere still updates the folded count'
        view.setGoal('g', goal('Goal', [entry('a'), entry('b', 1, QuestStatus.FINISHED), entry('c', 1, QuestStatus.FINISHED), entry('d', 2, QuestStatus.FINISHED), entry('e')]))

        then:
        find('children:task:a').text.toString() == '2/2'

        when:
        press('fold:task:a')

        then:
        find('task:b') && find('task:d')
    }
}
