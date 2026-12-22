package net.wti.ui.quest.impl

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import spock.lang.Specification

class ChecklistRowChromeSpec extends Specification {
    def "titles use label contrast without changing the skin's standard button style"() {
        given:
        def raised = new BaseDrawable()
        def pressed = new BaseDrawable()
        def disabled = new BaseDrawable()
        def regular = new TextButton.TextButtonStyle(raised, pressed, raised, null)
        regular.disabled = disabled
        regular.disabledFontColor = Color.LIGHT_GRAY
        def label = new Label.LabelStyle(null, Color.WHITE)

        when:
        def flat = ChecklistRowChrome.titleStyle(regular, label)

        then:
        flat.up == null
        flat.checked == null
        flat.disabled != null && !flat.disabled.is(disabled)
        flat.fontColor == Color.WHITE
        flat.disabledFontColor == Color.WHITE
        regular.disabledFontColor == Color.LIGHT_GRAY
        flat.over.is(raised)
        flat.focused.is(raised)
        flat.down.is(pressed)
        regular.up.is(raised)
        regular.checked.is(raised)
        regular.disabled.is(disabled)
    }

    def "titles retain explicit hover and keyboard-focus drawables"() {
        given:
        def regular = new TextButton.TextButtonStyle()
        regular.over = new BaseDrawable()
        regular.focused = new BaseDrawable()

        when:
        def flat = ChecklistRowChrome.titleStyle(regular, new Label.LabelStyle())

        then:
        flat.over.is(regular.over)
        flat.focused.is(regular.focused)
    }
}
