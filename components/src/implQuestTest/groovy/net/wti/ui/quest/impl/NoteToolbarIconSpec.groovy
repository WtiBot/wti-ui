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
}
