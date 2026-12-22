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
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.quest.api.ChecklistSnapshot
import net.wti.quest.api.QuestStatus
import spock.lang.Specification

class ChecklistTreeAnchorSpec extends Specification {
    com.badlogic.gdx.Application previousApp
    Skin skin
    ChecklistTreeView view
    int blocked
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
        
    }
    def cleanup() { com.badlogic.gdx.Gdx.app = previousApp }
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
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(label, null))
        NoteToolbarIcon.Kind.values().each { kind ->
            skin.add('lifequest-note-toolbar-' + kind.name(), new TextureRegionDrawable())
        }
        new Stage(viewport, Stub(Batch)) {
            @Override Vector2 screenToStageCoordinates(Vector2 point) { point }
        }
    }

    private Map open(int rows, int notesPerRow, Map<String, String> about = [:]) {
        def stage = noteStage()
        def notes = [
                load: { r, m, done -> done.accept(new ChecklistTreeView.NoteResult(0L,
                        (1..2).collect { new ChecklistTreeView.NoteItem('n' + it, 1L, 'Note ' + it) }, null)) },
                append: { Object[] a -> }, change: { Object[] a -> }, switchBlocked: { blocked++ }
        ] as ChecklistTreeView.Notes
        def ids = (1..rows).collect { 'r' + it }
        view = new ChecklistTreeView(skin, { key -> }, notes, true)
        def entry = { id -> new ChecklistSnapshot.Entry(id, 'live-' + id, id, about[id], 1,
                QuestStatus.ACTIVE, true, true, 'member-' + id) }
        view.setGoal('g', new ChecklistSnapshot(new ChecklistSnapshot.Entry('g', 'g-live', 'Goal', null, 1, null, false, false),
                ids.collect { entry(it) }, true))
        def pane = new ScrollPane(view, skin)
        pane.setSize(400, 200)
        stage.addActor(pane)
        pane.validate()
        ids.each { view.findActor('task:' + it).fire(new ChangeListener.ChangeEvent()) }
        [stage: stage, pane: pane]
    }
    private float top(String id) {
        def v = new Vector2(0, view.findActor('task:' + id).height)
        view.findActor('task:' + id).localToStageCoordinates(v)
        v.y
    }
    private void click(ScrollPane pane, String id) {
        view.findActor('open:task:' + id).fire(new ChangeListener.ChangeEvent())
        pane.validate()
        pane.validate()
    }
    def 'the clicked row keeps its stage top when the previous row closes its notes, mid list'() {
        given:
        def previousGraphics = Gdx.graphics
        def ctx = open(8, 2)
        def pane = ctx.pane
        when:
        click(pane, 'r2')
        pane.setScrollY(150f); pane.updateVisualScroll(); pane.invalidate(); pane.validate()
        def before = top('r5')
        click(pane, 'r5')
        then:
        Math.abs(top('r5') - before) <= 1f
        cleanup:
        ctx.stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'scroll stays in range when the list is at the top or the bottom'() {
        given:
        def previousGraphics = Gdx.graphics
        def ctx = open(8, 2)
        def pane = ctx.pane
        when:
        click(pane, 'r2')
        pane.setScrollY(position == 'top' ? 0f : pane.getMaxY()); pane.updateVisualScroll(); pane.invalidate(); pane.validate()
        click(pane, 'r7')
        then:
        pane.getScrollY() >= 0f
        pane.getScrollY() <= pane.getMaxY()
        cleanup:
        ctx.stage?.dispose()
        Gdx.graphics = previousGraphics
        where:
        position << ['top', 'bottom']
    }

    def 'a refused switch leaves the scroll position alone'() {
        given:
        def previousGraphics = Gdx.graphics
        def ctx = open(8, 2)
        def pane = ctx.pane
        click(pane, 'r2')
        view.findActor('note-pane-add').fire(new ChangeListener.ChangeEvent())
        view.findActor('quest-note-text').text = 'unsaved draft'
        pane.setScrollY(100f); pane.updateVisualScroll(); pane.invalidate(); pane.validate()
        when:
        click(pane, 'r5')
        // The refusal itself may scroll the draft editor into view; a later layout must not add an anchor shift.
        def scroll = pane.getScrollY()
        view.invalidateHierarchy()
        pane.validate()
        then:
        blocked == 1
        pane.getScrollY() == scroll
        cleanup:
        ctx.stage?.dispose()
        Gdx.graphics = previousGraphics
    }

    def 'a description sits between its title and its open notes, and says More only when text is hidden'() {
        given:
        def previousGraphics = Gdx.graphics
        def ctx = open(3, 2, [r1: 'Short', r2: 'Long ' * 30, r3: 'One\nTwo'])
        def y = { String name ->
            def v = new Vector2()
            view.findActor(name).localToStageCoordinates(v)
            v.y
        }
        // As in the app: rows are as wide as the window, not as wide as their text.
        ctx.pane.setScrollingDisabled(true, false)
        when:
        click(ctx.pane, 'r1')
        then:
        y('open:task:r1') > y('description:r1')
        y('description:r1') > y('note-pane-add')
        !view.findActor('description-toggle:r1').visible
        view.findActor('description-toggle:r2').visible
        view.findActor('description-toggle:r3').visible
        view.findActor('description-toggle:r3').text.toString() == 'More'
        when:
        view.findActor('description-toggle:r3').listeners.find { it instanceof ClickListener }.clicked(null, 0f, 0f)
        ctx.pane.validate()
        then:
        view.findActor('description:r3').text.toString() == 'One\nTwo'
        view.findActor('description-toggle:r3').text.toString() == 'Less'
        view.findActor('description-toggle:r3').visible
        cleanup:
        ctx.stage?.dispose()
        Gdx.graphics = previousGraphics
    }
}
