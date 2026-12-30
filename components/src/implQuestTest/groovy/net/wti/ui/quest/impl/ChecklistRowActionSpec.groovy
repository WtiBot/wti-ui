package net.wti.ui.quest.impl

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.quest.api.ChecklistSnapshot
import net.wti.quest.api.QuestStatus
import net.wti.ui.controls.focus.KeyboardFocusScope
import spock.lang.Isolated
import spock.lang.Specification

@Isolated
class ChecklistRowActionSpec extends Specification {
    Application previousApp
    Graphics previousGraphics
    Skin skin
    List<String> intents = []

    def setup() {
        previousApp = Gdx.app
        previousGraphics = Gdx.graphics
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
        }
        skin = new ChecklistHookSkin()
    }

    def cleanup() {
        Gdx.app = previousApp
        Gdx.graphics = previousGraphics
    }

    static List<Actor> actors(Group group) {
        group.children.toList().collectMany { [it] + (it instanceof Group ? actors(it) : []) }
    }

    static ChecklistSnapshot.Entry entry(String defKey, String liveKey, String title,
                                         String member = null, String description = null,
                                         QuestStatus status = null, boolean complete = false) {
        new ChecklistSnapshot.Entry(defKey, liveKey, title, description, 1, status, complete, true, member)
    }

    Stage newStage() {
        Gdx.graphics = Stub(Graphics) { getWidth() >> 640; getHeight() >> 480 }
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(width, height)
                setScreenBounds(0, 0, width, height)
            }
        }
        new Stage(viewport, Stub(Batch)) {
            @Override Vector2 screenToStageCoordinates(Vector2 point) { point }
        }
    }

    def 'no factory and null-returning factory preserve row parent, layout, and tab order'() {
        given:
        def stage = newStage()
        def baseline = new ChecklistTreeView(skin, { intents << it })
        def withNullFactory = new ChecklistTreeView(skin, { intents << it })
        def root = entry('goal', 'goal-live', 'Goal', null, 'Goal description')
        def first = entry('a', 'live-a', 'First', 'm-a', 'First description')
        def second = entry('b', 'live-b', 'Second', 'm-b')
        def snap = new ChecklistSnapshot(root, [first, second], true)
        def seen = []
        withNullFactory.setRowActionFactory({ ChecklistSnapshot.Entry e, Skin s ->
            seen << [entry: e, skin: s]
            null
        } as ChecklistTreeView.RowActionFactory)

        when:
        baseline.setGoal('goal', snap)
        withNullFactory.setGoal('goal', snap)
        baseline.setSize(480, 400)
        withNullFactory.setSize(480, 400)
        baseline.validate()
        withNullFactory.validate()

        then:
        seen.size() == 3
        seen[0].entry.is(root) && seen[0].skin.is(skin)
        seen[1].entry.is(first) && seen[1].skin.is(skin)
        seen[2].entry.is(second) && seen[2].skin.is(skin)
        withNullFactory.prefWidth == baseline.prefWidth
        withNullFactory.prefHeight == baseline.prefHeight
        def baseBoxA = baseline.findActor('task:a')
        def baseBoxB = baseline.findActor('task:b')
        def nullBoxA = withNullFactory.findActor('task:a')
        def nullBoxB = withNullFactory.findActor('task:b')
        baseBoxA.parent.is(baseBoxB.parent)
        nullBoxA.parent.is(nullBoxB.parent)
        nullBoxA.width == baseBoxA.width && nullBoxA.height == baseBoxA.height
        nullBoxB.width == baseBoxB.width && nullBoxB.height == baseBoxB.height

        when: 'tab order matches identically on separate-action Notes rows'
        def notes = Stub(ChecklistTreeView.Notes)
        def baseNotes = new ChecklistTreeView(skin, { intents << it }, notes, true)
        def nullNotes = new ChecklistTreeView(skin, { intents << it }, notes, true)
        nullNotes.setRowActionFactory({ e, s -> null } as ChecklistTreeView.RowActionFactory)
        baseNotes.setGoal('goal', snap)
        nullNotes.setGoal('goal', snap)
        def tabOrder = { ChecklistTreeView tree ->
            stage.clear()
            def scope = new KeyboardFocusScope(stage)
            try {
                stage.addActor(tree)
                tree.setSize(480, 400)
                tree.validate()
                (1..8).collect {
                    assert stage.keyDown(Input.Keys.TAB)
                    stage.keyUp(Input.Keys.TAB)
                    assert stage.keyboardFocus?.name
                    stage.keyboardFocus.name
                }
            } finally {
                scope.dispose()
            }
        }

        then:
        def expected = tabOrder(baseNotes)
        expected.containsAll(['goal:goal', 'open:task:a', 'open:task:b'])
        tabOrder(nullNotes) == expected
        intents.empty

        cleanup:
        stage?.dispose()
    }

    def 'factory receives exact entry definitionKey, liveKey (including null vs UUID), and Skin for root and children'() {
        given:
        def notes = Mock(ChecklistTreeView.Notes)
        def view = new ChecklistTreeView(skin, { intents << it }, notes, true)
        def stage = newStage()
        stage.addActor(view)
        def projectedUuid = new UUID(0L, 1L).toString()
        def root = entry('qdef:root', null, 'Root goal', null, 'Root notes')
        def projected = entry('qdef:proj', projectedUuid, 'Projected task', 'm-proj')
        def omitted = entry('qdef:omit', null, 'Omitted task', 'm-omit')
        def received = [:]
        def clicked = []
        view.setRowActionFactory({ ChecklistSnapshot.Entry e, Skin s ->
            assert s.is(skin)
            received[e.definitionKey] = e
            if (e.definitionKey == 'qdef:omit') {
                return null
            }
            def btn = new TextButton('Act', s)
            btn.name = 'row-action:' + e.definitionKey
            btn.addListener(new ChangeListener() {
                @Override void changed(ChangeEvent event, Actor actor) {
                    clicked << [definitionKey: e.definitionKey, liveKey: e.liveKey]
                }
            })
            btn
        } as ChecklistTreeView.RowActionFactory)

        when:
        view.setGoal('qdef:root', new ChecklistSnapshot(root, [projected, omitted], true))
        view.setSize(480, 400)
        view.validate()

        then:
        received.keySet() == ['qdef:root', 'qdef:proj', 'qdef:omit'] as Set
        received['qdef:root'].is(root) && received['qdef:root'].liveKey == null
        received['qdef:proj'].is(projected) && received['qdef:proj'].liveKey == projectedUuid
        received['qdef:omit'].is(omitted) && received['qdef:omit'].liveKey == null
        view.findActor('row-action:qdef:root') != null
        view.findActor('row-action:qdef:proj') != null
        view.findActor('row-action:qdef:omit') == null
        actors(view).count { it.name?.startsWith('row-action:') } == 2

        when: 'ordinary row action does not trigger completion or Notes'
        view.findActor('row-action:qdef:proj').fire(new ChangeListener.ChangeEvent())
        view.findActor('row-action:qdef:root').fire(new ChangeListener.ChangeEvent())

        then:
        clicked == [
                [definitionKey: 'qdef:proj', liveKey: projectedUuid],
                [definitionKey: 'qdef:root', liveKey: null]
        ]
        intents.empty
        0 * notes._

        cleanup:
        stage?.dispose()
    }

    def 'mixed retained and replaced entries keep one action per row and never reuse stale identity'() {
        given:
        def stage = newStage()
        def notes = Mock(ChecklistTreeView.Notes)
        def view = new ChecklistTreeView(skin, { intents << it }, notes, true)
        def created = []
        def invoked = []
        int seq = 0
        view.setRowActionFactory({ ChecklistSnapshot.Entry e, Skin s ->
            def id = ++seq
            def btn = new TextButton("A$id", s)
            btn.name = "act:${e.definitionKey}:${e.liveKey}"
            btn.addListener(new ChangeListener() {
                @Override void changed(ChangeEvent event, Actor actor) {
                    invoked << [seq: id, definitionKey: e.definitionKey, liveKey: e.liveKey]
                }
            })
            created << [seq: id, entry: e, actor: btn]
            btn
        } as ChecklistTreeView.RowActionFactory)
        stage.addActor(view)

        def root = entry('g', 'g-live', 'Goal')
        def a1 = entry('a', 'live-a', 'Item A', 'm-a')
        def b1 = entry('b', 'live-b-1', 'Item B', 'm-b')

        when: 'initial snapshot and open Notes draft on retained row A'
        view.setGoal('g', new ChecklistSnapshot(root, [a1, b1], true))
        def rowA = view.findActor('open:task:a').parent
        def rowB1 = view.findActor('open:task:b').parent
        def actA1 = view.findActor('act:a:live-a')
        def actB1 = view.findActor('act:b:live-b-1')
        view.findActor('open:task:a').fire(new ChangeListener.ChangeEvent())
        view.findActor('note-pane-add').fire(new ChangeListener.ChangeEvent())
        def draft = view.findActor('quest-note-text')
        draft.text = 'Keep draft across B replace'

        then:
        1 * notes.load('g', 'm-a', _) >> { r, m, done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        actA1 != null && actB1 != null
        created.size() == 3

        when: 'A keeps same identity with same Entry instance; B is replaced with new liveKey'
        def b2 = entry('b', 'live-b-2', 'Item B v2', 'm-b')
        view.setGoal('g', new ChecklistSnapshot(root, [a1, b2], true))

        then: 'row A and its draft stay intact; row B gets a fresh action bound to live-b-2'
        view.findActor('open:task:a').parent.is(rowA)
        view.findActor('quest-note-text').is(draft)
        draft.text == 'Keep draft across B replace'
        view.findActor('act:a:live-a').is(actA1)
        !view.findActor('open:task:b').parent.is(rowB1)
        view.findActor('act:b:live-b-1') == null
        actB1.parent == null
        view.findActor('act:b:live-b-2') != null
        actors(view).count { it.name?.startsWith('act:') } == 3
        created.size() == 4

        when: 'pending/error do not churn actions when entries and factory are unchanged'
        view.setPending('g', true)
        view.setError('g', 'Retry')
        view.setPending('g', false)
        view.setError('g', null)

        then:
        created.size() == 4

        when: 'retained row A receives a new Entry instance with updated status (same shape)'
        def a2 = entry('a', 'live-a', 'Item A updated', 'm-a', 'Retained row description', QuestStatus.ACTIVE, false)
        view.setGoal('g', new ChecklistSnapshot(root, [a2, b2], true))
        def actA2 = view.findActor('act:a:live-a')

        then: 'row A stays retained and its single action rebinds to exact new Entry a2'
        view.findActor('open:task:a').parent.is(rowA)
        view.findActor('quest-note-text').is(draft)
        !actA2.is(actA1)
        actA1.parent == null
        created.last().entry.is(a2)
        actors(view).count { it.name?.startsWith('act:') } == 3

        when: 'A and B swap liveKeys'
        def aSwap = entry('a', 'live-b-2', 'Item A swapped', 'm-a')
        def bSwap = entry('b', 'live-a', 'Item B swapped', 'm-b')
        view.setGoal('g', new ChecklistSnapshot(root, [aSwap, bSwap], true))
        view.findActor('act:a:live-b-2').fire(new ChangeListener.ChangeEvent())
        view.findActor('act:b:live-a').fire(new ChangeListener.ChangeEvent())

        then:
        invoked == [
                [seq: 6, definitionKey: 'a', liveKey: 'live-b-2'],
                [seq: 7, definitionKey: 'b', liveKey: 'live-a']
        ]
        actors(view).count { it.name?.startsWith('act:') } == 3

        when: 'clearing the factory removes every trailing action'
        view.setRowActionFactory(null)

        then:
        actors(view).count { it.name?.startsWith('act:') } == 0
        intents.empty

        cleanup:
        stage?.dispose()
    }

    def 'plain checkbox mode wraps only non-null actions and unwraps on same-shape null without duplicate calls'() {
        given:
        def view = new ChecklistTreeView(skin, { intents << it })
        int calls = 0
        view.setRowActionFactory({ ChecklistSnapshot.Entry e, Skin s ->
            calls++
            if (e.complete) {
                return null
            }
            def btn = new TextButton('Do', s)
            btn.name = 'plain:' + e.definitionKey
            btn
        } as ChecklistTreeView.RowActionFactory)

        def root = entry('g', 'g-live', 'Goal')
        def open = entry('x', 'x-live', 'Open task', null, null, QuestStatus.ACTIVE, false)
        def done = entry('x', 'x-live', 'Open task', null, null, QuestStatus.FINISHED, true)

        when: 'single-row goal mounts non-null trailing action'
        view.setGoal('g', new ChecklistSnapshot(open, [], true))

        then:
        calls == 1
        view.findActor('plain:x') != null
        view.findActor('task:x').parent instanceof Table
        view.findActor('task:x').parent.is(view.findActor('plain:x').parent)

        when: 'same-shape completion flips action to null'
        view.setGoal('g', new ChecklistSnapshot(done, [], true))

        then: 'factory called exactly once more and checkbox is unwrapped to direct row parent'
        calls == 2
        view.findActor('plain:x') == null
        view.findActor('task:x').parent.is(view.children.first())

        when: 'multi-row goal mixes admitted header with null-action sibling checkboxes'
        def done2 = entry('y', 'y-live', 'Second done', null, null, QuestStatus.FINISHED, true)
        view.setGoal('g', new ChecklistSnapshot(root, [done, done2], true))

        then:
        calls == 5
        view.findActor('plain:g') != null
        view.findActor('plain:x') == null
        view.findActor('plain:y') == null
        view.findActor('task:x').parent.is(view.findActor('task:y').parent)
        intents.empty
    }

    def 'legacy Notes row mounts optional trailing action without disturbing Notes trigger'() {
        given:
        def notes = Mock(ChecklistTreeView.Notes)
        def view = new ChecklistTreeView(skin, { intents << it }, notes)
        def stage = newStage()
        stage.addActor(view)
        def root = entry('g', 'g-live', 'Goal')
        def child = entry('c', 'c-live', 'Child', 'm-c')
        def clicked = []
        view.setRowActionFactory({ ChecklistSnapshot.Entry e, Skin s ->
            def btn = new TextButton('More', s)
            btn.name = 'legacy:' + e.definitionKey
            btn.addListener(new ChangeListener() {
                @Override void changed(ChangeEvent event, Actor actor) { clicked << e.liveKey }
            })
            btn
        } as ChecklistTreeView.RowActionFactory)

        when:
        view.setGoal('g', new ChecklistSnapshot(root, [child], true))
        view.findActor('legacy:c').fire(new ChangeListener.ChangeEvent())

        then:
        clicked == ['c-live']
        0 * notes._
        intents.empty

        when:
        view.findActor('actions:task:c').fire(new ChangeListener.ChangeEvent())

        then:
        1 * notes.load('g', 'm-c', _) >> { r, m, done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        view.findActor('legacy:c') != null

        cleanup:
        stage?.dispose()
    }

    def 'factory changes preserve a child Notes draft and focus below a null-live-key heading'() {
        given:
        def stage = newStage()
        def notes = Mock(ChecklistTreeView.Notes)
        def view = new ChecklistTreeView(skin, { intents << it }, notes, true)
        stage.addActor(view)
        def root = entry('g', null, 'Definition only')
        def child = entry('c', 'c-live', 'Child', 'm-c')
        view.setGoal('g', new ChecklistSnapshot(root, [child], true))

        when:
        activate(view.findActor('open:task:c'))
        activate(view.findActor('note-pane-add'))
        def draft = view.findActor('quest-note-text')
        draft.text = 'Keep the unfinished draft'
        stage.keyboardFocus = draft
        def childHeader = view.findActor('open:task:c').parent
        view.setRowActionFactory({ e, s -> null } as ChecklistTreeView.RowActionFactory)
        def observed = []
        view.setRowActionFactory(recording('A', observed))
        def retired = view.findActor('row-action:c-live')
        view.setRowActionFactory(recording('B', observed))

        then:
        1 * notes.load('g', 'm-c', _) >> { r, m, done -> done.accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        view.findActor('open:task:c').parent.is(childHeader)
        view.findActor('quest-note-text').is(draft)
        stage.keyboardFocus.is(draft)
        draft.text == 'Keep the unfinished draft'
        !view.findActor('row-action:c-live').is(retired)
        retired.parent == null

        when:
        activate(retired)
        def current = view.findActor('row-action:c-live')
        activate(current)
        view.setRowActionFactory(null)

        then:
        observed == ['B:c-live']
        current.parent == null
        view.findActor('quest-note-text').is(draft)
        stage.keyboardFocus.is(draft)
        intents.empty

        cleanup:
        stage?.dispose()
    }

    def 'row actions refuse activation while off-stage, pending, refreshing or reset'() {
        given:
        def stage = newStage()
        def scope = new KeyboardFocusScope(stage)
        def view = new ChecklistTreeView(skin, { intents << it })
        def observed = []
        view.setRowActionFactory(recording('A', observed))
        def root = entry('g', 'g-live', 'Goal')
        view.setGoal('g', new ChecklistSnapshot(root, [], true))
        def first = view.findActor('row-action:g-live')
        def directClicks = []
        first.addListener(new ClickListener() {
            @Override void clicked(InputEvent event, float x, float y) { directClicks << 'click' }
        })

        when:
        activate(first)
        stage.addActor(view)
        view.setSize(480, 400)
        view.validate()
        activate(first)
        stage.keyboardFocus = first
        view.setPending('g', true)
        activate(first)
        stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)
        view.setPending('g', false)
        view.setLoading(true)
        activate(first)
        stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)
        view.setLoading(false)
        stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)
        view.remove()
        activate(first)

        then:
        observed == ['A:g-live', 'A:g-live']
        directClicks == ['click']

        when:
        stage.addActor(view)
        view.setGoal('g', null)
        activate(first)

        then:
        first.parent == null
        view.findActor('row-action:g-live') == null
        observed == ['A:g-live', 'A:g-live']
        intents.empty

        cleanup:
        scope?.dispose()
        stage?.dispose()
    }

    def 'plain wrappers and action focus stay put while duplicate definition slots retire independently'() {
        given:
        def stage = newStage()
        def view = new ChecklistTreeView(skin, { intents << it })
        def observed = []
        def scope = new KeyboardFocusScope(stage)
        stage.addActor(view)
        view.setGoalOrder(['g'])
        view.setRowActionFactory(recording('A', observed))
        def root = entry('g', 'g-live', 'Goal')
        def first = entry('shared', 'first-live', 'First', 'm-first')
        def second = entry('shared', 'second-live', 'Second', 'm-second')
        view.setGoal('g', new ChecklistSnapshot(root, [first, second], true))
        view.setSize(480, 400)
        view.validate()
        def aFirst = view.findActor('row-action:first-live')
        def aSecond = view.findActor('row-action:second-live')
        def firstWrapper = aFirst.parent
        def secondWrapper = aSecond.parent
        stage.keyboardFocus = aSecond

        when:
        view.setRowActionFactory(recording('B', observed))
        view.validate()
        def bFirst = view.findActor('row-action:first-live')
        def bSecond = view.findActor('row-action:second-live')
        activate(aFirst)
        activate(aSecond)
        assert stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)

        then:
        aFirst.parent == null && aSecond.parent == null
        bFirst.parent.is(firstWrapper) && bSecond.parent.is(secondWrapper)
        !bFirst.parent.is(bSecond.parent)
        stage.keyboardFocus.is(bSecond)
        observed == ['B:second-live']

        when:
        view.setGoal('g', new ChecklistSnapshot(root, [first], true))
        activate(bSecond)
        view.setGoalOrder([])
        activate(bFirst)

        then:
        bSecond.parent == null && bFirst.parent == null
        observed == ['B:second-live']
        intents.empty

        cleanup:
        scope?.dispose()
        stage?.dispose()
    }

    def 'pending and retirement cancel a real Stage pointer gesture without cancelling another button'() {
        given:
        def stage = newStage()
        def view = new ChecklistTreeView(skin, { intents << it })
        def observed = []
        def other = new TextButton('Unrelated', skin)
        other.setBounds(515, 100, 95, 50)
        other.addListener(new ChangeListener() {
            @Override void changed(ChangeEvent event, Actor actor) { observed << 'unrelated' }
        })
        stage.addActor(view)
        stage.addActor(other)
        view.setSize(480, 400)
        view.setRowActionFactory(recording('A', observed))
        view.setGoal('g', new ChecklistSnapshot(entry('g', 'g-live', 'Goal'), [], true))
        view.validate()
        def action = view.findActor('row-action:g-live') as TextButton
        def directClicks = []
        action.addListener(new ClickListener() {
            @Override void clicked(InputEvent event, float x, float y) { directClicks << 'row' }
        })
        def rowCenter = center(action)
        def otherCenter = center(other)

        when:
        assert down(stage, rowCenter, 0)
        assert down(stage, otherCenter, 1)
        assert action.clickListener.pressedPointer == 0
        assert other.clickListener.pressedPointer == 1
        view.setPending('g', true)
        assert action.clickListener.pressedPointer == -1
        assert other.clickListener.pressedPointer == 1
        // Release after readiness returns: a stale pointer must not become a fresh action.
        view.setPending('g', false)
        up(stage, rowCenter, 0)
        up(stage, otherCenter, 1)

        then:
        observed == ['unrelated']
        directClicks.empty
        action.clickListener.pressedPointer == -1
        view.findActor('row-action:g-live').is(action)

        when:
        assert down(stage, rowCenter, 0)
        up(stage, rowCenter, 0)
        assert down(stage, rowCenter, 0)
        view.setRowActionFactory(null)
        up(stage, rowCenter, 0)

        then:
        observed == ['unrelated', 'A:g-live']
        directClicks == ['row']
        action.clickListener.pressedPointer == -1
        action.parent == null

        cleanup:
        stage?.dispose()
    }

    def 'a nested action button rejects keyboard clicks while pending and accepts them when ready'() {
        given:
        def stage = newStage()
        def scope = new KeyboardFocusScope(stage)
        def view = new ChecklistTreeView(skin, { intents << it })
        stage.addActor(view)
        view.setSize(480, 400)
        def button = new TextButton('Run', skin)
        def clicks = []
        button.addListener(new ClickListener() {
            @Override void clicked(InputEvent event, float x, float y) { clicks << event.target }
        })
        view.setRowActionFactory({ entry, style ->
            def container = new Table(style)
            container.add(button)
            container
        } as ChecklistTreeView.RowActionFactory)
        view.setGoal('g', new ChecklistSnapshot(entry('g', 'g-live', 'Goal'), [], true))
        view.validate()

        when:
        view.setPending('g', true)
        stage.keyboardFocus = button
        stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)

        then:
        clicks.empty
        !button.checked

        when:
        view.setPending('g', false)
        stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)

        then:
        clicks == [button]
        button.checked

        cleanup:
        scope?.dispose()
        stage?.dispose()
    }

    def 'Enter held from either side of a blocked interval cannot activate until pressed again'() {
        given:
        def stage = newStage()
        def scope = new KeyboardFocusScope(stage)
        def view = new ChecklistTreeView(skin, { intents << it })
        def observed = []
        stage.addActor(view)
        view.setSize(480, 400)
        view.setRowActionFactory(recording('A', observed))
        view.setGoal('g', new ChecklistSnapshot(entry('g', 'g-live', 'Goal'), [], true))
        view.validate()
        def action = view.findActor('row-action:g-live')
        stage.keyboardFocus = action

        when: 'Enter was armed while the action was ready'
        assert stage.keyDown(Input.Keys.ENTER)
        view.setPending('g', true)
        view.setPending('g', false)
        stage.keyUp(Input.Keys.ENTER)

        then:
        observed.empty
        stage.keyboardFocus.is(action)

        when: 'Enter was pressed while blocked, then repeats while held'
        view.setLoading(true)
        stage.keyDown(Input.Keys.ENTER)
        view.setLoading(false)
        stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)

        then:
        observed.empty
        stage.keyboardFocus.is(action)

        when: 'a fresh press follows release'
        assert stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)

        then:
        observed == ['A:g-live']
        view.findActor('row-action:g-live').is(action)

        cleanup:
        scope?.dispose()
        stage?.dispose()
    }

    def 'layout keeps the exact focused action or falls back to a normal control, never a namesake'() {
        given:
        def stage = newStage()
        def scope = new KeyboardFocusScope(stage)
        def view = new ChecklistTreeView(skin, { intents << it })
        def observed = []
        def byOccurrence = [:]
        stage.addActor(view)
        view.setSize(480, 400)
        view.setRowActionFactory({ ChecklistSnapshot.Entry e, Skin s ->
            if (e.definitionKey == 'g') return null
            def action = recording('A', observed).create(e, s)
            action.name = 'same-action-name'
            byOccurrence[e.liveKey] = action
            action
        } as ChecklistTreeView.RowActionFactory)
        def root = entry('g', 'g-live', 'Goal')
        def left = entry('shared', 'first-live', 'First', 'm-first')
        def right = entry('shared', 'second-live', 'Second', 'm-second')
        view.setGoal('g', new ChecklistSnapshot(root, [left, right], true))
        view.validate()
        def first = byOccurrence['first-live']

        when: 'the other occurrence goes away'
        stage.keyboardFocus = first
        view.setGoal('g', new ChecklistSnapshot(root, [left], true))

        then:
        stage.keyboardFocus.is(first)

        when: 'the focused occurrence goes away instead'
        view.setGoal('g', new ChecklistSnapshot(root, [left, right], true))
        def second = byOccurrence['second-live']
        stage.keyboardFocus = second
        view.setGoal('g', new ChecklistSnapshot(root, [left], true))
        view.validate()

        then:
        second.parent == null
        stage.keyboardFocus.is(view.findActor('goal:g'))
        view.findActor('same-action-name').is(first)
        observed.empty

        when:
        stage.keyboardFocus = first
        assert stage.keyDown(Input.Keys.ENTER)
        stage.keyUp(Input.Keys.ENTER)

        then:
        observed == ['A:first-live']

        cleanup:
        scope?.dispose()
        stage?.dispose()
    }

    private static Vector2 center(Actor actor) {
        actor.localToStageCoordinates(new Vector2((float) (actor.width / 2f), (float) (actor.height / 2f)))
    }

    private static boolean down(Stage stage, Vector2 point, int pointer) {
        stage.touchDown((int) point.x, (int) point.y, pointer, Input.Buttons.LEFT)
    }

    private static void up(Stage stage, Vector2 point, int pointer) {
        stage.touchUp((int) point.x, (int) point.y, pointer, Input.Buttons.LEFT)
    }

    private ChecklistTreeView.RowActionFactory recording(String version, List<String> observed) {
        { ChecklistSnapshot.Entry e, Skin skin ->
            def action = new TextButton(version, skin)
            action.name = 'row-action:' + e.liveKey
            action.addListener(new ChangeListener() {
                @Override void changed(ChangeEvent event, Actor actor) { observed << version + ':' + e.liveKey }
            })
            action
        } as ChecklistTreeView.RowActionFactory
    }

    private static void activate(Actor actor) { actor.fire(new ChangeListener.ChangeEvent()) }
}
