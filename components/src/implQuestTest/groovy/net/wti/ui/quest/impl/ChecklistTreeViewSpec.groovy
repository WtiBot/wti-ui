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
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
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
        // No natives here, so no icon may be drawn on demand.
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(skin.get(Label.LabelStyle), null))
        NoteToolbarIcon.Kind.values().each { kind ->
            skin.add('lifequest-note-toolbar-' + kind.name(), new TextureRegionDrawable())
        }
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

    def 'a checked box can be unchecked only with an uncheck action and an acknowledged completion'() {
        given:
        def undone = []
        def rows = { QuestStatus status, Long at ->
            new ChecklistSnapshot(snapshot('a').root, [new ChecklistSnapshot.Entry('a-child', 'a-task', 'Brush', null, 1,
                    status, true, status == QuestStatus.ACTIVE, 'm', 0, false, at)], false)
        }
        view.setGoal('a', rows(QuestStatus.FINISHED, 5L))
        def task = checkbox('a')
        expect:
        task.checked && task.disabled
        when:
        view.setUncheck { undone << it }
        then:
        task.checked && !task.disabled
        when:
        task.fire(new ChangeListener.ChangeEvent())
        then: 'it stays checked until the undo is acknowledged'
        undone == ['a-task'] && intents.empty && task.checked && task.disabled
        when:
        view.setGoal('a', rows(QuestStatus.ACTIVE, 5L)); view.setPending('a', false)
        then:
        checkbox('a').is(task) && !task.checked && !task.disabled
        when:
        task.fire(new ChangeListener.ChangeEvent())
        then:
        intents == ['a-task'] && undone == ['a-task']
        when: 'a completion still waiting for the server has no time to undo'
        view.setGoal('a', rows(QuestStatus.FINISHED, null)); view.setPending('a', false)
        then:
        task.checked && task.disabled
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

    private Stage noteStage() {
        Gdx.graphics = Stub(Graphics) { getWidth() >> 800; getHeight() >> 480 }
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(width, height)
                setScreenBounds(0, 0, width, height)
            }
        }
        def label = skin.get(Label.LabelStyle)
        skin.add('default', new TextField.TextFieldStyle(label.font, Color.WHITE, null, null, null))
        new Stage(viewport, Stub(Batch)) {
            @Override Vector2 screenToStageCoordinates(Vector2 point) { point }
        }
    }

    def 'a completion receipt preserves a later draft without treating it as a navigation attempt'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def snapshotWith = { status ->
            def child = new ChecklistSnapshot.Entry('item', 'live-item', 'Item', null, 1,
                    status, true, status == QuestStatus.ACTIVE, 'member')
            new ChecklistSnapshot(snapshot('packing').root, [child], true)
        }
        stage.addActor(view)
        view.setGoal('packing', snapshotWith(QuestStatus.ACTIVE))
        def other = new TextButton('Refresh', skin)
        stage.addActor(other)

        when:
        view.findActor('task:item').fire(new ChangeListener.ChangeEvent())
        view.findActor('open:task:item').fire(new ChangeListener.ChangeEvent())
        view.findActor('note-pane-add').fire(new ChangeListener.ChangeEvent())
        view.findActor('quest-note-text').text = 'Keep this draft'
        stage.setKeyboardFocus(other)
        view.setGoal('packing', snapshotWith(QuestStatus.FINISHED))

        then:
        1 * notes.load('packing', 'member', _) >> { root, member, done ->
            done.accept(new ChecklistTreeView.NoteResult(0L, [], null))
        }
        0 * notes.switchBlocked()
        intents == ['live-item']
        stage.keyboardFocus.is(other)
        view.findActor('quest-note-text').text == 'Keep this draft'

        cleanup:
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'click and F2 switch clean notes but return to the unsaved edit with local guidance'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def scope = new net.wti.ui.controls.focus.KeyboardFocusScope(stage)
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def child = new ChecklistSnapshot.Entry('child', 'live-child', 'Child', null,
                1, null, false, false, 'child-member')
        view.setGoal('packing', new ChecklistSnapshot(snapshot('packing').root, [child], true))
        view.setSize(640, 480)
        stage.addActor(view)
        def click = { String id ->
            view.validate()
            def actor = view.findActor('quest-saved-note:' + id)
            def at = actor.localToStageCoordinates(new Vector2(actor.width, actor.height).scl(0.5f))
            assert stage.touchDown(at.x as int, at.y as int, 0, Input.Buttons.LEFT)
            stage.touchUp(at.x as int, at.y as int, 0, Input.Buttons.LEFT)
        }
        def f2 = { String id ->
            stage.setKeyboardFocus(view.findActor('quest-saved-note:' + id))
            stage.keyDown(Input.Keys.F2)
            stage.keyUp(Input.Keys.F2)
        }

        when:
        view.findActor('open:task:child').fire(new ChangeListener.ChangeEvent())
        view.validate()

        then:
        1 * notes.load('packing', 'child-member', _) >> { root, member, done ->
            done.accept(new ChecklistTreeView.NoteResult(0L, [], null))
        }
        !actors(view).any { it instanceof Label && it.text.toString() == 'No notes yet.' }

        when:
        view.findActor('Reload notes').fire(new ChangeListener.ChangeEvent())
        click('a')
        click('b')

        then:
        1 * notes.load('packing', 'child-member', _) >> { root, member, done ->
            done.accept(new ChecklistTreeView.NoteResult(2L, [
                    new ChecklistTreeView.NoteItem('a', 1L, 'First'),
                    new ChecklistTreeView.NoteItem('b', 2L, 'Second')], null))
        }
        stage.keyboardFocus.text == 'Second'
        view.findActor('quest-saved-note:a') != null

        when:
        f2('a')
        def editor = view.findActor('quest-note-edit')
        assert editor.text == 'First'
        editor.text = 'Unsent changes'
        editor.setCursorPosition(3)
        click('b')

        then:
        1 * notes.switchBlocked()
        stage.keyboardFocus.is(editor)
        editor.text == 'Unsent changes' && editor.cursorPosition == 3
        actors(view.findActor('Save').parent.parent).any {
            it instanceof Label && it.text.toString() == 'Save or cancel this edit first.'
        }

        when:
        f2('b')

        then:
        1 * notes.switchBlocked()
        stage.keyboardFocus.is(editor)
        editor.text == 'Unsent changes'
        intents.empty
        0 * notes._

        cleanup:
        scope?.dispose()
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'Esc keeps an edit to a saved note for this session, and Cancel or a changed note drops it (R022)'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def scope = new net.wti.ui.controls.focus.KeyboardFocusScope(stage)
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def child = new ChecklistSnapshot.Entry('child', 'live-child', 'Child', null,
                1, null, false, false, 'child-member')
        view.setGoal('packing', new ChecklistSnapshot(snapshot('packing').root, [child], true))
        view.setSize(640, 480)
        stage.addActor(view)
        def f2 = { String id ->
            view.validate()
            stage.setKeyboardFocus(view.findActor('quest-saved-note:' + id))
            stage.keyDown(Input.Keys.F2)
            stage.keyUp(Input.Keys.F2)
            view.findActor('quest-note-edit')
        }
        def esc = {
            stage.keyDown(Input.Keys.ESCAPE)
            stage.keyUp(Input.Keys.ESCAPE)
        }
        def notesAt = { long revisionA ->
            new ChecklistTreeView.NoteResult(2L, [
                    new ChecklistTreeView.NoteItem('a', revisionA, revisionA == 1L ? 'First' : 'First, changed elsewhere'),
                    new ChecklistTreeView.NoteItem('b', 2L, 'Second')], null)
        }

        when:
        view.findActor('open:task:child').fire(new ChangeListener.ChangeEvent())
        def editor = f2('a')
        editor.text = 'Unsent changes'
        editor.setCursorPosition(3)
        esc()

        then:
        1 * notes.load('packing', 'child-member', _) >> { root, member, done -> done.accept(notesAt(1L)) }
        0 * notes.change(*_)
        view.findActor('quest-note-edit') == null

        when: 'another note opens with its own text, and Esc on an unchanged edit keeps nothing'
        def other = f2('b')
        def otherText = other.text
        esc()
        def back = f2('a')

        then:
        otherText == 'Second'
        back.text == 'Unsent changes' && back.cursorPosition == 3
        0 * notes.change(*_)

        when: 'Cancel is an explicit discard'
        view.findActor('quest-note-edit').parent.parent.findActor('Cancel').fire(new ChangeListener.ChangeEvent())
        def fresh = f2('a')

        then:
        fresh.text == 'First'

        when: 'a kept edit never lands on a note that changed since'
        fresh.text = 'Kept against revision one'
        esc()
        view.reloadOpenNotes('packing', 'child-member')
        def changed = f2('a')

        then:
        1 * notes.load('packing', 'child-member', _) >> { root, member, done -> done.accept(notesAt(5L)) }
        changed.text == 'First, changed elsewhere'
        intents.empty

        cleanup:
        scope?.dispose()
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'the disclosure retains the same row and a dirty editor stays open during a scoped refresh'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def row = new ChecklistSnapshot.Entry('one', 'live-one', 'one', null, 1, null, false, false, 'member')
        view.setGoalOrder(['g','active'])
        view.setGoal('g', new ChecklistSnapshot(snapshot('g').root, [row], true))
        view.setGoal('active', snapshot('active'))
        def link = new TextButton('Archived...', skin)
        stage.addActor(view)
        def title = view.findActor('goal:g')

        expect:
        view.setGoalHeader('g', link, true)
        !view.findActor('goal:g')
        view.findActor('goal:active')
        view.children.peek() == link
        view.setGoalHeader('g', link, false)
        view.findActor('goal:g').is(title)

        when:
        view.findActor('open:task:one').fire(new ChangeListener.ChangeEvent())
        view.findActor('note-pane-add').fire(new ChangeListener.ChangeEvent())
        def input = view.findActor('quest-note-text')
        input.text = 'draft'
        input.fire(new ChangeListener.ChangeEvent())
        view.reloadOpenNotes('other','member')
        view.reloadOpenNotes('g','member')

        then:
        2 * notes.load('g','member',_) >> { root, member, done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [], null))
        }
        0 * notes.load(_,_,_)
        !view.setGoalHeader('g', link, true)
        input.text == 'draft'
        input.stage == stage

        cleanup:
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'a late read and a pending edit each coalesce posted updates until notes can reload'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def requests = []
        def notes = Stub(ChecklistTreeView.Notes) {
            load('g','one',_) >> { key, member, done -> requests << done }
        }
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def row = new ChecklistSnapshot.Entry('one', 'live-one', 'one', null, 1, null, false, false, 'one')
        view.setGoal('g', new ChecklistSnapshot(snapshot('g').root, [row], true))
        stage.addActor(view)
        def click = { name -> view.findActor(name).fire(new ChangeListener.ChangeEvent()) }
        def saved = new ChecklistTreeView.NoteResult(1L, [new ChecklistTreeView.NoteItem('a',1L,'saved')], null)

        when:
        click('open:task:one')
        view.reloadOpenNotes('g','one')
        requests[0].accept(saved)
        requests[1].accept(saved)
        click('quest-saved-note:a')
        view.reloadOpenNotes('g','one')
        view.reloadOpenNotes('g','one')

        then:
        requests.size() == 2

        when:
        click('Cancel')

        then:
        requests.size() == 3

        cleanup:
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'a blocked switch keeps the new note and its recovery action until reload'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def rows = ['one', 'two'].collect { id ->
            new ChecklistSnapshot.Entry(id, 'live-' + id, id, null, 1, null, false, false, id)
        }
        view.setGoal('g', new ChecklistSnapshot(snapshot('g').root, rows, true))
        stage.addActor(view)
        def click = { name -> view.findActor(name).fire(new ChangeListener.ChangeEvent()) }
        def list = new ChecklistTreeView.NoteResult(1L, [new ChecklistTreeView.NoteItem('a', 1L, 'Saved')], null)
        def message = 'List changed. Reload notes.'

        when:
        click('open:task:one')
        click('note-pane-add')
        def input = view.findActor('quest-note-text')
        input.text = 'My draft'
        input.fire(new ChangeListener.ChangeEvent())
        click('Save')
        click('open:task:two')

        then:
        1 * notes.load('g', 'one', _) >> { root, member, done -> done.accept(list) }
        1 * notes.append('g', 'one', 1L, _, 'My draft', _) >> { root, member, rev, id, text, done ->
            done.accept(new ChecklistTreeView.NoteResult(-409L, [], message))
        }
        1 * notes.switchBlocked()
        stage.keyboardFocus.name == 'Reload notes'
        view.findActor('quest-note-status').text.toString() == message
        input.disabled && input.text == 'My draft'

        when:
        click('Reload notes')
        click('quest-saved-note:a')
        input.text = ''
        click('quest-saved-note:a')

        then:
        1 * notes.load('g', 'one', _) >> { root, member, done -> done.accept(list) }
        1 * notes.switchBlocked()
        stage.keyboardFocus.name == 'quest-note-edit'
        view.findActor('quest-note-status') == null

        cleanup:
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'blocked switch to #destination keeps #mode focus visible in a short board'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def scope = new net.wti.ui.controls.focus.KeyboardFocusScope(stage)
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def children = ['first', 'second'].collect { id ->
            new ChecklistSnapshot.Entry(id, 'live-' + id, id, null, 1, null, false, false, id + '-member')
        }
        view.setGoal('packing', new ChecklistSnapshot(snapshot('packing').root, children, true))
        def pane = new ScrollPane(view, skin)
        pane.setScrollingDisabled(true, false)
        pane.setSize(640, 100)
        stage.addActor(pane)

        when:
        view.findActor('open:task:first').fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('packing', 'first-member', _) >> { root, member, done ->
            def saved = (1..12).collect { new ChecklistTreeView.NoteItem("n$it", it, "Saved $it") }
            done.accept(new ChecklistTreeView.NoteResult(12L, saved, null))
        }

        when:
        view.findActor(mode == 'new' ? 'note-pane-add' : 'quest-saved-note:n1').fire(new ChangeListener.ChangeEvent())
        def editor = stage.keyboardFocus
        def draft = 'Unsent line\n' * 12
        editor.text = draft
        editor.setCursorPosition(draft.length())
        pane.validate()
        stage.act(0f)
        if (mode == 'delete') {
            stage.keyDown(Input.Keys.F8)
            stage.keyUp(Input.Keys.F8)
        }
        def focus = stage.keyboardFocus
        if (destination == 'title') {
            def title = view.findActor('open:task:second')
            stage.setKeyboardFocus(title)
            title.fire(new ChangeListener.ChangeEvent())
        } else {
            stage.setKeyboardFocus(view.findActor('quest-saved-note:n12'))
            stage.keyDown(Input.Keys.F2)
            stage.keyUp(Input.Keys.F2)
        }
        pane.validate()
        stage.act(0f)
        pane.layout()

        then:
        1 * notes.switchBlocked()
        0 * notes._
        stage.keyboardFocus.is(focus)
        editor.text == draft
        def target = mode == 'delete' ? focus : editor.viewport()
        def bottom = target.localToStageCoordinates(new Vector2()).y
        bottom >= 0 && bottom + target.height <= pane.height
        actors(view).any { it instanceof Label && it.text.toString() == guidance }
        intents.empty

        when:
        pane.setSize(640, 260)
        pane.validate()
        stage.act(0f)
        pane.layout()

        then:
        if (mode != 'delete') {
            def warning = view.findActor('quest-note-warning')
            def cancel = view.findActor('Cancel')
            assert warning.text.toString() == guidance
            assert warning.parent.is(cancel.parent)
            assert warning.x >= cancel.right
            assert warning.style.fontColor.r > warning.style.fontColor.b
            assert warning.getTouchable() == Touchable.disabled
            def bottomY = warning.localToStageCoordinates(new Vector2()).y
            assert bottomY >= 0 && bottomY + warning.height <= pane.height
        }

        when: 'the user restores the original text'
        if (mode != 'delete') {
            editor.text = mode == 'new' ? '' : 'Saved 1'
            editor.fire(new ChangeListener.ChangeEvent())
        }

        then:
        mode == 'delete' || view.findActor('quest-note-warning').text.toString().isEmpty()
        stage.keyboardFocus.is(focus)
        0 * notes._

        cleanup:
        scope?.dispose()
        stage?.dispose()
        Gdx.graphics = previousGraphics

        where:
        mode     | destination | guidance
        'edit'   | 'title'     | 'Save or cancel this edit first.'
        'edit'   | 'note'      | 'Save or cancel this edit first.'
        'new'    | 'title'     | 'Save or discard this draft first.'
        'new'    | 'note'      | 'Save or discard this draft first.'
        'delete' | 'note'      | 'Confirm or cancel deletion first.'
    }

    def 'editing the fourth saved note keeps actions beside its draft through resize, scroll and cancelled deletion'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def scope = new net.wti.ui.controls.focus.KeyboardFocusScope(stage)
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def child = new ChecklistSnapshot.Entry('child', 'live-child', 'Wrapping ' * 18, null,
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
            def saved = (1..16).collect {
                new ChecklistTreeView.NoteItem("n$it", it, it == 3 ? 'Earlier note ' * 14 : "Saved $it")
            }
            done.accept(new ChecklistTreeView.NoteResult(16L, saved, null))
        }

        when:
        def fourth = view.findActor('quest-saved-note:n4')
        stage.setKeyboardFocus(fourth)
        pane.validate()
        pane.scrollY = view.height - fourth.localToAscendantCoordinates(view, new Vector2()).y - pane.height
        pane.updateVisualScroll()
        pane.layout()
        assert Math.abs(fourth.localToStageCoordinates(new Vector2()).y) <= 1
        stage.keyDown(Input.Keys.F2)
        stage.keyUp(Input.Keys.F2)
        def edit = view.findActor('quest-note-edit')
        edit.text = 'Unsent fourth draft'
        def actions = ['Save', 'Cancel', 'Delete note'].collect { view.findActor(it) }
        def initialHeight = open.height
        def third = view.findActor('quest-saved-note:n3')
        def initialThirdHeight = third.height

        then:
        stage.keyboardFocus.is(edit)
        [800, 640].each { width ->
            pane.setSize(width, 220)
            pane.validate()
            pane.layout()
            stage.act(0f)
            pane.validate()
            pane.layout()
            if (width == 640) {
                assert open.height > initialHeight
                assert third.height > initialThirdHeight
            }
            assert pane.getScrollY() > 0
            def top = edit.localToStageCoordinates(new Vector2(0, edit.height)).y
            def bottom = edit.localToStageCoordinates(new Vector2()).y
            def positions = actions.collect { it.localToStageCoordinates(new Vector2()) }
            assert top <= pane.height
            assert positions.indices.every { i ->
                positions[i].y >= 0 && positions[i].y + actions[i].height <= bottom
            }
            assert positions[0].x + actions[0].width <= positions[1].x
            assert positions[1].x + actions[1].width <= positions[2].x
            assert actions.every { it.width >= 36 && it.height >= 36 }
            if (width == 800) {
                // Start the resize with the action strip just inside the lower edge.
                pane.scrollY = view.height - actions.first().localToAscendantCoordinates(view, new Vector2()).y - pane.height
                pane.updateVisualScroll()
                pane.layout()
                assert Math.abs(actions.first().localToStageCoordinates(new Vector2()).y) <= 1
            }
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
        view.findActor('Save').localToStageCoordinates(new Vector2()).y >= 0
        0 * notes._

        when:
        stage.keyDown(Input.Keys.TAB)
        stage.keyUp(Input.Keys.TAB)

        then:
        stage.keyboardFocus.name == 'Save'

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

        when:
        view.findActor('note-pane-add').fire(new ChangeListener.ChangeEvent())
        assert stage.keyboardFocus.name == 'quest-note-text'
        stage.keyDown(Input.Keys.TAB)
        stage.keyUp(Input.Keys.TAB)
        assert stage.keyboardFocus.name == 'Cancel'
        stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)

        then:
        stage.keyboardFocus?.name == 'note-pane-add'
        view.findActor('quest-note-text') == null
        0 * notes._

        cleanup:
        scope?.dispose()
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'waiting nested rows open their own notes and retain the draft across renames'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        stage.addActor(view)
        def rows = { String name ->
            def parent = new ChecklistSnapshot.Entry('a1', 'p', 'Parent', null, 1, null, false, false, 'one', 0, true)
            def nested = new ChecklistSnapshot.Entry('a2', 'n', name, null, 1, null, false, false, 'one/two', 1, true)
            def leaf = new ChecklistSnapshot.Entry('a3', 'l', 'Leaf', null, 1, null, false, false, 'one/two/three', 2, false)
            new ChecklistSnapshot(snapshot('a').root, [parent, nested, leaf], true)
        }
        view.setGoal('a', rows('Nested'))
        def title = view.findActor('open:task:a2')

        when:
        title.fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('a', 'one/two', _) >> { root, member, done ->
            done.accept(new ChecklistTreeView.NoteResult(0L, [], null))
        }
        !title.disabled
        view.findActor('task:a2').disabled
        !view.findActor('task:a3').disabled

        when:
        view.findActor('note-pane-add').fire(new ChangeListener.ChangeEvent())
        def draft = view.findActor('quest-note-text')
        draft.text = 'Do not lose me'
        view.setGoal('a', rows('Renamed'))

        then:
        view.findActor('open:task:a2').is(title)
        title.text.toString() == 'Renamed'
        view.findActor('quest-note-text').is(draft)
        draft.text == 'Do not lose me'
        intents.empty

        cleanup:
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'paired title and add buttons stay aligned with a single action at #width px'() {
        given:
        view = new ChecklistTreeView(skin, { key -> intents << key }, null, true)
        view.setGoal('a', snapshot('a'))
        view.setSize(width, 580)
        def pair = { ->
            def holder = new Table(skin)
            holder.add(new TextButton('Edit', skin)).size(48)
            holder.add(new TextButton('+', skin)).size(48)
            holder
        }
        def header = pair()
        def child = pair()
        def right = { actor -> actor.localToStageCoordinates(new Vector2(actor.width, 0)).x }

        when:
        view.setGoalAuthoring('a', header, null)
        view.setGoalAuthoring('a', 'a-child', child, null)
        view.validate()

        then:
        header.width == 96 && child.width == 96
        Math.abs(right(header) - right(child)) <= 1

        when:
        def single = new TextButton('+', skin)
        view.setGoalAuthoring('a', 'a-child', single, null)
        view.validate()

        then:
        single.width == 48
        Math.abs(right(header) - right(single)) <= 1

        where:
        width << [640, 800]
    }

    def 'append follows the selected subtree and rename stays at its title at #width px'() {
        given:
        view = new ChecklistTreeView(skin, { key -> intents << key }, null, true)
        def children = [0, 1, 2, 1, 0].withIndex().collect { depth, i ->
            new ChecklistSnapshot.Entry("q$i", "l$i", "Item $i", null, 1, null, false, false, "m$i", depth, false)
        }
        view.setGoal('a', new ChecklistSnapshot(snapshot('a').root, children, true))
        view.setSize(width, 780)
        def add = new TextButton('+', skin)
        def draft = new Label('Draft', skin)
        draft.name = 'new-subquest-inline'
        def rename = new Label('Rename', skin)
        rename.name = 'rename-quest-inline'
        def pos = { actor -> actor.localToStageCoordinates(new Vector2()) }
        def task = { i -> view.findActor('task:q' + i) }

        when:
        view.setGoalAuthoring('a', 'q1', add, draft)
        view.validate()

        then:
        pos(task(2)).y > pos(draft).y
        pos(draft).y > pos(task(3)).y
        // The words start where the new row's title will: right after its checkbox.
        Math.abs(pos(draft).x - pos(task(2)).x) <= 1
        pos(task(2)).x - pos(task(1)).x == 24

        when:
        view.setGoalAuthoring('a', 'q1', add, rename)
        view.validate()

        then:
        !draft.isDescendantOf(view)
        Math.abs(pos(rename).y + rename.height / 2 - pos(task(1)).y - task(1).height / 2) <= 1
        pos(rename).x > pos(task(1)).x
        !view.findActor('open:task:q1')

        when:
        view.setGoalAuthoring('a', 'q1', add, null)
        view.setGoalAuthoring('a', null, rename)
        view.validate()

        then:
        !view.findActor('goal:a')
        pos(rename).y > pos(task(0)).y
        view.findActor('open:task:q1')
        intents.empty

        where:
        width << [640, 800]
    }

    def 'a member Add has its own slot and draft independent of notes or parent completion'() {
        given:
        view = new ChecklistTreeView(skin, { key -> intents << key }, null, true)
        def parent = new ChecklistSnapshot.Entry('parent', 'p', 'Parent', null, 1, null, false, false, 'member', 0, true)
        def leaf = new ChecklistSnapshot.Entry('leaf', 'l', 'Leaf', null, 1, null, false, false, null, 1, false)
        view.setGoal('a', new ChecklistSnapshot(snapshot('a').root, [parent, leaf], true))
        def add = new TextButton('+', skin)
        def deeper = new TextButton('+', skin)
        def draft = new Label('New child', skin)
        def center = { a -> a.localToStageCoordinates(new Vector2(a.width, a.height).scl(0.5f)) }

        when:
        view.setSize(640, 800)
        view.setGoalAuthoring('a', 'parent', add, null)
        view.setGoalAuthoring('a', 'leaf', deeper, null)
        view.validate()
        then:
        view.findActor('task:parent').disabled
        !view.findActor('task:leaf').disabled
        add.width == 48 && deeper.height == 48
        Math.abs(center(add).x - center(deeper).x) <= 1
        center(view.findActor('task:leaf')).x > center(view.findActor('task:parent')).x

        when:
        view.setGoalAuthoring('a', 'leaf', null, draft)
        view.findActor('task:leaf').fire(new ChangeListener.ChangeEvent())
        view.findActor('goal:a').fire(new ChangeListener.ChangeEvent())
        then:
        view.isExpanded('a')
        draft.isDescendantOf(view)
        view.findActor('task:leaf').disabled
        !deeper.isDescendantOf(view)
        add.isDescendantOf(view)
        intents.empty

        when:
        view.setGoalAuthoring('a', 'leaf', null, null)
        view.setGoalAuthoring('a', 'parent', null, null)
        then:
        !draft.isDescendantOf(view)
        !add.isDescendantOf(view)
        !view.findActor('task:leaf').disabled
    }

    def 'completion of the last child cannot silently close a root draft'() {
        given:
        view.setGoal('a', snapshot('a'))
        def draft = new Label('Keep me', skin)
        when:
        view.setGoalAuthoring('a', null, draft)
        checkbox('a').fire(new ChangeListener.ChangeEvent())
        then:
        intents.empty
        checkbox('a').disabled
        draft.isDescendantOf(view)
        when:
        view.setGoalAuthoring('a', null, null)
        then:
        !checkbox('a').disabled
    }

    def 'an offered child Add shares the expanded heading and reserves its slot during drafting'() {
        given:
        view.setGoal('a', snapshot('a'))
        view.setGoal('history', snapshot('history', false, false))
        view.setSize(640, 800)
        def add = new TextButton('+', skin)
        def buttons = { actors(view).findAll { it instanceof TextButton && it.text.toString() == '+' } }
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
        add.width >= 48 && add.height >= 48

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
    def 'Space toggles the tabbed group and note title once on release while preserving drafts'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def scope = new net.wti.ui.controls.focus.KeyboardFocusScope(stage)
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def item = new ChecklistSnapshot.Entry('item', 'live', 'Item', null, 1, null, false, false, 'slot')
        view.setGoal('a', new ChecklistSnapshot(snapshot('a').root, [item], true))
        view.setSize(640, 480)
        stage.addActor(view)
        view.validate()
        def press = { key -> stage.keyDown(key); stage.keyUp(key) }

        when:
        press(Input.Keys.TAB)
        3.times { stage.keyDown(Input.Keys.SPACE) }

        then:
        stage.keyboardFocus.name == 'goal:a'
        view.isExpanded('a')

        when:
        2.times { stage.keyUp(Input.Keys.SPACE) }

        then:
        !view.isExpanded('a')
        stage.keyboardFocus.name == 'goal:a'

        when:
        press(Input.Keys.SPACE)
        view.validate()
        press(Input.Keys.TAB)
        assert stage.keyboardFocus.name == 'task:item'
        press(Input.Keys.TAB)
        3.times { stage.keyDown(Input.Keys.SPACE) }

        then:
        view.isExpanded('a')
        stage.keyboardFocus.name == 'open:task:item'
        view.findActor('note-pane-add') == null
        0 * notes._

        when:
        2.times { stage.keyUp(Input.Keys.SPACE) }
        assert view.findActor('note-pane-add') != null
        press(Input.Keys.SPACE)
        assert view.findActor('note-pane-add') == null
        press(Input.Keys.SPACE)
        view.findActor('note-pane-add').fire(new ChangeListener.ChangeEvent())
        def draft = stage.keyboardFocus
        draft.text = 'Still typing'
        stage.setKeyboardFocus(view.findActor('open:task:item'))
        press(Input.Keys.SPACE)

        then:
        2 * notes.load('a', 'slot', _) >> { root, member, done ->
            done.accept(new ChecklistTreeView.NoteResult(0L, [], null))
        }
        1 * notes.switchBlocked()
        0 * notes._
        stage.keyboardFocus.is(draft)
        draft.text == 'Still typing'
        view.isExpanded('a')
        intents.empty

        cleanup:
        scope?.dispose()
        stage?.dispose()
        Gdx.graphics = previousGraphics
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

    def 'compact save and cancel follow the fourth note rather than the list header at width #width'() {
        given:
        def labelStyle = skin.get(Label.LabelStyle)
        skin.add('default', new TextField.TextFieldStyle(labelStyle.font,
                com.badlogic.gdx.graphics.Color.WHITE, null, null, null))
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(labelStyle, null))
        def regular = skin.get(TextButton.TextButtonStyle)
        regular.up = new TextureRegionDrawable()
        regular.over = new TextureRegionDrawable()
        regular.down = new TextureRegionDrawable()
        NoteToolbarIcon.Kind.values().each { kind ->
            skin.add('lifequest-note-toolbar-' + kind.name(), new TextureRegionDrawable())
        }
        def oldGraphics = com.badlogic.gdx.Gdx.graphics
        com.badlogic.gdx.Gdx.graphics = Stub(com.badlogic.gdx.Graphics) { getWidth() >> 800; getHeight() >> 600 }
        def viewport = new com.badlogic.gdx.utils.viewport.ScreenViewport() {
            @Override void update(int w, int h, boolean center) {
                setWorldSize(w, h)
                setScreenBounds(0, 0, w, h)
            }
        }
        def stage = new com.badlogic.gdx.scenes.scene2d.Stage(viewport, Stub(com.badlogic.gdx.graphics.g2d.Batch))
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        stage.addActor(view)
        def row = new ChecklistSnapshot.Entry('child', 'live-child', 'Child', null,
                1, null, false, false, 'child-member')
        view.setGoal('packing', new ChecklistSnapshot(snapshot('packing').root, [row], true))
        def find = { String name -> actors(view).find { it.name == name } }
        def fire = { String name -> find(name).fire(new ChangeListener.ChangeEvent()) }
        def savedNotes = (1..5).collect { new ChecklistTreeView.NoteItem("R00${it}".toString(), 1L, "Note ${it}".toString()) }

        when:
        fire('open:task:child')

        then:
        1 * notes.load('packing', 'child-member', _) >> { String root, String member, java.util.function.Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, savedNotes, null))
        }
        find('Save') == null
        def header = find('Reload notes').parent
        def pencil = find('note-pane-add')
        pencil instanceof ImageButton
        pencil.style.imageUp.is(skin.get('lifequest-note-toolbar-PENCIL', TextureRegionDrawable))
        pencil.style.up == null
        pencil.style.over == null
        pencil.style.down == null

        when:
        def fourthRow = find('quest-saved-note:R004').parent
        fire('quest-saved-note:R004')
        def editor = find('quest-note-edit')
        editor.text = 'Unsaved R004 text'
        def actionStrip = find('Save').parent
        view.setSize(800f, view.prefHeight)
        view.validate()
        view.setSize(width as float, view.prefHeight)
        view.validate()

        then:
        editor.isDescendantOf(fourthRow)
        actionStrip.isDescendantOf(fourthRow)
        pencil.width == 48 && pencil.height == 48
        find('Save').style.up == null
        find('Save').width >= 48 && find('Save').height >= 48
        find('Cancel').parent.is(actionStrip)
        find('Delete note').parent.is(actionStrip)
        !actionStrip.isDescendantOf(header)
        find('Reload notes').parent.is(header)
        editor.text == 'Unsaved R004 text'
        stage.keyboardFocus.is(editor)
        actors(view).count { it.name == 'Save' } == 1

        when:
        fire('Cancel')
        fire('note-pane-add')

        then:
        0 * notes._
        find('quest-saved-note:R004').parent.is(fourthRow)
        find('quest-note-edit') == null
        def body = find('quest-note-text')
        body.isDescendantOf(find('Save').parent.parent)
        body.isDescendantOf(find('Cancel').parent.parent)
        !find('Save').isDescendantOf(header)

        cleanup:
        stage?.dispose()
        com.badlogic.gdx.Gdx.graphics = oldGraphics

        where:
        width << [640, 400]
    }


    def 'an optional saved-note preview gets only the acknowledged note and leaves raw editing intact'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        def child = new ChecklistSnapshot.Entry('child', 'live-child', 'Child', null,
                1, null, false, false, 'child-member')
        view.setGoal('packing', new ChecklistSnapshot(snapshot('packing').root, [child], true))
        stage.addActor(view)
        def item = new ChecklistTreeView.NoteItem('fixture', 3L, '(detail)<-{ raw }')
        def ordinary = new ChecklistTreeView.NoteItem('other', 4L, 'Other raw note')
        def preview = new Table(skin)
        preview.name = 'fixture-preview'

        when:
        view.findActor('open:task:child').fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('packing', 'child-member', _) >> { root, member, done ->
            done.accept(new ChecklistTreeView.NoteResult(4L, [item, ordinary], null))
        }
        1 * notes.savedNotePreview('packing', 'child-member', item, skin) >> preview
        1 * notes.savedNotePreview('packing', 'child-member', ordinary, skin) >> null
        0 * notes._
        view.findActor('fixture-preview').is(preview)
        view.findActor('quest-saved-note:fixture').text.toString() == item.text
        view.findActor('quest-saved-note:other').text.toString() == ordinary.text
        stage.keyboardFocus.is(view.findActor('quest-saved-note:fixture'))

        when:
        view.findActor('quest-saved-note:fixture').fire(new ChangeListener.ChangeEvent())

        then:
        0 * notes._
        view.findActor('quest-note-edit').text == item.text

        cleanup:
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    interface PromotingNotes extends ChecklistTreeView.Notes, ChecklistTreeView.CommentPromotion {}

    def 'a comment becomes a quest with one button, unless its edit is unsaved or the host refuses'() {
        given:
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def notes = Mock(PromotingNotes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        stage.addActor(view)
        def row = new ChecklistSnapshot.Entry('child', 'live-child', 'Child', null,
                1, null, false, false, 'child-member')
        view.setGoal('packing', new ChecklistSnapshot(snapshot('packing').root, [row], true))
        def find = { String name -> actors(view).find { it.name == name } }
        def fire = { String name -> find(name).fire(new ChangeListener.ChangeEvent()) }
        def saved = ['R001', 'R002'].collect { new ChecklistTreeView.NoteItem(it, 1L, 'Note ' + it) }
        def answer
        notes.load(*_) >> { args -> args[2].accept(new ChecklistTreeView.NoteResult(1L, saved, null)) }

        when:
        fire('open:task:child')
        fire('quest-saved-note:R001')

        then:
        (1.._) * notes.canPromote('packing', 'child-member') >> false
        find('Delete note') != null
        find('Make it a quest') == null

        when:
        fire('Cancel')
        fire('quest-saved-note:R001')
        find('quest-note-edit').text = 'changed'
        fire('Make it a quest')

        then:
        (1.._) * notes.canPromote('packing', 'child-member') >> true
        0 * notes.promote(*_)
        find('quest-note-edit').text == 'changed'

        when:
        find('quest-note-edit').text = 'Note R001'
        fire('Make it a quest')

        then:
        1 * notes.promote('packing', 'child-member', saved[0], _) >> { args -> answer = args[3] }
        find('Make it a quest').disabled
        find('quest-note-edit').disabled

        when:
        answer.accept(new ChecklistTreeView.NoteResult(-1L, [], 'No room'))

        then:
        !find('Make it a quest').disabled
        actors(view).any { it instanceof Label && it.text.toString() == 'No room' }

        when:
        fire('Make it a quest')
        answer.accept(new ChecklistTreeView.NoteResult(2L, [saved[1]], null, 'R001'))

        then:
        1 * notes.promote('packing', 'child-member', saved[0], _) >> { args -> answer = args[3] }
        find('quest-note-edit') == null
        find('quest-saved-note:R001') == null
        find('quest-saved-note:R002') != null

        cleanup:
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'compact help wraps inside one background and keeps its button focused'() {
        given:
        String option = 'lifequest.practice.noteEditorFirst'
        String previous = System.setProperty(option, 'true')
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def shared = skin.get('lifequest-note-tooltip', TextTooltip.TextTooltipStyle)
        shared.background = new BaseDrawable()
        shared.label = new Label.LabelStyle(shared.label)
        shared.label.background = new BaseDrawable()
        def panel = new Table(skin)
        stage.viewport.update(320, 480, true)
        panel.setBounds(0, 0, 320, 320)
        stage.addActor(panel)
        def editor = new NoteTextArea('', skin)
        def chrome = new NotePanelChrome(panel, editor, new Label('', skin), {}, {}, {}, {}, {})
        chrome.apply(false, true, false, false, false)
        chrome.focusDraft()
        panel.validate()
        def help = panel.findActor('Help')
        def tip = help.listeners.find { it instanceof NoteTooltip }

        when:
        stage.keyboardFocus = help
        help.fire(new ChangeListener.ChangeEvent())

        then:
        stage.keyboardFocus.is(help)
        help.width >= 48 && help.height >= 34
        tip.container.background.is(shared.background)
        tip.actor.style.background == null
        shared.label.background != null
        tip.actor.text.toString() == panel.findActor('quest-note-key-help').text.toString()
        tip.actor.glyphLayout.height > tip.actor.style.font.capHeight
        tip.container.width + 2 * tip.manager.edgeDistance <= stage.width

        cleanup:
        if (previous == null) System.clearProperty(option)
        else System.setProperty(option, previous)
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'editor-first notes skip passive buttons and keep draft or recovery actions conditional'() {
        given:
        String option = 'lifequest.practice.noteEditorFirst'
        String previous = System.setProperty(option, 'true')
        def previousGraphics = Gdx.graphics
        def stage = noteStage()
        def notes = Mock(ChecklistTreeView.Notes)
        view = new ChecklistTreeView(skin, { key -> intents << key }, notes, true)
        stage.addActor(view)
        def row = new ChecklistSnapshot.Entry('child', 'live-child', 'Child', null, 1, null, false, false, 'member')
        view.setGoal('root', new ChecklistSnapshot(snapshot('root').root, [row], true))
        def click = { String name -> view.findActor(name).fire(new ChangeListener.ChangeEvent()) }

        when:
        click('open:task:child')

        then:
        1 * notes.load('root', 'member', _) >> { String root, String member, java.util.function.Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(1L, [], null))
        }
        def editor = view.findActor('quest-note-text')
        stage.keyboardFocus.is(editor)
        editor.messageText == 'Add comment'
        view.findActor('Help')
        ['note-pane-add', 'Close subquest', 'Reload notes', 'Save note', 'Cancel'].every { !view.findActor(it) }

        when:
        editor.text = 'Keep this unsaved text'
        editor.fire(new ChangeListener.ChangeEvent())
        // Save and discard join the row above the field while there is text (James, history #32).
        assert ['Help', 'Save note', 'Cancel'].every { view.findActor(it).isDescendantOf(view.findActor('quest-note-actions')) }
        click('Save note')

        then:
        1 * notes.append('root', 'member', 1L, _, 'Keep this unsaved text', _) >>
                { String root, String member, long revision, String operation, String text, java.util.function.Consumer done ->
                    done.accept(new ChecklistTreeView.NoteResult(-409L, [], 'Synthetic conflict'))
                }
        editor.text == 'Keep this unsaved text'
        editor.disabled
        view.findActor('Reload notes')
        view.findActor('Cancel')

        when:
        click('Reload notes')
        stage.setKeyboardFocus(editor)
        stage.keyDown(Input.Keys.ESCAPE)
        stage.keyUp(Input.Keys.ESCAPE)

        then: 'with no device drafts (the phone), Esc steps out and keeps the comment (R022)'
        1 * notes.load('root', 'member', _) >> { String root, String member, java.util.function.Consumer done ->
            done.accept(new ChecklistTreeView.NoteResult(2L, [], null))
        }
        editor.text == 'Keep this unsaved text'
        !stage.keyboardFocus.is(editor)
        !view.findActor('Reload notes')
        view.findActor('Save note')
        view.findActor('quest-note-text').is(editor)

        when: 'leaving still asks to save or discard it first'
        click('open:task:child')

        then:
        view.findActor('quest-note-text').is(editor)
        editor.text == 'Keep this unsaved text'
        1 * notes.switchBlocked()
        0 * notes._

        when: 'Cancel is what throws it away'
        click('Cancel')

        then:
        editor.text.empty
        !view.findActor('Save note')

        when:
        click('open:task:child')

        then:
        !view.findActor('quest-note-text')
        0 * notes._

        cleanup:
        if (previous == null) System.clearProperty(option)
        else System.setProperty(option, previous)
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }
}
