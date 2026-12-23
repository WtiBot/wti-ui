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
    def previousInput = Gdx.input
    def previousEditor = System.setProperty('lifequest.practice.noteEditorFirst', 'true')
    Skin skin
    Stage stage
    ChecklistTreeView view
    Notes notes = new Notes()
    List<String> clipped = []

    static class Notes implements ChecklistTreeView.Notes, ChecklistTreeView.CommentSummary, ChecklistTreeView.QuestLinks {
        String address = 'https://example.test/quest'
        @Override String link(String root, String member) { address }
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
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
            getClipboard() >> Stub(com.badlogic.gdx.utils.Clipboard) { setContents(_) >> { String text -> clipped << text } }
        }
        Gdx.input = Stub(com.badlogic.gdx.Input)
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
        stage = new Stage(viewport, Stub(Batch)) {
            // The camera needs native code, so the tests click in stage coordinates.
            @Override Vector2 screenToStageCoordinates(Vector2 point) { point }
        }
        view = new ChecklistTreeView(skin, {}, notes, true)
        view.setUncheck {}
        view.setSize(640, 900)
        stage.addActor(view)
    }

    def cleanup() {
        stage?.dispose()
        Gdx.app = previousApp
        Gdx.graphics = previousGraphics
        Gdx.input = previousInput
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
        press('open:task:a')
        settle()
        def frame = find('quest-note-frame')

        then:
        Math.abs(at(frame).x - at(find('open:task:a')).x - 4) <= 1
        frame.width > 480
    }

    def 'the bubble is under the checkbox, level with the end of the description, and comments open beside it'() {
        given:
        notes.saved['m-a'] = [new ChecklistTreeView.NoteItem('n1', 1, 'First')]
        def a = new ChecklistSnapshot.Entry('a', 'live-a', 'Item a', text, 1, null, false, true, 'm-a', 0, false, null)
        view.setGoal('g', goal('Goal', [a, entry('b')]))
        settle()
        def bubble = { find('comments:task:a') }
        def middle = { actor -> at(actor).x + actor.width / 2 }

        expect:
        Math.abs(middle(bubble()) - middle(find('task:a'))) <= 1
        at(bubble()).y + bubble().height <= at(find('task:a')).y + 1

        when:
        def closed = at(bubble())
        press('comments:task:a')
        settle()
        def frame = find('quest-note-frame')

        then:
        stage.keyboardFocus.is(find('quest-note-text'))
        at(frame).x >= at(bubble()).x + bubble().width
        level(bubble(), find('Help'))
        !text || at(frame).y + frame.height <= at(find('description:a').parent).y + 1

        when: 'closing puts the bubble back with the end of the description'
        press('comments:task:a')
        settle()

        then:
        at(bubble()) == closed

        where:
        text << [null, 'First line\nsecond line\nthird line']
    }

    boolean level(one, other) {
        Math.abs(at(one).y + one.height / 2 - at(other).y - other.height / 2) <= 1
    }

    void type(String text) {
        find('quest-note-text').text = text
        find('quest-note-text').fire(new com.badlogic.gdx.scenes.scene2d.utils.ChangeListener.ChangeEvent())
        settle()
    }

    def 'the bubble, Share, Info, Save and Cancel are one row, and a posted comment leaves one line behind'() {
        given:
        view.setGoal('g', goal('Goal', [entry('a')]))
        settle()
        def bubble = { find('comments:task:a') }
        def field = { find('quest-note-text') }

        when:
        press('open:task:a')
        stage.keyboardFocus = null
        stage.act(.1f)
        settle()
        def idle = find('quest-note-frame').height

        then: 'the buttons are one row above a one-line field'
        idle < 50
        ['Share', 'Help'].every { level(bubble(), find(it)) && above(find(it), field()) }
        at(find('Share')).x >= at(bubble()).x + bubble().width - 1
        at(find('Help')).x >= at(find('Share')).x + find('Share').width - 1
        !find('Save note') && !find('Cancel')

        when:
        stage.keyboardFocus = field()
        stage.act(.1f)
        type('Buy string')

        then:
        ['Share', 'Help', 'Save note', 'Cancel'].every { level(bubble(), find(it)) && above(find(it), field()) }
        ['Share', 'Help', 'Save note', 'Cancel'].collect { at(find(it)).x }.with { it == it.toSorted() }
        find('quest-note-frame').height > idle

        when:
        press('Save note')
        stage.act(.1f)
        settle()

        then: 'the cursor stays for the next comment'
        notes.saved['m-a']*.text == ['Buy string']
        stage.keyboardFocus.is(field())
        find('quest-note-frame').height == idle
        find('quest-note-dot').color.a > 0
        !find('Save note') && !find('Cancel')
    }

    boolean above(one, other) { at(one).y >= at(other.parent).y + other.parent.height - 1 }

    def 'a closed quest shows its bubble and count only when it has comments, and selecting it starts one'() {
        given:
        if (count) notes.saved['m-a'] = (1..count).collect { new ChecklistTreeView.NoteItem("n$it", it, "Note $it") }
        view.setGoal('g', goal('Goal', [entry('a'), entry('b')]))
        settle()

        expect:
        (find('comments:task:a') != null) == (count > 0)
        !find('comments:task:b')
        !find('Share') && !find('Help')

        when:
        press('open:task:a')
        settle()

        then:
        find('comments:task:a') && find('Share') && find('Help') && !find('Save note')
        stage.keyboardFocus.is(find('quest-note-text'))
        find('comment-count:task:a').text.toString() == (count ? "$count" : '')
        !count || at(find('comment-count:task:a')).x >= at(find('comments:task:a').image).x + find('comments:task:a').image.width

        when:
        press('open:task:a')
        settle()

        then:
        (find('comments:task:a') != null) == (count > 0)
        !find('Share')

        where:
        count << [0, 3, 12]
    }

    def 'a press below an open field does not move what is under the pointer'() {
        given:
        notes.saved['m-b'] = [new ChecklistTreeView.NoteItem('n1', 1, 'First')]
        view.setGoal('g', goal('Goal', [entry('a'), entry('b')]))
        settle()
        press('open:task:a')
        if (text) type(text)
        settle()
        def before = at(find('comments:task:b'))

        when: 'pressing elsewhere takes the cursor out of the field before the click is complete'
        stage.keyboardFocus = null
        stage.act(.1f)
        settle()

        then:
        at(find('comments:task:b')) == before

        where:
        text << [null, 'Half a thought']
    }

    def 'opening the heading of a quest with children selects it, and folding it puts its comments away'() {
        given:
        view.setGoal('g', goal('Goal', [entry('a')]))
        settle()

        expect: 'an unfolded quest keeps a way in'
        find('comments:goal:g') && !find('Share')

        when:
        press('goal:g')
        settle()

        then:
        !find('comments:goal:g') && !find('task:a')

        when:
        press('goal:g')
        settle()

        then:
        find('task:a') && find('Share')
        stage.keyboardFocus.is(find('quest-note-text'))
        notes.loads == ['_root']

        when:
        press('goal:g')
        settle()

        then:
        !find('Share') && !find('quest-note-text') && !find('comments:goal:g')
    }

    def 'Share copies the link and says so for a moment'() {
        given:
        notes.address = address
        view.setGoal('g', goal('Goal', [entry('a')]))
        settle()
        press('open:task:a')
        settle()

        when:
        press('Share')

        then:
        clipped == (address ? [address] : [])
        (find('quest-note-copied') != null) == (address != null)
        find('Share').disabled == (address == null)
        hint('Share') == (address ? 'Copy link' : 'No link yet')

        when:
        stage.act(NotePanelChrome.COPIED_SECONDS + .1f as float)

        then:
        !find('quest-note-copied')

        where:
        address << ['https://example.test/quest', null]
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

    static described(String id, String text, QuestStatus status = null) {
        new ChecklistSnapshot.Entry(id, "live-$id", "Item $id", text, 1, status, false, status == null,
                "m-$id", 0, false, status == QuestStatus.FINISHED ? 5L : null)
    }
    void tap(String name) {
        find(name).listeners.find { it instanceof com.badlogic.gdx.scenes.scene2d.utils.ClickListener }.clicked(null, 0f, 0f)
        settle()
    }
    boolean open() { find('description-toggle:a').text.toString() == 'Less' && find('quest-note-text') != null }
    boolean closed() { find('description-toggle:a').text.toString() == 'More' && !find('quest-note-text') }

    def 'the description and the comments open and close together, whichever is pressed'() {
        given:
        view.setGoal('g', goal('Goal', [described('a', 'One\nTwo'), entry('b')]))
        settle()

        expect:
        closed()

        when:
        tap('description-toggle:a')
        then:
        open() && stage.keyboardFocus.is(find('quest-note-text'))

        when:
        press('open:task:a')
        settle()
        then:
        closed()

        when:
        press('open:task:a')
        tap('description:a')
        then:
        closed()

        when: 'opening another quest closes both here'
        tap('description-toggle:a')
        press('open:task:b')
        settle()
        then:
        find('description-toggle:a').text.toString() == 'More'
    }

    def 'finishing an open quest closes all of it, so one click opens all of it again'() {
        given:
        view.setGoal('g', goal('Goal', [described('a', 'One\nTwo'), entry('b')]))
        settle()
        tap('description-toggle:a')

        when:
        press('task:a')
        view.setGoal('g', goal('Goal', [described('a', 'One\nTwo', QuestStatus.FINISHED), entry('b')]))
        view.setPending('g', false)
        settle()
        then:
        closed()

        when:
        press(name)
        if (name.startsWith('description')) tap(name)
        settle()
        then:
        open()

        where:
        name << ['open:task:a', 'description-toggle:a']
    }

    def 'the hint of an empty field stays where it is when the cursor comes and goes'() {
        given:
        view.setGoal('g', goal('Goal', [entry('a')]))
        settle()
        press('open:task:a')
        settle()
        def field = find('quest-note-text')
        def align = {
            def set = com.badlogic.gdx.scenes.scene2d.ui.TextField.getDeclaredField('textHAlign')
            set.accessible = true
            set.getInt(field)
        }

        expect:
        stage.keyboardFocus.is(field) && align() == com.badlogic.gdx.utils.Align.center

        when:
        stage.keyboardFocus = null
        settle()
        then:
        align() == com.badlogic.gdx.utils.Align.center

        when:
        stage.keyboardFocus = field
        type('x')
        then:
        align() == com.badlogic.gdx.utils.Align.left
    }

    def 'the draft dot floats in the bottom right corner of the box, clear of the text'() {
        given:
        view.setGoal('g', goal('Goal', [entry('a')]))
        settle()
        press('open:task:a')

        when:
        type('Buy string')
        def dot = find('quest-note-dot'), frame = find('quest-note-frame'), text = find('quest-note-text').parent

        then:
        dot.parent.is(frame)
        at(dot).x + dot.width <= at(frame).x + frame.width && at(dot).x > at(frame).x + frame.width - 30
        at(dot).y >= at(frame).y
        // The visible circle is ten pixels in the middle of the picture.
        at(dot).y + dot.height / 2 + 5 <= at(text).y + 2
    }

    /** A whole click through the stage, as the mouse makes it. */
    void click(actor) {
        def p = at(actor).add(actor.width / 2 as float, actor.height / 2 as float)
        stage.touchDown(p.x as int, p.y as int, 0, 0)
        stage.touchUp(p.x as int, p.y as int, 0, 0)
        stage.act(.01f)
        settle()
    }

    def 'a click on the comment field leaves an unchanged edit, and says what to do about a changed one'() {
        given:
        notes.saved['m-a'] = [new ChecklistTreeView.NoteItem('n1', 1, 'First')]
        view.setGoal('g', goal('Goal', [entry('a')]))
        settle()
        press('open:task:a')
        press('quest-saved-note:n1')
        settle()
        assert find('quest-note-edit') && find('quest-note-text').disabled
        if (changed) find('quest-note-edit').text = 'First and more'

        when:
        click(find('quest-note-text'))

        then:
        (find('quest-note-edit') != null) == changed
        stage.keyboardFocus.is(find(changed ? 'quest-note-edit' : 'quest-note-text'))
        !changed || find('quest-note-edit').text == 'First and more'
        !changed || labels().contains('Save or cancel this edit first.')

        where:
        changed << [false, true]
    }

    List<String> labels() {
        def found = []
        def walk
        walk = { actor ->
            if (actor instanceof Label) found << actor.text.toString()
            if (actor instanceof com.badlogic.gdx.scenes.scene2d.Group) actor.children.each { walk(it) }
        }
        walk(view)
        found
    }

    def 'a click elsewhere closes an edit only when nothing changed, and still does what it was for'() {
        given:
        notes.saved['m-a'] = [new ChecklistTreeView.NoteItem('n1', 1, 'First'), new ChecklistTreeView.NoteItem('n2', 2, 'Second')]
        view.setGoal('g', goal('Goal', [entry('a')]))
        settle()
        press('open:task:a')
        press('quest-saved-note:n1')
        settle()
        if (changed) find('quest-note-edit').text = 'First and more'
        // The empty end of the board.
        def elsewhere = new com.badlogic.gdx.scenes.scene2d.Actor(name: 'note-elsewhere')
        elsewhere.setBounds(300, 5, 10, 10)
        view.addActor(elsewhere)

        when: 'a click into the edit is not elsewhere'
        click(find('quest-note-edit'))
        then:
        find('quest-note-edit')

        when:
        click(find('note-elsewhere'))
        then:
        (find('quest-note-edit') != null) == changed

        when:
        if (!changed) {
            press('quest-saved-note:n1')
            settle()
            click(find('quest-saved-note:n2'))
        }
        then: 'a click on the other comment opens that one'
        changed || find('quest-note-edit').text == 'Second'

        where:
        changed << [false, true]
    }

    def 'comments folded away count on what is still shown, and its bubble shows them'() {
        given:
        notes.saved['m-a'] = [new ChecklistTreeView.NoteItem('n1', 1, 'One')]
        notes.saved['m-c'] = [new ChecklistTreeView.NoteItem('n2', 1, 'Two'), new ChecklistTreeView.NoteItem('n3', 2, 'Three')]
        view.setGoal('g', goal('Goal', [entry('a'), entry('b', 1), entry('c', 2), entry('d')]))
        settle()
        def count = { String row -> find('comment-count:' + row)?.text?.toString() }

        expect: 'an open parent counts its own'
        count('task:a') == '1' && count('task:c') == '2'
        !find('comments:task:b')

        when:
        press('fold:task:a')
        settle()
        then:
        count('task:a') == '3' && !find('task:c')

        when:
        press('comments:task:a')
        settle()
        then: 'the bubble shows the quests inside and opens its own comments'
        count('task:a') == '1' && count('task:c') == '2'
        find('quest-note-text').isDescendantOf(find('open:task:a').parent.parent)

        when:
        press('comments:task:a')
        press('goal:g')
        settle()
        then: 'a closed goal counts everything inside it'
        count('goal:g') == '3' && !find('task:a')

        when:
        press('comments:goal:g')
        settle()
        then:
        find('task:a') && find('quest-note-text') && count('goal:g') == ''
    }
}
