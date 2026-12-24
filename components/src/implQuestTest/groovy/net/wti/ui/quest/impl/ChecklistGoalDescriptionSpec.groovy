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
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.ui.*
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import com.badlogic.gdx.utils.Align
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.quest.api.ChecklistSnapshot
import net.wti.quest.api.QuestStatus
import spock.lang.Specification

class ChecklistGoalDescriptionSpec extends Specification {
    com.badlogic.gdx.Application previousApp
    Skin skin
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
        view = new ChecklistTreeView(skin, { key -> })
    }
    def cleanup() { com.badlogic.gdx.Gdx.app = previousApp }
    static java.util.List actors(Group group) { group.children.toList().collectMany { [it] + (it instanceof Group ? actors(it) : []) } }
    static ChecklistSnapshot snap(String rootDescription, String childDescription, String live = 'c-live', String member = 'm') {
        def root = new ChecklistSnapshot.Entry('g', 'g-live', 'Goal', rootDescription, 1, null, false, false)
        def child = new ChecklistSnapshot.Entry('c', live, 'Child', childDescription, 1, QuestStatus.ACTIVE, true, true, member)
        new ChecklistSnapshot(root, [child], true)
    }
    java.util.List<Label> descriptions() { actors(view).findAll { it instanceof Label && it.name?.startsWith('description:') } }
    def tap(Label label) {
        // Invoke the tap handler directly: synthetic pointer events need a live stage.
        label.listeners.find { it instanceof ClickListener }.clicked(null, 0f, 0f)
    }

    def 'blank and absent descriptions add no actor'() {
        when:
        view.setGoal('g', snap(null, '   '))
        then:
        descriptions().empty
    }

    def 'a description is one ellipsized line, and a tap expands and collapses it'() {
        when:
        view.setGoal('g', snap('Goal line one\nline two', 'Child first\nChild second'))
        view.validate()
        def child = descriptions().find { it.name == 'description:c' }
        then:
        descriptions().size() == 2
        child.text.toString() == 'Child first'
        !child.wrap
        child.ellipsis == '...'
        when:
        tap(child)
        then:
        child.text.toString() == 'Child first\nChild second'
        child.wrap
        when:
        tap(child)
        then:
        child.text.toString() == 'Child first'
    }

    def 'the expanded choice survives a snapshot update'() {
        given:
        view.setGoal('g', snap(null, 'First\nSecond'))
        tap(descriptions().first())
        when:
        view.setGoal('g', snap(null, 'First\nSecond\nThird'))
        then:
        descriptions().first().wrap
        descriptions().first().text.toString() == 'First\nSecond\nThird'
    }

    def 'two rows with the same definition expand separately'() {
        given:
        def goal = new ChecklistGoalView(skin, { k -> }, null, null, null)
        def a = new ChecklistSnapshot.Entry('same', 'live-a', 'A', 'One\nTwo', 1, null, false, false, 'ma')
        def b = new ChecklistSnapshot.Entry('same', 'live-b', 'B', 'One\nTwo', 1, null, false, false, 'mb')
        def first = goal.description(a).findActor('description:same')
        def second = goal.description(b).findActor('description:same')
        when:
        tap(first)
        then:
        first.wrap
        !second.wrap
        goal.description(a).findActor('description:same').wrap
        !goal.description(b).findActor('description:same').wrap
    }

    def 'opening a quest shows its full description, Less folds it, and closing puts it back'() {
        given:
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(skin.get(Label.LabelStyle), null))
        skin.add('default', new TextField.TextFieldStyle(skin.get(Label.LabelStyle).font, Color.WHITE, null, null, null))
        NoteToolbarIcon.Kind.values().each { kind ->
            skin.add('lifequest-note-toolbar-' + kind.name(), new TextureRegionDrawable(new TextureRegion()), TextureRegionDrawable)
        }
        def previousGraphics = Gdx.graphics
        Gdx.graphics = Stub(Graphics) { getWidth() >> 320; getHeight() >> 600 }
        def notes = Stub(ChecklistTreeView.Notes) {
            load(*_) >> { args -> args[2].accept(new ChecklistTreeView.NoteResult(0L, [], null)) }
        }
        view = new ChecklistTreeView(skin, { key -> }, notes, true)
        def stage = new Stage(new ScreenViewport() {
            @Override void update(int width, int height, boolean center) { setWorldSize(width, height); setScreenBounds(0, 0, width, height) }
        }, Stub(Batch)); stage.addActor(view)
        view.setGoal('g', snap(null, 'First\nSecond'))
        def child = { descriptions().find { it.name == 'description:c' } }
        def title = { actors(view).find { it.name == 'open:task:c' }.fire(new ChangeListener.ChangeEvent()) }
        when:
        title()
        then:
        child().wrap && child().text.toString() == 'First\nSecond'
        when:
        tap(child()); view.setGoal('g', snap(null, 'First\nSecond'))
        then:
        !child().wrap
        when:
        tap(child()); title()
        then:
        !child().wrap
        cleanup:
        stage?.dispose()
        Gdx.graphics = previousGraphics
    }
}
