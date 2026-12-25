package net.wti.ui.demo.wtilang.shell

import com.badlogic.gdx.utils.viewport.ScreenViewport
import spock.lang.Specification
import spock.lang.Unroll

/// Pure unit specification for {@link WtiUiScale}.
class WtiUiScaleSpec extends Specification {

    @Unroll
    def "detectDisplayScale(#density, #backBufferScale) returns #expected"() {
        expect:
        Math.abs(WtiUiScale.detectDisplayScale(density as float, backBufferScale as float) - (expected as float)) < 0.001f

        where:
        density       | backBufferScale | expected
        0.60f         | 1.0f            | 1.0f
        1.0f          | 1.0f            | 1.0f
        1.7625f       | 1.0f            | 1.7625f
        2.0f          | 2.0f            | 1.0f
        3.0f          | 2.0f            | 1.5f
        4.5f          | 1.0f            | 3.0f
        0.0f          | 1.0f            | 1.0f
        -1.5f         | 1.0f            | 1.0f
        Float.NaN     | 1.0f            | 1.0f
        2.0f          | 0.0f            | 2.0f
        2.0f          | Float.NaN       | 2.0f
    }

    def "parseScaleOverride handles null, blank, clamping, and invalid values"() {
        expect:
        Float.isNaN(WtiUiScale.parseScaleOverride(null))
        Float.isNaN(WtiUiScale.parseScaleOverride(""))
        Float.isNaN(WtiUiScale.parseScaleOverride("   "))
        Math.abs(WtiUiScale.parseScaleOverride("1.5") - 1.5f) < 0.001f
        Math.abs(WtiUiScale.parseScaleOverride("0.2") - WtiUiScale.MIN_EFFECTIVE_SCALE) < 0.001f
        Math.abs(WtiUiScale.parseScaleOverride("9.0") - WtiUiScale.MAX_EFFECTIVE_SCALE) < 0.001f

        when:
        WtiUiScale.parseScaleOverride("abc")

        then:
        thrown(IllegalArgumentException)

        when:
        WtiUiScale.parseScaleOverride("0")

        then:
        thrown(IllegalArgumentException)

        when:
        WtiUiScale.parseScaleOverride("-1.25")

        then:
        thrown(IllegalArgumentException)

        when:
        WtiUiScale.parseScaleOverride("NaN")

        then:
        thrown(IllegalArgumentException)
    }

    def "zoomIn, zoomOut, and resetZoom step cleanly and clamp at bounds"() {
        given:
        def scale = new WtiUiScale()
        scale.updateDisplayMetrics(1.0f, 1.0f)

        expect:
        scale.formatPercentLabel() == "100%"
        !scale.resetZoom()

        when:
        def steppedUp = scale.zoomIn()

        then:
        steppedUp
        Math.abs(scale.userZoom - 1.15f) < 0.001f
        scale.formatPercentLabel() == "115%"

        when: "zooming past max clamps at 2.50"
        20.times { scale.zoomIn() }

        then:
        Math.abs(scale.userZoom - WtiUiScale.MAX_ZOOM) < 0.001f
        !scale.zoomIn()
        scale.formatPercentLabel() == "250%"

        when:
        def resetChanged = scale.resetZoom()

        then:
        resetChanged
        Math.abs(scale.userZoom - 1.0f) < 0.001f
        scale.formatPercentLabel() == "100%"

        when: "zooming past min clamps at 0.75"
        20.times { scale.zoomOut() }

        then:
        Math.abs(scale.userZoom - WtiUiScale.MIN_ZOOM) < 0.001f
        !scale.zoomOut()
        scale.formatPercentLabel() == "75%"
    }

    def "explicit override composes with user zoom and applyTo sets unitsPerPixel without GL camera update"() {
        given:
        def scale = new WtiUiScale(1.5f)
        scale.updateDisplayMetrics(2.5f, 1.0f)
        def updatedBounds = null
        def viewport = new ScreenViewport() {
            @Override
            void update(int width, int height, boolean centerCamera) {
                setWorldSize((float) (width * getUnitsPerPixel()), (float) (height * getUnitsPerPixel()))
                updatedBounds = [width, height, centerCamera]
            }
        }

        expect:
        scale.hasExplicitOverride()
        Math.abs(scale.effectiveScale - 1.5f) < 0.001f
        Math.abs(scale.unitsPerPixel - (1.0f / 1.5f)) < 0.001f
        scale.formatPercentLabel() == "150%"

        when:
        scale.zoomIn()
        scale.applyTo(viewport, 1280, 820)

        then:
        Math.abs(scale.effectiveScale - (1.5f * 1.15f)) < 0.001f
        Math.abs(viewport.unitsPerPixel - (1.0f / (1.5f * 1.15f))) < 0.001f
        updatedBounds == [1280, 820, true]
        Math.abs(viewport.worldWidth - (1280f / (1.5f * 1.15f))) < 0.01f
    }

    @Unroll
    def "computeInitialWindowSize(#monW, #monH) returns #expectedW x #expectedH"() {
        when:
        def size = WtiUiScale.computeInitialWindowSize(monW, monH)

        then:
        size[0] == expectedW
        size[1] == expectedH

        where:
        monW | monH | expectedW | expectedH
        0    | 0    | 1280      | 820
        -100 | 900  | 1280      | 820
        1024 | 768  | 1024      | 768
        1280 | 820  | 1280      | 820
        1920 | 1080 | 1536      | 907
        2560 | 1600 | 2048      | 1344
        3840 | 2160 | 2200      | 1400
    }
}
