package net.wti.ui.controls.date

import com.badlogic.gdx.Application
import com.badlogic.gdx.Files
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.Input.Keys
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.InputListener
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.Touchable
import com.badlogic.gdx.scenes.scene2d.actions.Actions
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.controls.focus.KeyboardFocusScope
import spock.lang.Specification

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle

class WtiDatePickerSpec extends Specification {
    private def originalApp, originalInput, originalGraphics, originalFiles
    private Skin skin
    private Stage stage
    private Actor opener
    private final List<LocalDate> committed = []
    private final List<String> events = []

    def setup() {
        originalApp = Gdx.app
        originalInput = Gdx.input
        originalGraphics = Gdx.graphics
        originalFiles = Gdx.files
        Gdx.app = Stub(Application) { getType() >> Application.ApplicationType.HeadlessDesktop }
        Gdx.input = Stub(Input)
        Gdx.files = Stub(Files)
        Gdx.graphics = Stub(Graphics) { getWidth() >> 800; getHeight() >> 600 }
        def viewport = new ScreenViewport() {
            @Override
            void update(int width, int height, boolean center) {
                setWorldSize(width, height)
                setScreenBounds(0, 0, width, height)
            }

            @Override
            Vector2 unproject(Vector2 screen) {
                return screen.set(screen.x, (screenHeight - screen.y) as float)
            }
        }
        stage = new Stage(viewport, Stub(Batch))
        opener = new Actor()
        stage.addActor(opener)
        stage.setKeyboardFocus(opener)
        stage.setScrollFocus(opener)

        skin = new Skin()
        def data = new BitmapFont.BitmapFontData(lineHeight: 18, capHeight: 14, spaceXadvance: 8)
        (32..126).each { code ->
            data.setGlyph(code, new BitmapFont.Glyph(id: code, xadvance: 8, width: 8, height: 14))
        }
        def font = new BitmapFont(data, new TextureRegion(), false) {
            @Override
            protected void load(BitmapFont.BitmapFontData ignored) {}
        }
        def background = new BaseDrawable()
        skin.add('default-font', font)
        skin.add('default', new Label.LabelStyle(font, Color.WHITE))
        skin.add('default', new TextButton.TextButtonStyle(background, null, null, font))
        skin.add('default', new Window.WindowStyle(font, Color.WHITE, background))
    }

    def cleanup() {
        stage?.dispose()
        skin?.dispose()
        Gdx.app = originalApp
        Gdx.input = originalInput
        Gdx.graphics = originalGraphics
        Gdx.files = originalFiles
    }

    def "February starts in its locale's weekday column, contains leap day and leaves out-of-month cells blank"() {
        given:
        def grid = new CivilCalendarMonth(YearMonth.of(2024, 2), locale)

        expect:
        grid.weekday(0) == first
        grid.weekday(dayOneIndex) == DayOfWeek.THURSDAY
        grid.dateAt(dayOneIndex - 1) == null
        grid.dateAt(dayOneIndex) == date('2024-02-01')
        grid.dateAt(dayOneIndex + 28) == date('2024-02-29')
        grid.dateAt(dayOneIndex + 29) == null
        grid.dateAt(41) == null

        where:
        locale        | first            | dayOneIndex
        Locale.US     | DayOfWeek.SUNDAY | 4
        Locale.FRANCE | DayOfWeek.MONDAY | 3
    }

    def "an actual six-row Scene2D grid has locale headings and non-color selection and bound markers"() {
        given:
        def picker = open('2021-05-30', '2021-05-28', '2021-05-31', Locale.FRANCE)
        Table days = picker.findActor('calendar-days')

        expect:
        days.cells.size == 49
        days.cells.get(0).actor.text.toString() == DayOfWeek.MONDAY.getDisplayName(TextStyle.SHORT_STANDALONE, Locale.FRANCE)
        days.cells.get(7 + 35).actor.name == 'calendar-day-2021-05-31'
        text(picker, 'calendar-day-2021-05-30') == '[30]'
        text(picker, 'calendar-day-2021-05-27') == '(27)'
        picker.findActor('calendar-day-2021-05-27').getTouchable() == Touchable.disabled
        picker.findActor('calendar-day-2021-05-31').getTouchable() == Touchable.enabled
        committed.empty
    }

    def "keyboard navigates leap day and clamps at inclusive bounds without publishing until Enter"() {
        given:
        def picker = open('2024-01-31', '2024-01-30', '2024-03-03')

        when:
        key(Keys.PAGE_DOWN)

        then:
        text(picker, 'calendar-day-2024-02-29') == '[29]'
        stage.keyboardFocus.is(picker)
        stage.scrollFocus.is(picker)
        committed.empty

        when:
        key(Keys.RIGHT)
        key(Keys.DOWN)
        key(Keys.PAGE_DOWN)

        then:
        text(picker, 'calendar-day-2024-03-03') == '[3]'
        picker.findActor('calendar-next').disabled
        committed.empty

        when:
        key(Keys.NUMPAD_ENTER)
        key(Keys.ENTER)

        then:
        committed == [date('2024-03-03')]
        events == ['dismiss', 'pick']
        picker.stage == null
        stage.keyboardFocus.is(opener)
        stage.scrollFocus.is(opener)
    }

    def "month controls cross a new year, Escape and host hide discard edits, reopen resets the draft"() {
        given:
        def picker = open('2026-12-31')

        when:
        tap(picker.findActor('calendar-next'), 0)
        key(Keys.RIGHT)

        then:
        text(picker, 'calendar-day-2027-02-01') == '[1]'
        committed.empty

        when:
        key(Keys.ESCAPE)

        then:
        committed.empty
        events == ['dismiss']
        stage.keyboardFocus.is(opener)

        when:
        picker.show(stage)

        then:
        text(picker, 'calendar-day-2026-12-31') == '[31]'

        when:
        picker.hide(null)
        picker.hide(null)

        then:
        events == ['dismiss', 'dismiss']
        committed.empty
        stage.scrollFocus.is(opener)
    }

    def "mouse and touch choose a draft but only the Choose date button publishes it"() {
        given:
        def picker = open('2024-02-10', '2024-02-09', '2024-02-27')

        when:
        tap(picker.findActor('calendar-day-2024-02-28'), 0)
        tap(picker.findActor('calendar-day-2024-02-21'), pointer)

        then:
        committed.empty
        text(picker, 'calendar-day-2024-02-21') == '[21]'
        text(picker, 'calendar-day-2024-02-28') == '(28)'

        when:
        tap(picker.findActor('calendar-confirm'), pointer)

        then:
        committed == [date('2024-02-21')]
        events == ['dismiss', 'pick']
        stage.keyboardFocus.is(opener)

        where:
        pointer << [0, 1]
    }

    def "the existing keyboard scope activates a focused Cancel without committing a draft"() {
        given:
        def scope = new KeyboardFocusScope(stage)
        def picker = open('2024-02-15')
        key(Keys.RIGHT)
        stage.setKeyboardFocus(picker.findActor('calendar-cancel'))

        when:
        key(Keys.ENTER)

        then:
        committed.empty
        events == ['dismiss']
        stage.keyboardFocus.is(opener)

        cleanup:
        scope?.dispose()
    }

    def "invalid bounds are rejected, while an out-of-range seed is clamped into one valid day"() {
        given:
        def seed = date('2024-01-01')
        def bound = date('2024-03-15')

        when:
        new WtiDatePicker(skin, 'Pick date', Locale.US, seed, bound.plusDays(1), bound, { value -> })

        then:
        thrown(IllegalArgumentException)

        when:
        def picker = open('2024-01-01', '2024-03-15', '2024-03-15')
        [Keys.LEFT, Keys.UP, Keys.RIGHT, Keys.DOWN, Keys.PAGE_UP, Keys.PAGE_DOWN].each { key(it) }

        then:
        text(picker, 'calendar-day-2024-03-15') == '[15]'
        committed.empty
    }

    def "ordinary fade-out and reopen twice restores opacity and does not leave an invisible modal"() {
        given:
        def scope = new KeyboardFocusScope(stage)
        def picker = open('2024-02-15')
        opener.setBounds(0, 0, stage.width, stage.height)
        int backgroundPresses = 0
        opener.addListener(new InputListener() {
            @Override
            boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                backgroundPresses++
                true
            }
        })

        when:
        2.times { cycle ->
            key(Keys.RIGHT)
            picker.hide()
            picker.hide()
            advancePickerActions()

            assert picker.stage == null
            assert stage.keyboardFocus.is(opener) && stage.scrollFocus.is(opener)
            assert stage.hit(400, 300, true).is(opener)
            stage.touchDown(400, 300, 0, Input.Buttons.LEFT)
            stage.touchUp(400, 300, 0, Input.Buttons.LEFT)
            assert backgroundPresses == cycle + 1

            picker.show(stage)
            advancePickerActions()
            assert picker.color.a == 1f
            assert stage.keyboardFocus.is(picker) && stage.scrollFocus.is(picker)
            assert text(picker, 'calendar-day-2024-02-15') == '[15]'
            def hit = stage.hit(400, 300, true)
            assert hit.is(picker) || hit.isDescendantOf(picker)
            stage.touchDown(400, 300, 0, Input.Buttons.LEFT)
            stage.touchUp(400, 300, 0, Input.Buttons.LEFT)
            assert backgroundPresses == cycle + 1
        }

        then:
        committed.empty
        events == ['dismiss', 'dismiss']

        when:
        tap(picker.findActor('calendar-day-2024-02-20'), 1)
        tap(picker.findActor('calendar-confirm'), 1)
        key(Keys.ENTER)

        then:
        picker.stage == null
        committed == [date('2024-02-20')]
        events == ['dismiss', 'dismiss', 'dismiss', 'pick']
        stage.keyboardFocus.is(opener) && stage.scrollFocus.is(opener)

        cleanup:
        scope?.dispose()
    }

    def "immediate dismissal can oppose an explicit opening animation without replaying it on reuse"() {
        given:
        def picker = open('2024-02-15')
        picker.hide(null)

        when:
        picker.show(stage, Actions.sequence(Actions.alpha(0.2f), Actions.fadeIn(10f)))
        stage.act(0.1f)

        then:
        picker.color.a == 0.2f
        stage.keyboardFocus.is(picker) && stage.scrollFocus.is(picker)

        when:
        picker.hide(null)
        picker.show(stage)
        advancePickerActions()

        then:
        picker.color.a == 1f
        text(picker, 'calendar-day-2024-02-15') == '[15]'
        stage.keyboardFocus.is(picker) && stage.scrollFocus.is(picker)

        when:
        tap(picker.findActor('calendar-cancel'), 0)

        then:
        committed.empty
        events == ['dismiss', 'dismiss', 'dismiss']
        picker.stage == null
        stage.keyboardFocus.is(opener) && stage.scrollFocus.is(opener)
    }

    private void advancePickerActions() {
        // Scene2D advances one member of a sequence per frame.
        12.times { stage.act(0.1f) }
    }

    private WtiDatePicker open(String initial, String earliest = null, String latest = null, Locale locale = Locale.US) {
        new WtiDatePicker(skin, 'Pick date', locale, date(initial), date(earliest), date(latest), { LocalDate result ->
            assert stage.keyboardFocus.is(opener)
            events << 'pick'
            committed << result
        }).onDismiss { events << 'dismiss' }.show(stage)
    }

    private void tap(Actor actor, int pointer) {
        assert actor != null
        def dialog = stage.actors.find { it instanceof WtiDatePicker }
        dialog.validate()
        ((Table) dialog.findActor('calendar-days')).validate()
        def center = actor.localToStageCoordinates(new Vector2(actor.width / 2 as float, actor.height / 2 as float))
        int x = Math.round(center.x)
        int y = Math.round(stage.height - center.y)
        stage.touchDown(x, y, pointer, Input.Buttons.LEFT)
        stage.touchUp(x, y, pointer, Input.Buttons.LEFT)
    }

    private void key(int code) {
        stage.keyDown(code)
        stage.keyUp(code)
    }

    private static String text(WtiDatePicker picker, String name) {
        ((Label) picker.findActor(name)).text.toString()
    }

    private static LocalDate date(String value) {
        value == null ? null : LocalDate.parse(value)
    }
}
