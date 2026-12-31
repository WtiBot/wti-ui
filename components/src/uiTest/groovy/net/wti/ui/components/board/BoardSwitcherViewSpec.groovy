package net.wti.ui.components.board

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
import com.badlogic.gdx.scenes.scene2d.ui.Button
import com.badlogic.gdx.scenes.scene2d.ui.Image
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Skin
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.Window
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.Drawable
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.controls.focus.KeyboardFocusScope
import spock.lang.Specification
import spock.lang.Unroll

class BoardSwitcherViewSpec extends Specification {

    private def originalApp
    private def originalInput
    private def originalGraphics
    private def originalFiles

    private Skin skin
    private Stage stage
    private BoardSwitcherView switcher
    private Drawable harborIcon
    private Drawable orchardIcon
    private List<String> selected = []
    private List<String> unconfiguredActions = []
    private List<Boolean> openEvents = []

    def setup() {
        originalApp = Gdx.app
        originalInput = Gdx.input
        originalGraphics = Gdx.graphics
        originalFiles = Gdx.files

        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
        }
        Gdx.input = Stub(Input)
        Gdx.files = Stub(Files)
        Gdx.graphics = Stub(Graphics) {
            getWidth() >> 800
            getHeight() >> 600
        }

        stage = createStage(800f, 600f)

        skin = new Skin()
        def font = createSyntheticFont()
        harborIcon = new BaseDrawable()
        orchardIcon = new BaseDrawable()
        def up = new BaseDrawable()
        def over = new BaseDrawable()
        def checked = new BaseDrawable()
        def checkedOver = new BaseDrawable()

        def buttonStyle = new TextButton.TextButtonStyle(up, null, checked, font)
        buttonStyle.over = over
        buttonStyle.checkedOver = checkedOver
        buttonStyle.fontColor = Color.WHITE
        buttonStyle.overFontColor = Color.YELLOW

        skin.add("default-font", font)
        skin.add("default", new Label.LabelStyle(font, Color.WHITE))
        skin.add("default", buttonStyle)
        skin.add("default", new ScrollPane.ScrollPaneStyle())
        skin.add("default", new Window.WindowStyle(font, Color.WHITE, new BaseDrawable()))
        skin.add("icon-harbor", harborIcon, Drawable)
        skin.add("icon-orchard", orchardIcon, Drawable)

        def listener = new BoardSwitchListener() {
            @Override
            void onBoardSelected(String boardId) {
                selected << boardId
            }

            @Override
            void onUnconfiguredAction(String boardId) {
                unconfiguredActions << boardId
            }

            @Override
            void onChooserOpenChanged(boolean open) {
                openEvents << open
            }
        }
        switcher = new BoardSwitcherView(skin, listener)
        switcher.setItems(defaultItems(), "harbor")
        switcher.setBounds(40f, 460f, 220f, 48f)
        stage.addActor(switcher)
        switcher.validate()
    }

    def cleanup() {
        switcher?.dispose()
        stage?.dispose()
        skin?.dispose()
        Gdx.app = originalApp
        Gdx.input = originalInput
        Gdx.graphics = originalGraphics
        Gdx.files = originalFiles
    }

    def "trigger renders current board icon drawable, custom provider override, fallback badge, and placeholder"() {
        when: "current item resolves its icon drawable from Skin"
        def iconActor = switcher.findActor(BoardSwitcherView.NAME_TRIGGER_ICON)
        def nameLabel = switcher.findActor(BoardSwitcherView.NAME_TRIGGER_NAME) as Label

        then:
        iconActor instanceof Image
        (iconActor as Image).drawable.is(harborIcon)
        nameLabel.text.toString() == "North Harbor"
        switcher.accessibleTriggerDescription == "Board: North Harbor (collapsed)"

        when: "custom icon provider overrides the drawable"
        def overrideIcon = new BaseDrawable()
        switcher.setIconProvider({ BoardSwitchItem item, Skin s ->
            item.id == "harbor" ? overrideIcon : null
        } as BoardSwitchIconProvider)

        then:
        def overridden = switcher.findActor(BoardSwitcherView.NAME_TRIGGER_ICON) as Image
        overridden.drawable.is(overrideIcon)

        when: "no drawable exists for an item"
        switcher.setIconProvider(null)
        switcher.setCurrentBoardId("studio")

        then:
        def badge = switcher.findActor(BoardSwitcherView.NAME_TRIGGER_ICON)
        badge instanceof Label
        (badge as Label).text.toString() == "E"
        (switcher.findActor(BoardSwitcherView.NAME_TRIGGER_NAME) as Label).text.toString() == "East Studio"

        when: "current board id is null or unknown"
        switcher.setCurrentBoardId("missing")

        then:
        (switcher.findActor(BoardSwitcherView.NAME_TRIGGER_NAME) as Label).text.toString() == "Select board"
        switcher.accessibleTriggerDescription == "Board: Select board (collapsed)"
    }

    @Unroll
    def "one tap opens chooser and next tap selects configured board without optimistic mutation (pointer=#pointer)"() {
        when: "first tap on trigger opens chooser"
        tap(switcher.triggerButton, pointer)

        then:
        switcher.chooserOpen
        openEvents == [true]
        switcher.accessibleTriggerDescription == "Board: North Harbor (expanded)"
        switcher.getItemButton("harbor").checked
        !switcher.getItemButton("orchard").checked
        switcher.getItemButton("harbor").findActor(BoardSwitcherView.NAME_ITEM_STATUS_PREFIX + "harbor") != null
        selected.empty
        unconfiguredActions.empty

        when: "second tap chooses another configured board"
        tap(switcher.getItemButton("orchard"), pointer)

        then:
        !switcher.chooserOpen
        openEvents == [true, false]
        selected == ["orchard"]
        unconfiguredActions.empty
        stage.keyboardFocus.is(switcher.triggerButton)
        switcher.currentBoardId == "harbor"

        when: "host applies authoritative snapshot"
        switcher.setCurrentBoardId("orchard")

        then:
        switcher.currentBoardId == "orchard"
        (switcher.findActor(BoardSwitcherView.NAME_TRIGGER_NAME) as Label).text.toString() == "West Orchard"
        (switcher.findActor(BoardSwitcherView.NAME_TRIGGER_ICON) as Image).drawable.is(orchardIcon)

        where:
        pointer << [0, 1]
    }

    def "selecting the already-current configured item or re-tapping trigger closes without redundant callback"() {
        when:
        tap(switcher.triggerButton, 0)
        tap(switcher.getItemButton("harbor"), 0)

        then:
        !switcher.chooserOpen
        selected.empty
        unconfiguredActions.empty
        openEvents == [true, false]

        when:
        tap(switcher.triggerButton, 0)
        tap(switcher.triggerButton, 0)

        then:
        !switcher.chooserOpen
        selected.empty
        unconfiguredActions.empty
        openEvents == [true, false, true, false]
    }

    def "unconfigured item renders action caption and emits unconfigured callback instead of selection"() {
        given:
        switcher.openChooser()
        def unconfiguredRow = switcher.getItemButton("studio")
        def statusLabel = unconfiguredRow.findActor(BoardSwitcherView.NAME_ITEM_STATUS_PREFIX + "studio") as Label

        expect:
        statusLabel != null
        statusLabel.text.toString() == "Configure"
        switcher.getAccessibleItemDescription("studio") == "East Studio (Configure)"
        switcher.getAccessibleItemDescription("harbor") == "North Harbor (Current)"

        when:
        tap(unconfiguredRow, 1)

        then:
        !switcher.chooserOpen
        selected.empty
        unconfiguredActions == ["studio"]
        stage.keyboardFocus.is(switcher.triggerButton)
    }

    @Unroll
    def "click-away backdrop dismisses chooser without activating underlying controls (pointer=#pointer)"() {
        given:
        int underlyingClicks = 0
        def underlying = new Actor()
        underlying.setBounds(500f, 100f, 200f, 100f)
        underlying.addListener(new InputListener() {
            @Override
            boolean touchDown(InputEvent event, float x, float y, int p, int button) {
                underlyingClicks++
                true
            }
        })
        stage.addActor(underlying)
        switcher.openChooser()

        when:
        tapStage(600f, 150f, pointer)

        then:
        !switcher.chooserOpen
        underlyingClicks == 0
        selected.empty
        unconfiguredActions.empty
        stage.keyboardFocus.is(switcher.triggerButton)

        where:
        pointer << [0, 1]
    }

    def "Escape, detach, and dispose close chooser and clean up Stage listeners"() {
        given:
        switcher.openChooser()

        when:
        key(Keys.ESCAPE)

        then:
        !switcher.chooserOpen
        stage.keyboardFocus.is(switcher.triggerButton)

        when: "reopen and remove switcher from stage"
        switcher.openChooser()
        switcher.remove()

        then:
        !switcher.chooserOpen
        switcher.chooserTable.stage == null

        when: "reattach, reopen, and dispose"
        stage.addActor(switcher)
        switcher.openChooser()
        switcher.dispose()

        then:
        !switcher.chooserOpen
        switcher.chooserTable.stage == null
        !stage.keyDown(Keys.ESCAPE)
    }

    def "keyboard navigation works with KeyboardFocusScope including repeat guards and Tab dismissal"() {
        given:
        def scope = new KeyboardFocusScope(stage)
        def after = new Button(new Button.ButtonStyle(skin.get(TextButton.TextButtonStyle)))
        after.setName("after-control")
        after.setBounds(320f, 460f, 100f, 48f)
        stage.addActor(after)
        stage.keyboardFocus = switcher.triggerButton

        when: "repeat Enter opens only on release"
        4.times { stage.keyDown(Keys.ENTER) }

        then:
        !switcher.chooserOpen

        when:
        stage.keyUp(Keys.ENTER)

        then:
        switcher.chooserOpen
        stage.keyboardFocus.is(switcher.getItemButton("harbor"))

        when: "Down/Up/Home/End navigate chooser items"
        key(Keys.DOWN)

        then:
        stage.keyboardFocus.is(switcher.getItemButton("orchard"))

        when:
        key(Keys.END)

        then:
        stage.keyboardFocus.is(switcher.getItemButton("studio"))

        when:
        key(Keys.DOWN)

        then:
        stage.keyboardFocus.is(switcher.getItemButton("harbor"))

        when:
        key(Keys.UP)

        then:
        stage.keyboardFocus.is(switcher.getItemButton("studio"))

        when: "Space activates unconfigured entry once on release"
        3.times { stage.keyDown(Keys.SPACE) }
        stage.keyUp(Keys.SPACE)

        then:
        !switcher.chooserOpen
        unconfiguredActions == ["studio"]
        selected.empty
        stage.keyboardFocus.is(switcher.triggerButton)

        when: "Tabbing outside an open chooser closes it without stealing focus"
        switcher.openChooser()
        stage.keyboardFocus = after

        then:
        !switcher.chooserOpen
        stage.keyboardFocus.is(after)

        cleanup:
        scope?.dispose()
    }

    def "standalone keyboard navigation works without KeyboardFocusScope"() {
        given:
        stage.keyboardFocus = switcher.triggerButton

        when:
        key(Keys.DOWN)

        then:
        switcher.chooserOpen
        stage.keyboardFocus.is(switcher.getItemButton("harbor"))

        when:
        key(Keys.DOWN)
        key(Keys.ENTER)

        then:
        !switcher.chooserOpen
        selected == ["orchard"]
        unconfiguredActions.empty
        stage.keyboardFocus.is(switcher.triggerButton)
    }

    def "chooser stays inside a modal Window when hosted inside one"() {
        given:
        def scope = new KeyboardFocusScope(stage)
        switcher.remove()
        def modal = new Window("Host", skin)
        modal.modal = true
        modal.setBounds(100f, 80f, 420f, 360f)
        switcher.setBounds(12f, 240f, 200f, 48f)
        modal.addActor(switcher)
        stage.addActor(modal)
        modal.validate()
        switcher.validate()

        when:
        switcher.openChooser()

        then:
        switcher.chooserOpen
        switcher.chooserTable.isDescendantOf(modal)
        stage.keyboardFocus.is(switcher.getItemButton("harbor"))

        when:
        key(Keys.DOWN)
        key(Keys.ENTER)

        then:
        !switcher.chooserOpen
        selected == ["orchard"]
        stage.keyboardFocus.is(switcher.triggerButton)

        cleanup:
        scope?.dispose()
    }

    def "trigger and rows honor minimum touch target height and ignore stale presses"() {
        when:
        switcher.openChooser()

        then:
        switcher.triggerButton.height >= 48f
        switcher.getItemButton("harbor").height >= 48f
        switcher.getItemButton("orchard").height >= 48f
        switcher.getItemButton("studio").height >= 48f

        when: "pointer held on trigger while disabled and re-enabled cannot toggle"
        switcher.closeChooser()
        def triggerCenter = stagePoint(switcher.triggerButton)
        stage.touchDown(triggerCenter.x as int, screenY(triggerCenter.y) as int, 0, Input.Buttons.LEFT)
        switcher.disabled = true
        switcher.disabled = false
        stage.touchUp(triggerCenter.x as int, screenY(triggerCenter.y) as int, 0, Input.Buttons.LEFT)

        then:
        !switcher.chooserOpen

        when: "pointer held on item across live snapshot replacement cannot commit stale item"
        switcher.openChooser()
        def orchard = switcher.getItemButton("orchard")
        def itemCenter = stagePoint(orchard)
        stage.touchDown(itemCenter.x as int, screenY(itemCenter.y) as int, 0, Input.Buttons.LEFT)
        switcher.setItems([
                BoardSwitchItem.configured("harbor", "North Harbor", null),
                BoardSwitchItem.configured("meadow", "South Meadow", null)
        ], "harbor")
        stage.touchUp(itemCenter.x as int, screenY(itemCenter.y) as int, 0, Input.Buttons.LEFT)

        then:
        selected.empty
        unconfiguredActions.empty
    }

    def "empty board list opens with readable empty label and closes cleanly on Escape"() {
        given:
        switcher.setSnapshot(BoardSwitchSnapshot.empty())

        when:
        switcher.openChooser()

        then:
        switcher.chooserOpen
        def emptyLabel = switcher.chooserTable.findActor(BoardSwitcherView.NAME_EMPTY) as Label
        emptyLabel != null
        emptyLabel.text.toString() == "No boards available"

        when:
        key(Keys.ESCAPE)

        then:
        !switcher.chooserOpen
        stage.keyboardFocus.is(switcher.triggerButton)
    }

    def "responsive layout anchors on desktop, flips near bottom edge, switches to compact, and scrolls when short"() {
        when: "desktop wide viewport with trigger near right edge"
        resizeStage(1280f, 720f)
        switcher.setBounds(1120f, 600f, 140f, 48f)
        switcher.validate()
        switcher.openChooser()

        then:
        !switcher.compactChooserLayout
        switcher.chooserTable.x >= 8f - 0.01f
        switcher.chooserTable.x + switcher.chooserTable.width <= 1280f - 8f + 0.01f
        switcher.chooserTable.y + switcher.chooserTable.height <= 600f

        when: "trigger moves near bottom edge"
        switcher.setBounds(40f, 12f, 220f, 48f)
        switcher.repositionChooser()

        then:
        switcher.chooserTable.y >= 12f + 48f - 0.01f
        switcher.chooserTable.y + switcher.chooserTable.height <= 720f - 8f + 0.01f

        when: "viewport resizes to narrow mobile width while open"
        resizeStage(360f, 640f)
        switcher.setBounds(16f, 560f, 160f, 48f)
        switcher.act(0.016f)

        then:
        switcher.compactChooserLayout
        Math.abs(switcher.chooserTable.x - 8f) < 0.01f
        Math.abs(switcher.chooserTable.width - (360f - 16f)) < 0.01f

        when: "short viewport with many boards clamps height and enables vertical scrolling"
        def many = (1..12).collect { idx ->
            BoardSwitchItem.builder("board-${idx}", "Fixture Board ${idx}")
                    .subtitle("Secondary line for layout verification")
                    .configured(true)
                    .build()
        }
        switcher.setItems(many, "board-1")
        resizeStage(640f, 220f)
        switcher.setBounds(20f, 150f, 220f, 48f)
        switcher.act(0.016f)
        def scroll = switcher.chooserTable.findActor(BoardSwitcherView.NAME_CHOOSER_SCROLL) as ScrollPane

        then:
        switcher.chooserTable.y >= 8f - 0.01f
        switcher.chooserTable.y + switcher.chooserTable.height <= 220f - 8f + 0.01f
        scroll != null
        scroll.maxY > 0f
    }

    private static List<BoardSwitchItem> defaultItems() {
        [
                BoardSwitchItem.configured("harbor", "North Harbor", "icon-harbor"),
                BoardSwitchItem.configured("orchard", "West Orchard", "icon-orchard"),
                BoardSwitchItem.unconfigured("studio", "East Studio", "icon-studio", "Configure")
        ]
    }

    private void resizeStage(float width, float height) {
        stage.viewport.update(width as int, height as int, true)
    }

    private void tap(Actor actor, int pointer) {
        assert actor != null
        switcher.validate()
        switcher.chooserTable.validate()
        def point = stagePoint(actor)
        tapStage(point.x, point.y, pointer)
    }

    private void tapStage(float stageX, float stageY, int pointer) {
        int x = Math.round(stageX)
        int y = Math.round(screenY(stageY))
        stage.touchDown(x, y, pointer, Input.Buttons.LEFT)
        stage.touchUp(x, y, pointer, Input.Buttons.LEFT)
    }

    private float screenY(float stageY) {
        return stage.height - stageY
    }

    private static Vector2 stagePoint(Actor actor) {
        actor.localToStageCoordinates(new Vector2((actor.width / 2f) as float, (actor.height / 2f) as float))
    }

    private void key(int keycode) {
        stage.keyDown(keycode)
        stage.keyUp(keycode)
    }

    private Stage createStage(float width, float height) {
        def viewport = new ScreenViewport() {
            @Override
            void update(int w, int h, boolean center) {
                setWorldSize(w, h)
                setScreenBounds(0, 0, w, h)
            }

            @Override
            Vector2 unproject(Vector2 screen) {
                return screen.set(screen.x, (screenHeight - screen.y) as float)
            }
        }
        def created = new Stage(viewport, Stub(Batch))
        created.viewport.update(width as int, height as int, true)
        created
    }

    private static BitmapFont createSyntheticFont() {
        def data = new BitmapFont.BitmapFontData(lineHeight: 18f, capHeight: 14f, spaceXadvance: 8f)
        (32..126).each { code ->
            data.setGlyph(code, new BitmapFont.Glyph(id: code, xadvance: 8, width: 8, height: 14))
        }
        new BitmapFont(data, new TextureRegion(), false) {
            @Override
            protected void load(BitmapFont.BitmapFontData ignored) {
            }
        }
    }
}
