package net.wti.ui.quest.impl

import com.badlogic.gdx.Application
import com.badlogic.gdx.Files
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.quest.api.ChecklistSnapshot
import net.wti.quest.api.QuestStatus
import spock.lang.Specification

import java.util.concurrent.BlockingQueue
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.function.Predicate

class ChecklistTitleHoldSpec extends Specification {
    Application previousApp
    Graphics previousGraphics
    Files previousFiles
    BlockingQueue<Runnable> renderQueue = new LinkedBlockingQueue<>()
    Stage stage
    ChecklistTreeView view
    int loads
    def held = new ArrayList<String>()

    def setup() {
        previousApp = Gdx.app
        previousGraphics = Gdx.graphics
        previousFiles = Gdx.files
        Gdx.files = Stub(Files)
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
            postRunnable(_ as Runnable) >> { Runnable task -> renderQueue.add(task) }
        }
        Gdx.graphics = Stub(Graphics) { getWidth() >> 800; getHeight() >> 480 }
        def skin = new Skin()
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        font.data.lineHeight = 18f; font.data.capHeight = 14f; font.data.down = -18f; font.data.spaceXadvance = 8f
        (32..126).each { code ->
            def glyph = new BitmapFont.Glyph(); glyph.id = code; glyph.xadvance = 8; glyph.width = 8; glyph.height = 14
            font.data.setGlyph(code, glyph)
        }
        def label = new Label.LabelStyle(font, null)
        skin.add('default', label)
        skin.add('default', new TextButton.TextButtonStyle(null, null, null, font))
        skin.add('default', new CheckBox.CheckBoxStyle(null, null, font, null))
        skin.add('default', new ScrollPane.ScrollPaneStyle())
        skin.add('default', new TextField.TextFieldStyle(font, Color.WHITE, null, null, null))
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(label, null))
        NoteToolbarIcon.Kind.values().each {
            skin.add('lifequest-note-toolbar-' + it.name(), new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable())
        }
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(width, height); setScreenBounds(0, 0, width, height)
            }
        }
        stage = new Stage(viewport, Stub(Batch)) {
            @Override Vector2 screenToStageCoordinates(Vector2 point) { point }
        }
        def notes = [
                load: { r, m, done -> loads++; done.accept(new ChecklistTreeView.NoteResult(0L, Collections.emptyList(), null)) },
                append: { Object[] a -> }, change: { Object[] a -> }, switchBlocked: { }
        ] as ChecklistTreeView.Notes
        view = new ChecklistTreeView(skin, { key -> }, notes, true)
        def entry = new ChecklistSnapshot.Entry('r1', 'live-r1', 'r1', null, 1, QuestStatus.ACTIVE, true, true, 'member-r1')
        view.setGoal('g', new ChecklistSnapshot(new ChecklistSnapshot.Entry('g', 'g-live', 'Goal', null, 1, null, false, false),
                Collections.singletonList(entry), true))
        def pane = new ScrollPane(view, skin)
        pane.setSize(400, 200)
        stage.addActor(pane)
        pane.validate()
    }
    def cleanup() {
        com.badlogic.gdx.utils.Timer.instance().clear()
        stage?.dispose()
        Gdx.files = previousFiles
        Gdx.app = previousApp
        Gdx.graphics = previousGraphics
    }

    private void event(Actor target, InputEvent.Type type, float x = 5, float y = 5) {
        def e = new InputEvent()
        e.setStage(stage); e.setType(type); e.setPointer(0); e.setButton(0); e.setStageX(x); e.setStageY(y)
        e.setTarget(target)
        target.notify(e, false)
    }
    private void press(Actor target, boolean waitForHold, boolean moveAway = false) {
        event(target, InputEvent.Type.touchDown)
        if (moveAway) {
            event(target, InputEvent.Type.touchDragged, 40, 40)
        }
        if (waitForHold) {
            // libGDX queues the task only after posting the render runnable. Run it on this thread.
            def callback = renderQueue.poll(moveAway ? 750 : 3000, TimeUnit.MILLISECONDS)
            if (moveAway) {
                assert callback == null
            } else {
                assert callback != null : "Hold timer did not post its render callback"
                callback.run()
            }
        }
        event(target, InputEvent.Type.touchUp)
    }

    def 'a handled hold on a row title does not open notes'() {
        given:
        view.setTitleHold({ key -> held << key; true } as Predicate)
        when:
        press(view.findActor('open:task:r1'), true)
        then:
        held == ['r1']
        loads == 0
    }

    def 'an unhandled hold lets the release open notes'() {
        given:
        view.setTitleHold({ key -> held << key; false } as Predicate)
        when:
        press(view.findActor('open:task:r1'), true)
        then:
        held == ['r1']
        loads == 1
    }

    def 'moving cancels the hold'() {
        given:
        view.setTitleHold({ key -> held << key; true } as Predicate)
        when:
        press(view.findActor('open:task:r1'), true, true)
        then:
        held.isEmpty()
    }

    def 'a short click is unchanged'() {
        given:
        view.setTitleHold({ key -> held << key; true } as Predicate)
        when:
        press(view.findActor('open:task:r1'), false)
        then:
        held.isEmpty()
        loads == 1
    }

    def 'a handled hold on the goal header does not fold the goal'() {
        given:
        view.setGoal('h', new ChecklistSnapshot(new ChecklistSnapshot.Entry('h', 'h-live', 'Other', null, 1, null, false, false),
                Collections.singletonList(new ChecklistSnapshot.Entry('c1', 'live-c1', 'c1', null, 1, QuestStatus.ACTIVE, true, true, 'member-c1')), true))
        view.setTitleHold({ key -> held << key; true } as Predicate)
        def header = view.findActor('goal:h')
        def before = header.text.toString()
        when:
        press(header, true)
        then:
        held == ['h']
        header.text.toString() == before
    }
    def 'scoped title hold carries configured goal and exact current placement without clicking'() {
        given:
        def targets = []
        view.setScopedTitleHold({ String goal, ChecklistSnapshot.Entry entry ->
            targets << [goal, entry.definitionKey, entry.memberId, entry.liveKey]
            true
        } as java.util.function.BiPredicate)

        when:
        press(view.findActor('open:task:r1'), true)

        then:
        targets == [['g', 'r1', 'member-r1', 'live-r1']]
        loads == 0

        when:
        press(view.findActor('open:task:r1'), false)

        then:
        targets.size() == 1
        loads == 1
    }

    def 'a scoped title hold refuses two same-definition placements even when authorization callback would accept'() {
        given:
        def sameDefinition = [
            new ChecklistSnapshot.Entry('r1', 'live-r1', 'first', null, 1, QuestStatus.ACTIVE, true, true, 'member-r1'),
            new ChecklistSnapshot.Entry('r1', 'other-live', 'second', null, 1, QuestStatus.ACTIVE, true, true, 'other-member')
        ]
        view.setGoal('g', new ChecklistSnapshot(new ChecklistSnapshot.Entry('g', 'g-live', 'Goal', null, 1, null, false, false),
                sameDefinition, true))
        view.setScopedTitleHold({ String goal, ChecklistSnapshot.Entry entry ->
            held << entry.liveKey
            true
        } as java.util.function.BiPredicate)

        when:
        press(view.findActor('open:task:r1'), true)

        then:
        held.empty
    }
}
