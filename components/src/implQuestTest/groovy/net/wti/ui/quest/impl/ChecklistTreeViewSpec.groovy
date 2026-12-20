package net.wti.ui.quest.impl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.quest.api.ChecklistSnapshot
import net.wti.quest.api.QuestStatus
import spock.lang.Specification

class ChecklistTreeViewSpec extends Specification {
    com.badlogic.gdx.Application previousApp
    Skin skin
    java.util.List<String> intents = []
    ChecklistTreeView view
    def setup() {
        previousApp = com.badlogic.gdx.Gdx.app
        com.badlogic.gdx.Gdx.app = Stub(com.badlogic.gdx.Application) {
            getType() >> com.badlogic.gdx.Application.ApplicationType.HeadlessDesktop
        }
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
        view = new ChecklistTreeView(skin, { key -> intents << key })
    }
    def cleanup() { com.badlogic.gdx.Gdx.app = previousApp }
    static ChecklistSnapshot snapshot(String id, boolean complete = false, boolean writable = true) {
        def root = new ChecklistSnapshot.Entry(id, writable ? id + '-live' : null, 'Goal ' + id, null, 1, null, false, false)
        def child = new ChecklistSnapshot.Entry(id + '-child', writable ? id + '-task' : null,
                'Brush your teeth and put everything away ready for the next person', null, 1,
                complete ? QuestStatus.FINISHED : null, complete, false)
        new ChecklistSnapshot(root, [child], writable)
    }
    static java.util.List actors(Group group) { group.children.toList().collectMany { [it] + (it instanceof Group ? actors(it) : []) } }
    CheckBox checkbox(String key) { actors(view).find { it instanceof CheckBox && it.name == 'task:' + key + '-child' } }

    def 'saving failure and acknowledgment update the same visible task actors'() {
        given:
        skin.get(CheckBox.CheckBoxStyle).fontColor = com.badlogic.gdx.graphics.Color.WHITE
        skin.get(CheckBox.CheckBoxStyle).disabledFontColor = com.badlogic.gdx.graphics.Color.DARK_GRAY
        view.setGoal('a', snapshot('a')); view.setGoal('b', snapshot('b'))
        def task = checkbox('a'); def other = checkbox('b')
        def parent = task.parent
        def toggle = actors(view).find { it.name == 'goal:a' }
        when:
        task.fire(new ChangeListener.ChangeEvent())
        view.setPending('a', true); view.setError('a', null)
        then:
        checkbox('a').is(task) && task.parent.is(parent)
        checkbox('b').is(other)
        !task.checked && task.disabled
        task.style.disabledFontColor == com.badlogic.gdx.graphics.Color.WHITE
        skin.get(CheckBox.CheckBoxStyle).disabledFontColor == com.badlogic.gdx.graphics.Color.DARK_GRAY
        actors(view).find { it instanceof Label && it.text.toString() == 'Saving...' }
        intents == ['a-task']
        when:
        view.setError('a', 'Could not save. Retry.'); view.setPending('a', false)
        then:
        checkbox('a').is(task) && !task.checked && !task.disabled
        actors(view).find { it.name == 'goal:a' }.is(toggle)
        when:
        view.setGoal('a', snapshot('a', true)); view.setError('a', null); view.setPending('a', false)
        then:
        checkbox('a').is(task) && task.parent.is(parent)
        task.checked && task.disabled
        checkbox('b').is(other)
        intents == ['a-task']
    }

    def 'adjacent repeated prefixes form nested display branches without changing task identity or order'() {
        given:
        def labels = ['Prepare: First', 'Prepare: Second', 'Finish: First', 'Finish: Second', 'Other: Single']
        def entries = labels.withIndex().collect { title, i ->
            new ChecklistSnapshot.Entry('item-' + i, 'live-' + i, title, null, 1, null, false, false)
        }
        def value = new ChecklistSnapshot(snapshot('a').root, entries, true)
        when:
        view.setGoal('a', value)
        def tasks = actors(view).findAll { it instanceof CheckBox }
        def branches = actors(view).findAll { it.name?.startsWith('branch:') }
        then:
        branches*.text*.toString() == ['-  Prepare', '-  Finish']
        tasks*.text*.toString() == ['First', 'Second', 'First', 'Second', 'Other: Single']
        tasks*.name == (0..4).collect { 'task:item-' + it }
        tasks[0].parent.is(tasks[1].parent)
        !tasks[0].parent.is(tasks[2].parent)
        value.children*.title == labels
        when:
        tasks[1].fire(new ChangeListener.ChangeEvent())
        then:
        intents == ['live-1']
        !tasks[1].checked
        actors(view).find { it.name == 'task:item-1' }.is(tasks[1])
        when:
        branches[0].fire(new ChangeListener.ChangeEvent())
        view.setPending('a', false); view.setGoal('a', value)
        then:
        actors(view).findAll { it instanceof CheckBox }*.name == ['task:item-2', 'task:item-3', 'task:item-4']
        intents == ['live-1']
        when:
        actors(view).find { it.name == 'branch:item-0' }.fire(new ChangeListener.ChangeEvent())
        then:
        actors(view).findAll { it instanceof CheckBox }*.name == (0..4).collect { 'task:item-' + it }
        value.children*.title == labels
    }

    @spock.lang.Unroll
    def 'snapshot #transition retains the exact #state note editor and receipt'() {
        given:
        skin.add('default', new TextField.TextFieldStyle(skin.get(Label.LabelStyle).font,
                com.badlogic.gdx.graphics.Color.WHITE, null, null, null))
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes)
        def rows = { boolean grouped, String update = '' ->
            def root = new ChecklistSnapshot.Entry('packing', update == 'new run' ? 'new-run' : 'packing-live',
                    'Packing', null, 1, null, false, false)
            def first = new ChecklistSnapshot.Entry('first', 'live-first', 'Errands: First', null,
                    1, null, false, false, update == 'replace member' ? 'replacement' : 'member-first')
            def other = new ChecklistSnapshot.Entry('other', 'live-other', grouped ? 'Errands: Other' : 'Other',
                    null, 1, null, false, false, 'member-other')
            def children = [first, other]
            if (update == 'append' || update == 'reused member') children.add(new ChecklistSnapshot.Entry('added', 'live-added', 'Errands: Added',
                    null, 1, null, false, false, update == 'reused member' ? 'member-first' : 'member-added'))
            new ChecklistSnapshot(root, children, true)
        }
        def find = { String name -> actors(view).find { it.name == name } }
        def receipt = [:]
        view.setGoal('packing', rows(transition == 'split'))
        def row = find('actions:task:first').parent

        when:
        find('actions:task:first').fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('packing', 'member-first', _) >> { String r, String m, java.util.function.Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(0L, [], null))
        }

        when:
        def draft = find('quest-note-text')
        draft.text = 'Retain this exact draft'
        draft.fire(new ChangeListener.ChangeEvent())
        if (state == 'pending') {
            actors(row).find { it instanceof TextButton && it.text.toString() == 'Add note' }
                    .fire(new ChangeListener.ChangeEvent())
        }
        view.setLoading(true)
        view.setGoal('packing', rows(transition == 'join', transition))
        view.setLoading(false)

        then:
        (state == 'pending' ? 1 : 0) * notes.append('packing', 'member-first', 0L, _, 'Retain this exact draft', _) >> {
            String r, String m, long rev, String operation, String text, java.util.function.Consumer done ->
                receipt.attempt = operation
                receipt.callback = done
        }
        0 * notes._
        find('actions:task:first').parent.is(row) == retained
        (retained ? find('quest-note-text').is(draft) : find('quest-note-text') == null)
        if (transition == 'append') assert find('task:added') != null
        draft.text == 'Retain this exact draft'
        intents.empty

        when:
        receipt.callback?.accept(new ChecklistTreeView.NoteResult(1L,
                [new ChecklistTreeView.NoteItem('first-note', 1L, 'Retain this exact draft')], null, receipt.attempt))

        then:
        0 * notes._
        draft.text == (state == 'pending' ? '' : 'Retain this exact draft')
        find('actions:task:first').parent.is(row) == retained
        intents.empty

        where:
        transition       | state     | retained
        'split'          | 'dirty'   | true
        'split'          | 'pending' | true
        'join'           | 'dirty'   | true
        'join'           | 'pending' | true
        'append'         | 'dirty'   | true
        'append'         | 'pending' | true
        'new run'        | 'dirty'   | false
        'replace member' | 'dirty'   | false
        'reused member'  | 'dirty'   | false
    }

    def 'reconcile an earlier append without erasing a newer note draft #newer'() {
        given:
        skin.add('default', new TextField.TextFieldStyle(skin.get(Label.LabelStyle).font,
                com.badlogic.gdx.graphics.Color.WHITE, null, null, null))
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes)
        def child = new ChecklistSnapshot.Entry('child', 'live-child', 'Child', null,
                1, null, false, false, 'child-member')
        view.setGoal('packing', new ChecklistSnapshot(snapshot('packing').root, [child], true))
        def action = { String label -> actors(view).find { it instanceof TextButton && it.text.toString() == label } }
        def operation = [:]

        when:
        actors(view).find { it.name == 'actions:task:child' }.fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('packing', 'child-member', _) >> { String root, String id, java.util.function.Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [], null))
        }

        when:
        def editor = actors(view).find { it.name == 'quest-note-text' }
        editor.text = 'First attempt'
        editor.fire(new ChangeListener.ChangeEvent())
        action('Add note').fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.append('packing', 'child-member', 1L, _, 'First attempt', _) >> {
            String root, String member, long rev, String id, String text, java.util.function.Consumer done ->
                operation.original = id
                done.accept(new ChecklistTreeView.NoteResult(-1L, [], 'Response lost'))
        }

        when:
        if (newer) {
            editor.text = 'New draft'
            editor.fire(new ChangeListener.ChangeEvent())
        }
        action('Reload notes').fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('packing', 'child-member', _) >> { String root, String id, java.util.function.Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(2L,
                    [new ChecklistTreeView.NoteItem(operation.original, 2L, 'First attempt')], null))
        }
        0 * notes._
        editor.text == (newer ? 'New draft' : '')

        when:
        if (newer) action('Add note').fire(new ChangeListener.ChangeEvent())

        then:
        (newer ? 1 : 0) * notes.append('packing', 'child-member', 2L, { it != operation.original }, 'New draft', _)
        0 * notes._
        intents.empty

        where:
        newer << [true, false]
    }

    def 'configured slots retain failed first root ahead of later arrivals and a successful retry'() {
        when:
        view.setGoalOrder(['morning', 'outing'])
        def morningCard = view.children[0]
        def outingCard = view.children[1]
        view.setLoading(true)
        view.setError('morning', 'Could not load. Refresh to retry.')
        view.setGoal('outing', snapshot('outing'))
        view.setLoading(false)
        actors(view).find { it.name == 'goal:outing' }.fire(new ChangeListener.ChangeEvent())
        then:
        view.goalOrder == ['morning', 'outing']
        view.hasGoal('morning')
        !view.isExpanded('outing')
        intents.empty
        when:
        view.setLoading(true); view.setGoalOrder(['morning', 'outing'])
        view.setGoal('morning', snapshot('morning')); view.setError('morning', null)
        view.setGoal('outing', snapshot('outing')); view.setLoading(false)
        then:
        view.goalOrder == ['morning', 'outing']
        view.children[0].is(morningCard) && view.children[1].is(outingCard)
        !view.isExpanded('outing')
        intents.empty
    }
    def 'reapplying configured order preserves actors scroll and pending state'() {
        given:
        def order = (0..15).collect { 'g' + it }
        view.setGoalOrder(order); order.each { view.setGoal(it, snapshot(it)) }
        def scroll = new ScrollPane(view, skin); scroll.setScrollingDisabled(true, false)
        scroll.setSize(320, 300); scroll.validate(); scroll.setScrollY(200)
        def before = scroll.getScrollY(); def card = view.children[8]
        when:
        view.setPending('g8', true); view.setGoalOrder(order); scroll.validate()
        then:
        view.children[8].is(card)
        checkbox('g8').disabled
        scroll.getScrollY() == before
        intents.empty
    }
    def 'all goals begin expanded; toggling is view state and never a completion intent'() {
        when:
        view.setGoal('a', snapshot('a')); view.setGoal('b', snapshot('b'))
        def toggle = actors(view).find { it.name == 'goal:a' }
        toggle.fire(new ChangeListener.ChangeEvent())
        then:
        !view.isExpanded('a') && view.isExpanded('b')
        intents.empty
        when:
        view.setPending('a', true); view.setGoal('a', snapshot('a', true)); view.setPending('a', false)
        then:
        !view.isExpanded('a') && view.isExpanded('b')
        intents.empty
    }
    def 'checkbox dispatches one explicit intent and waits for acknowledgment without collapsing'() {
        given:
        view.setGoal('a', snapshot('a'))
        when:
        checkbox('a').fire(new ChangeListener.ChangeEvent())
        then:
        intents == ['a-task']
        !checkbox('a').checked
        checkbox('a').disabled
        view.isExpanded('a')
        when:
        view.setGoal('a', snapshot('a', true)); view.setPending('a', false)
        then:
        checkbox('a').checked && checkbox('a').disabled
        view.isExpanded('a')
    }
    def 'first visible goal cannot accept a check until remaining roots finish loading'() {
        when:
        view.setLoading(true); view.setGoal('a', snapshot('a'))
        checkbox('a').fire(new ChangeListener.ChangeEvent())
        then:
        checkbox('a').disabled
        !checkbox('a').checked
        intents.empty
        when:
        view.setGoal('b', snapshot('b')); view.setLoading(false)
        checkbox('a').fire(new ChangeListener.ChangeEvent())
        then:
        intents == ['a-task']
    }
    def 'compatibility constructor does not unlock Notes; authored ID and containing root reach the transport'() {
        given:
        def calls = []
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def old = snapshot('packing')
        view.setGoal('packing', old)
        def action = { actors(view).find { it instanceof TextButton && it.name?.startsWith('open:') } }

        when:
        action().fire(new ChangeListener.ChangeEvent())

        then:
        old.children.first().memberId == null
        action().disabled
        0 * notes._

        when:
        def child = new ChecklistSnapshot.Entry('same-definition', 'placement-live', 'Water', null,
                1, null, false, false, 'authored-water-slot')
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes)
        view.setGoal('packing', new ChecklistSnapshot(old.root,[child],true))
        actors(view).find { it instanceof TextButton && it.name == 'actions:task:same-definition' }
                .fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('packing', 'authored-water-slot', _)
        0 * notes._
        intents.empty
    }

    def 'editing the fourth saved note keeps actions beside its draft through resize, scroll and cancelled deletion'() {
        given:
        def previousGraphics = Gdx.graphics
        Gdx.graphics = Stub(Graphics) { getWidth() >> 800; getHeight() >> 480 }
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(width, height)
                setScreenBounds(0, 0, width, height)
            }
        }
        def stage = new Stage(viewport, Stub(Batch))
        def scope = new net.wti.ui.controls.focus.KeyboardFocusScope(stage)
        def label = skin.get(Label.LabelStyle)
        skin.add('default', new TextField.TextFieldStyle(label.font, Color.WHITE, null, null, null))
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(label, null))
        NoteToolbarIcon.Kind.values().each { kind ->
            skin.add('lifequest-note-toolbar-' + kind.name(), new TextureRegionDrawable())
        }
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def child = new ChecklistSnapshot.Entry('child', 'live-child', 'Child', null,
                1, null, false, false, 'child-member')
        view.setGoal('packing', new ChecklistSnapshot(snapshot('packing').root, [child], true))
        def pane = new ScrollPane(view, skin)
        pane.setScrollingDisabled(true, false)
        pane.setSize(800, 220)
        stage.addActor(pane)
        def open = view.findActor('open:task:child')
        stage.setKeyboardFocus(open)

        when:
        open.fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('packing', 'child-member', _) >> { root, member, done ->
            def saved = (1..16).collect { new ChecklistTreeView.NoteItem("n$it", it, "Saved $it") }
            done.accept(new ChecklistTreeView.NoteResult(16L, saved, null))
        }

        when:
        def fourth = view.findActor('quest-saved-note:n4')
        stage.setKeyboardFocus(fourth)
        pane.validate()
        pane.scrollY = view.height - fourth.localToAscendantCoordinates(view, new Vector2(0, fourth.height)).y
        pane.updateVisualScroll()
        pane.layout()
        assert Math.abs(fourth.localToStageCoordinates(new Vector2(0, fourth.height)).y - pane.height) <= 1
        stage.keyDown(Input.Keys.F2)
        stage.keyUp(Input.Keys.F2)
        def edit = view.findActor('quest-note-edit')
        edit.text = 'Unsent fourth draft'
        def actions = ['Save', 'Cancel', 'Delete note'].collect { view.findActor(it) }

        then:
        stage.keyboardFocus.is(edit)
        [800, 640].each { width ->
            pane.setSize(width, 220)
            pane.validate()
            pane.layout()
            assert pane.getScrollY() > 0
            def top = edit.localToStageCoordinates(new Vector2(0, edit.height)).y
            def third = view.findActor('quest-saved-note:n3').localToStageCoordinates(new Vector2()).y
            def positions = actions.collect { it.localToStageCoordinates(new Vector2()) }
            assert top >= edit.height
            assert positions.indices.every { i ->
                positions[i].y >= top && positions[i].y + actions[i].height <= Math.min(third, pane.height)
            }
            assert positions[0].x + actions[0].width <= positions[1].x
            assert positions[1].x + actions[1].width <= positions[2].x
            assert actions.every { it.width >= 36 && it.height >= 36 }
        }

        when:
        stage.keyDown(Input.Keys.F8)
        stage.keyUp(Input.Keys.F8)
        assert stage.keyboardFocus.text.toString() == 'Delete note'
        stage.keyDown(Input.Keys.ESCAPE)
        stage.keyUp(Input.Keys.ESCAPE)
        pane.validate()
        pane.layout()

        then:
        stage.keyboardFocus.is(edit)
        !edit.disabled && edit.text == 'Unsent fourth draft'
        view.findActor('Save').localToStageCoordinates(new Vector2(0, 48)).y <= pane.height
        0 * notes._

        when:
        view.findActor('Cancel').fire(new ChangeListener.ChangeEvent())

        then:
        view.findActor('quest-note-edit') == null
        view.findActor('quest-saved-note:n4').is(fourth)
        fourth.text.toString() == 'Saved 4'
        stage.keyboardFocus.is(fourth)
        intents.empty
        0 * notes._

        when:
        stage.setKeyboardFocus(view.findActor('quest-saved-note:n1'))
        stage.keyDown(Input.Keys.SHIFT_LEFT)
        stage.keyDown(Input.Keys.TAB)
        stage.keyUp(Input.Keys.TAB)
        stage.keyUp(Input.Keys.SHIFT_LEFT)

        then:
        stage.keyboardFocus.name == 'Reload notes'

        cleanup:
        scope?.dispose()
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'an offered child Add shares the expanded heading and reserves its slot during drafting'() {
        given:
        view.setGoal('a', snapshot('a'))
        view.setGoal('history', snapshot('history', false, false))
        view.setSize(640, 800)
        def add = new TextButton('+ Subquest', skin)
        def buttons = { actors(view).findAll { it instanceof TextButton && it.text.toString() == '+ Subquest' } }
        def count = { actors(view.children.first()).find { it instanceof Label && it.text.toString() == '0/1' } }
        def center = { actor -> actor.localToStageCoordinates(new Vector2(actor.width, actor.height).scl(0.5f)) }

        expect:
        buttons().empty

        when:
        view.setGoalAuthoring('a', add, null)
        view.validate()
        def before = center(count())
        def titleWidth = view.findActor('goal:a').width

        then:
        buttons() == [add]
        Math.abs(center(add).y - before.y) <= 1
        center(add).x > before.x
        add.width >= 140 && add.height >= 48

        when:
        view.findActor('goal:a').fire(new ChangeListener.ChangeEvent())

        then:
        !view.isExpanded('a')
        buttons() == [add]

        when:
        def draft = new Label('New child', skin)
        view.setGoalAuthoring('a', null, draft)
        view.validate()

        then:
        buttons().empty
        draft.isDescendantOf(view)
        view.isExpanded('a')
        center(count()).epsilonEquals(before, 1f)
        view.findActor('goal:a').width == titleWidth
        intents.empty
    }

    def 'read only checkbox cannot dispatch writes even when a change event is delivered'() {
        given:
        view.setGoal('a', snapshot('a', false, false))
        when:
        checkbox('a').fire(new ChangeListener.ChangeEvent())
        then:
        checkbox('a').disabled
        intents.empty
    }
    def 'reopened completed children expose an acknowledged root reconciliation action'() {
        given:
        def previous = snapshot('a', true)
        def root = new ChecklistSnapshot.Entry('a', 'a-live', 'Goal a', null, 1, QuestStatus.ACTIVE, true, true)
        view.setGoal('a', new ChecklistSnapshot(root, previous.children, false))
        when:
        actors(view).find { it instanceof TextButton && it.text.toString() == 'Finish goal' }.fire(new ChangeListener.ChangeEvent())
        then:
        intents == ['a-live']
        checkbox('a').checked
    }
    def 'long task titles wrap inside a narrow view with a full 48-unit touch target'() {
        given:
        view.setGoal('a', snapshot('a')); view.setSize(288, 600)
        when:
        view.validate()
        def box = checkbox('a')
        then:
        box.width >= 48 && box.height >= 48
        box.width <= 288
        box.label.height > 18
    }
    def 'actual keyboard task activation preserves programmatic suppression and waits for acknowledgment'() {
        given:
        def previousGraphics = com.badlogic.gdx.Gdx.graphics
        def previousInput = com.badlogic.gdx.Gdx.input
        com.badlogic.gdx.Gdx.graphics = Stub(com.badlogic.gdx.Graphics) { getWidth() >> 320; getHeight() >> 600 }
        com.badlogic.gdx.Gdx.input = null
        def viewport = new com.badlogic.gdx.utils.viewport.ScreenViewport() {
            @Override void update(int width, int height, boolean center) { setWorldSize(width,height); setScreenBounds(0,0,width,height) }
        }
        def stage = new com.badlogic.gdx.scenes.scene2d.Stage(viewport, Stub(com.badlogic.gdx.graphics.g2d.Batch))
        def scope = new net.wti.ui.controls.focus.KeyboardFocusScope(stage)
        view.setGoal('a', snapshot('a')); view.setGoal('b', snapshot('b')); stage.addActor(view)
        when:
        stage.keyDown(com.badlogic.gdx.Input.Keys.TAB); stage.keyUp(com.badlogic.gdx.Input.Keys.TAB)
        stage.keyDown(com.badlogic.gdx.Input.Keys.TAB); stage.keyUp(com.badlogic.gdx.Input.Keys.TAB)
        then:
        stage.keyboardFocus.is(checkbox('a'))
        when:
        3.times { stage.keyDown(keycode) }
        stage.keyUp(keycode)
        then:
        intents == ['a-task']
        !checkbox('a').checked
        checkbox('a').disabled
        stage.keyboardFocus.is(checkbox('a'))
        view.isExpanded('a')
        when:
        view.setGoal('a', snapshot('a',true)); view.setPending('a',false)
        stage.keyDown(keycode); stage.keyUp(keycode)
        then:
        checkbox('a').checked
        intents == ['a-task']
        stage.keyboardFocus.is(checkbox('a'))
        when:
        stage.keyDown(com.badlogic.gdx.Input.Keys.TAB); stage.keyUp(com.badlogic.gdx.Input.Keys.TAB)
        then:
        stage.keyboardFocus.name == 'goal:b'
        cleanup:
        scope.dispose(); stage.dispose()
        com.badlogic.gdx.Gdx.graphics = previousGraphics; com.badlogic.gdx.Gdx.input = previousInput
        where:
        keycode << [com.badlogic.gdx.Input.Keys.ENTER, com.badlogic.gdx.Input.Keys.SPACE]
    }
    def 'keyboard goal recovery retains disabled focus through failure and retries without collapsing'() {
        given:
        def previousGraphics = com.badlogic.gdx.Gdx.graphics
        def previousInput = com.badlogic.gdx.Gdx.input
        com.badlogic.gdx.Gdx.graphics = Stub(com.badlogic.gdx.Graphics) { getWidth() >> 320; getHeight() >> 600 }
        com.badlogic.gdx.Gdx.input = null
        def viewport = new com.badlogic.gdx.utils.viewport.ScreenViewport() {
            @Override void update(int width, int height, boolean center) { setWorldSize(width,height); setScreenBounds(0,0,width,height) }
        }
        def stage = new com.badlogic.gdx.scenes.scene2d.Stage(viewport, Stub(com.badlogic.gdx.graphics.g2d.Batch))
        def scope = new net.wti.ui.controls.focus.KeyboardFocusScope(stage)
        def previous = snapshot('a', true)
        def root = new ChecklistSnapshot.Entry('a', 'a-live', 'Goal a', null, 1, QuestStatus.ACTIVE, true, true)
        view.setGoal('a', new ChecklistSnapshot(root, previous.children, false)); stage.addActor(view)
        def retry = { actors(view).find { it instanceof TextButton && it.text.toString() == 'Finish goal' } }
        when:
        2.times {
            stage.keyDown(com.badlogic.gdx.Input.Keys.TAB)
            stage.keyTyped('\t' as char)
            stage.keyUp(com.badlogic.gdx.Input.Keys.TAB)
        }
        then:
        stage.keyboardFocus.is(retry())
        !retry().disabled
        when:
        3.times { stage.keyDown(keycode) }
        stage.keyUp(keycode)
        then:
        intents == ['a-live']
        retry().disabled
        stage.keyboardFocus.is(retry())
        view.isExpanded('a')
        when:
        stage.keyDown(keycode); stage.keyUp(keycode)
        then:
        intents == ['a-live']
        stage.keyboardFocus.is(retry())
        view.isExpanded('a')
        when:
        view.setError('a', 'Save failed. Retry.')
        view.setPending('a', false)
        then:
        !retry().disabled
        stage.keyboardFocus.is(retry())
        view.isExpanded('a')
        when:
        3.times { stage.keyDown(keycode) }
        stage.keyUp(keycode); stage.keyUp(keycode)
        then:
        intents == ['a-live', 'a-live']
        retry().disabled
        stage.keyboardFocus.is(retry())
        checkbox('a').checked
        view.isExpanded('a')
        cleanup:
        scope.dispose(); stage.dispose()
        com.badlogic.gdx.Gdx.graphics = previousGraphics; com.badlogic.gdx.Gdx.input = previousInput
        where:
        keycode << [com.badlogic.gdx.Input.Keys.ENTER, com.badlogic.gdx.Input.Keys.SPACE]
    }

    def 'pending and acknowledgment preserve scroll offset and expansion through layout'() {
        given:
        (0..15).each { i -> view.setGoal('g' + i, snapshot('g' + i)) }
        def scroll = new ScrollPane(view, skin); scroll.setScrollingDisabled(true, false)
        scroll.setSize(320, 300); scroll.validate(); scroll.scrollY = 200
        def before = scroll.getScrollY()
        when:
        view.setPending('g8', true); scroll.validate()
        view.setGoal('g8', snapshot('g8', true)); view.setPending('g8', false); scroll.validate()
        then:
        scroll.getScrollY() == before
        view.isExpanded('g8')
    }
}
