package net.wti.ui.quest.impl

import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextTooltip
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable
import spock.lang.Specification

class NoteToolbarIconSpec extends Specification {
    Skin skin
    com.badlogic.gdx.Application previousApp
    def cleanup() { com.badlogic.gdx.Gdx.app = previousApp }
    def setup() {
        previousApp = com.badlogic.gdx.Gdx.app
        com.badlogic.gdx.Gdx.app = Stub(com.badlogic.gdx.Application) {
            getType() >> com.badlogic.gdx.Application.ApplicationType.HeadlessDesktop
        }
        skin = new Skin()
        def font = new BitmapFont(new BitmapFont.BitmapFontData(), new TextureRegion(), false)
        def label = new Label.LabelStyle(font, null)
        skin.add('default', label)
        skin.add('default', new TextButton.TextButtonStyle(null, null, null, font))
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(label, null))
        // Pre-registered drawables stand in for the pixmap icons, which need a GL context.
        NoteToolbarIcon.Kind.values().each {
            skin.add('lifequest-note-toolbar-' + it.name(), new TextureRegionDrawable())
        }
    }
    static String tooltip(button) { button.listeners.find { it instanceof NoteTooltip }.actor.text.toString() }

    def 'the actor name stays while the tooltip names the shortcut'() {
        when:
        def save = NoteToolbarIcon.create(skin, NoteToolbarIcon.Kind.SAVE, 'Save', 'Save (Ctrl+Enter)', {})
        def cancel = NoteToolbarIcon.create(skin, NoteToolbarIcon.Kind.CANCEL, 'Cancel', 'Cancel (Esc)', {})
        then:
        save.name == 'Save'
        tooltip(save) == 'Save (Ctrl+Enter)'
        cancel.name == 'Cancel'
        tooltip(cancel) == 'Cancel (Esc)'
    }

    def 'a tooltip has one box even when the skin puts another behind its words'() {
        given:
        def box = new TextureRegionDrawable()
        def inner = new TextureRegionDrawable()
        def label = new Label.LabelStyle(skin.get(Label.LabelStyle))
        label.background = inner
        skin.add('lifequest-note-tooltip', new TextTooltip.TextTooltipStyle(label, box))
        when:
        def tips = NoteToolbarIcon.Kind.values().collect {
            NoteToolbarIcon.create(skin, it, 'x', {}).listeners.find { l -> l instanceof NoteTooltip }
        }
        then:
        tips.every { it.container.background.is(box) && it.actor.style.background == null }
        label.background.is(inner)
    }

    def 'the old signature uses the description for both'() {
        when:
        def reload = NoteToolbarIcon.create(skin, NoteToolbarIcon.Kind.RELOAD, 'Reload notes', {})
        then:
        reload.name == 'Reload notes'
        tooltip(reload) == 'Reload notes'
    }

    def 'rename has its own skin key distinct from the pencil'() {
        when:
        def rename = NoteToolbarIcon.create(skin, NoteToolbarIcon.Kind.RENAME, 'Rename', {})
        then:
        rename.style.imageUp.is(skin.get('lifequest-note-toolbar-RENAME', TextureRegionDrawable))
        !rename.style.imageUp.is(skin.get('lifequest-note-toolbar-PENCIL', TextureRegionDrawable))
    }

    def 'no icon or flat button draws a tile under the pointer, even when the skin has one'() {
        given:
        def tile = new TextureRegionDrawable()
        def source = new TextButton.TextButtonStyle(tile, tile, tile, skin.get(Label.LabelStyle).font)
        source.over = tile
        skin.add('default', source)
        when:
        def flat = NoteToolbarIcon.flat(skin, source)
        then:
        NoteToolbarIcon.Kind.values().every {
            def style = NoteToolbarIcon.create(skin, it, 'x', {}).style
            style.up == null && style.over == null && style.down == null && style.checked == null
        }
        [flat.up, flat.over, flat.down, flat.checked, flat.focused].every { it == null }
        source.over.is(tile)
    }

    def 'every icon draws smooth lines at any size and stays inside its picture'() {
        expect:
        NoteToolbarIcon.Kind.values().every { kind ->
            [16, 18, 20, 40].every { size ->
                def cover = NoteToolbarIcon.shape(kind).cover(size)
                cover.length == size * size && cover.every { it >= 0 && it <= 1 } &&
                        cover.any { it > .9f } && cover.any { it > .1f && it < .9f } &&
                        [0, size - 1, size * (size - 1), size * size - 1].every { cover[it] < .5f }
            }
        }
    }

    def 'path data is read as SVG reads it'() {
        given: 'one pixel per unit and a line one wide'
        def at = { VectorIcon icon, int x, int y -> icon.cover(24)[y * 24 + x] }

        expect: 'touching numbers and flags, relative and absolute, lines after a move'
        at(new VectorIcon(24, 1, 'M2.5.5 2.5 9.5'), 2, 5) > .9f
        at(new VectorIcon(24, 1, 'm2.5 5.5 6 0v6h-6z'), 2, 8) > .9f
        and: 'both half circles of an arc'
        def circle = new VectorIcon(24, 1, 'M4.5 12.5a8 8 0 1 0 16 0a8 8 0 1 0-16 0')
        at(circle, 12, 4) > .9f && at(circle, 12, 20) > .9f && at(circle, 12, 12) == 0
        and: 'a quarter turned the short way, through its lower right'
        def quarter = new VectorIcon(24, 1, 'M12.5 4.5A8 8 0 0 1 20.5 12.5')
        at(quarter, 18, 6) > .5f && at(quarter, 14, 10) == 0
    }

    def 'icons are as tall as the words beside them look'() {
        given:
        skin.get(Label.LabelStyle).font.data.lineHeight = line
        expect:
        NoteToolbarIcon.height(skin) == height
        where:
        line || height
        24f  || 20f
        10f  || 16f
        60f  || 28f
        0f   || 20f
    }
}
