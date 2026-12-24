package net.wti.ui.quest.impl

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.utils.viewport.ScreenViewport
import spock.lang.Specification

class ButtonTooltipSpec extends Specification {
    Graphics previousGraphics
    com.badlogic.gdx.Application previousApp
    Stage stage
    def setup() {
        previousGraphics = Gdx.graphics
        previousApp = Gdx.app
        Gdx.app = Stub(com.badlogic.gdx.Application)
        Gdx.graphics = Stub(Graphics) { getWidth() >> 800; getHeight() >> 480 }
        def viewport = new ScreenViewport() {
            @Override void update(int width, int height, boolean center) {
                setWorldSize(width, height); setScreenBounds(0, 0, width, height)
            }
        }
        stage = new Stage(viewport, Stub(Batch)) {
            @Override Vector2 screenToStageCoordinates(Vector2 point) { point }
        }
        stage.viewport.update(800, 480, true)
    }
    def cleanup() { stage?.dispose(); Gdx.graphics = previousGraphics; Gdx.app = previousApp }

    private def place(float bx, float by, boolean above) {
        def button = new Actor(); button.setBounds(bx, by, 24, 24)
        stage.addActor(button)
        def tip = new ButtonTooltip<Actor>(new Actor(), above)
        tip.container.setSize(100, 30)
        ButtonTooltip.place(tip, button, above)
        tip.container
    }

    def 'above puts the box edgeDistance over the button, left edges aligned, growing from the bottom left'() {
        when:
        def box = place(100, 200, true)
        then:
        box.x == 100f
        box.y == 224f + 7f
        box.originX == 0f
        box.originY == 0f
    }

    def 'below puts the box top edgeDistance under the button and grows from the top'() {
        when:
        def box = place(100, 200, false)
        then:
        box.x == 100f
        box.y + box.height == 200f - 7f
        box.originX == 0f
        box.originY == 30f
    }

    def 'above flips below at the top of the window'() {
        when:
        def box = place(100, 450, true)
        then:
        box.y + box.height == 450f - 7f
        box.originY == 30f
    }

    def 'below flips above at the bottom of the window'() {
        when:
        def box = place(100, 10, false)
        then:
        box.y == 34f + 7f
        box.originY == 0f
    }

    def 'near the right edge the box moves left only as far as needed and the origin follows the button'() {
        when:
        def box = place(770, 200, true)
        then:
        box.x == 800f - 7f - 100f
        box.originX == 770f - box.x
        box.originY == 0f
    }

    def 'a shown tooltip follows its button even when Scene2D ignores mouse motion'() {
        given:
        def button = new Actor()
        button.setBounds(100, 200, 24, 24)
        stage.addActor(button)
        def tip = new ButtonTooltip<Actor>(new Actor(), true)
        tip.container.setSize(100, 30)
        stage.addActor(tip.container)
        ButtonTooltip.place(tip, button, true)
        def motion = new InputEvent()
        motion.setListenerActor(button)

        when:
        button.setPosition(120, 450)
        tip.mouseMoved(motion, 3, 3)

        then:
        tip.container.x == 120f
        tip.container.y + tip.container.height == 450f - 7f
        tip.container.originY == 30f
    }

    def 'centred stays in the margin beside a narrow button'() {
        given:
        def button = new Actor(); button.setBounds(124, 200, 24, 48)
        stage.addActor(button)
        def tip = new ButtonTooltip<Actor>(new Actor(), true)
        tip.container.setSize(64, 30)
        when:
        ButtonTooltip.place(tip, button, true, true)
        then: 'the parent text starts 76 past the parent arrow, which is 24 left of this one'
        tip.container.x == 104f
        tip.container.x + tip.container.width < 100 + 76
    }
}
