package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Vector2
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.Table
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme
import spock.lang.Specification

/// Drives the same Scene2D flow and parser as the live editor without a GL context.
class WtiStructuredFlowLayoutSpec extends Specification {

    private static final String NESTED =
            '++Nested inline small embeds++\n\n' +
            '[Hi there]<-{Hello! I work good now :-) [tweaks]<-{yup, is good like this}}\n\n' +
            '*Bold* _italic_ __underline__ `inline code` tail with words that wrap at narrow widths.\n'

    private final Application oldApp = Gdx.app
    private final Graphics oldGraphics = Gdx.graphics

    private WtiLiveEditorSession session
    private WtiStructuredFlowContainer flow
    private Table viewport

    void setup() {
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
        }
        Gdx.graphics = Stub(Graphics)
        session = new WtiLiveEditorSession(null)
        flow = new WtiStructuredFlowContainer(session, headlessTheme(), null)
        viewport = new Table()
        viewport.top().left()
        viewport.add(flow).growX().top().left()
        session.addListener({ WtiEditorBlockTree.DocumentSnapshot snapshot ->
            flow.syncBlock(snapshot.rootBlock, snapshot, false)
        } as WtiLiveEditorSession.Listener)
    }

    void cleanup() {
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
    }

    def 'visible rows fit measured text on first layout and on narrow then wide resize'() {
        given:
        session.loadDocument('nested', NESTED, null)
        int caret = NESTED.indexOf('widths.') + 3
        session.setCaret(caret, false)

        when: 'opening the widest viewport first'
        settle(620)
        List<WtiFlowTextBlock> wide = blocks()
        List<Integer> wideLineCounts = wide.collect { it.visualLineCount }

        then:
        wide.size() == 2
        wide.every { fitsMeasuredHeight(it) }
        linesDoNotOverlap(flow)

        when: 'resizing to the panes of approximately 800px and 640px windows'
        settle(390)
        List<Integer> mediumCounts = blocks().collect { it.visualLineCount }
        settle(300)
        List<WtiFlowTextBlock> narrow = blocks()

        then:
        narrow.last().visualLineCount >= mediumCounts.last()
        narrow.last().visualLineCount > wideLineCounts.last()
        narrow.every { fitsMeasuredHeight(it) }
        caretInsideBlock(narrow.last(), caret)
        session.snapshot.caretOffset == caret
        linesDoNotOverlap(flow)

        when: 'returning to the initial width without editing'
        settle(620)

        then:
        blocks().collect { it.visualLineCount } == wideLineCounts
        blocks().every { fitsMeasuredHeight(it) }
        linesDoNotOverlap(flow)
        session.source == NESTED
    }

    def 'closing then reopening a nested section never measures a hidden descendant'() {
        given:
        session.loadDocument('nested', NESTED, null)
        settle(620)
        long outer = flowEntry(session.snapshot.rootBlock, 'Hi there').embedId

        when:
        session.openAndEnterEmbed(outer)
        settle(620)
        long inner = flowEntry(flowEntry(session.snapshot.rootBlock, 'Hi there').bodyBlock, 'tweaks').embedId
        session.openAndEnterEmbed(inner)
        settle(620)
        def innerBox = flow.findSectionBox(inner)
        int innerStart = NESTED.indexOf('yup')
        def activeBody = flow.findTextBlockForOffset(innerStart)

        then:
        innerBox != null
        activeBody != null
        innerBox.bodyContainer.findTextBlockForOffset(innerStart).is(activeBody)
        activeBody.sourceStart <= innerStart
        activeBody.sourceEnd >= innerStart
        fitsMeasuredHeight(activeBody)
        caretInsideBlock(activeBody, innerStart)

        when:
        session.collapseEmbed(inner)
        settle(390)
        def outerBox = flow.findSectionBox(outer)

        then:
        flow.findSectionBox(inner) == null
        flow.findTextBlockForOffset(innerStart) == null
        outerBox != null
        linesDoNotOverlap(outerBox.bodyContainer)
        blocks().every { fitsMeasuredHeight(it) }

        when:
        session.openAndEnterEmbed(inner)
        settle(620)

        then:
        flow.findSectionBox(inner) != null
        fitsMeasuredHeight(flow.findTextBlockForOffset(innerStart))
        linesDoNotOverlap(flow.findSectionBox(outer).bodyContainer)
        session.source == NESTED
    }

    def 'hidden find chrome takes no layout space and find-only does not measure the replace row'() {
        given:
        def find = new WtiFindReplaceBar(session, headlessTheme(), null)
        def firstBodyRow = new Actor()
        viewport.clearChildren()
        viewport.add(find).growX().row()
        viewport.add(firstBodyRow).size(10).left()
        settle(300)
        float restingTop = firstBodyRow.y

        expect:
        !find.visible
        find.minHeight == 0f
        find.prefHeight == 0f
        find.minWidth == 0f
        find.prefWidth == 0f

        when:
        find.open(false)
        settle(300)
        float searchHeight = find.prefHeight
        float searchBodyTop = firstBodyRow.y

        then:
        find.visible
        searchHeight > 0f
        searchBodyTop < restingTop

        when:
        find.open(true)
        settle(300)

        then:
        find.prefHeight > searchHeight
        firstBodyRow.y < searchBodyTop

        when:
        find.open(false)
        settle(300)

        then:
        find.prefHeight == searchHeight
        firstBodyRow.y == searchBodyTop

        when:
        find.closeBar()
        settle(300)

        then:
        !find.visible
        firstBodyRow.y == restingTop
        find.prefHeight == 0f
        find.prefWidth == 0f
    }

    def 'nested section mode and close buttons are reachable inside a preview-width editor'() {
        given:
        def editor = new WtiStructuredDocumentView(null, null, headlessShellTheme(), null)
        viewport.clearChildren()
        viewport.add(editor).growX()
        editor.loadDocument('14-r2-fenced-code-blocks-f72ad20c2983331b', NESTED, null)
        def live = editor.session
        live.openAndEnterEmbed(flowEntry(live.snapshot.rootBlock, 'Hi there').embedId)
        long inner = flowEntry(flowEntry(live.snapshot.rootBlock, 'Hi there').bodyBlock, 'tweaks').embedId
        live.openAndEnterEmbed(inner)
        def root = editor.children.find { it instanceof WtiStructuredFlowContainer }
        def box = root.findSectionBox(inner)

        expect:
        widthFits(editor, box, paneWidth)
        live.snapshot.activeEmbedId == inner
        live.source == NESTED

        where:
        paneWidth << [610f, 530f]
    }

    private boolean widthFits(WtiStructuredDocumentView editor, WtiSectionEditorBox box, float width) {
        settle(width)
        List<WtiEmbedModeChip> modeChips = actorsWithin(box, WtiEmbedModeChip)
        assert modeChips.size() == 4 : "expected 4 mode controls, found ${modeChips.size()}"
        assert (modeChips.collect { it.variant } as Set) == (WtiEmbedVariant.values() as Set)
        List<TextButton> closeButtons = actorsWithin(box, TextButton).findAll {
            !(it instanceof WtiEmbedModeChip) && it.text.toString() == 'x'
        }
        assert closeButtons.size() == 1 : "expected 1 close button, found ${closeButtons.size()}"
        List<Actor> controls = []
        controls.addAll(modeChips)
        controls.addAll(closeButtons)
        assert controls.size() == 5
        assert controls.every { it.width > 0f && it.height > 0f }
        def rightEdges = controls.collect { it.localToStageCoordinates(new Vector2(it.width, 0)).x }
        assert rightEdges.every { it <= width } :
                "pane=$width, viewWidth=${editor.width}, min=${editor.minWidth}, boxWidth=${box.width}, boxMin=${box.minWidth}, rightEdges=$rightEdges"
        return true
    }

    private static <T extends Actor> List<T> actorsWithin(Group container, Class<T> type) {
        return container.children.collectMany { child ->
            if (type.isInstance(child)) {
                return [type.cast(child)]
            }
            if (child instanceof Group) {
                return actorsWithin(child, type)
            }
            return []
        }
    }

    private void settle(float width) {
        viewport.setSize(width, 1000)
        // Advance independent layout/animation frames instead of asserting an intermediate size.
        6.times {
            viewport.act(0.1f)
            viewport.validate()
        }
    }

    private List<WtiFlowTextBlock> blocks() {
        List<WtiFlowTextBlock> result = []
        flow.collectTextBlocksInOrder(result)
        return result
    }

    private static boolean fitsMeasuredHeight(WtiFlowTextBlock block) {
        return Math.abs(block.height - block.prefHeight) < 1f
    }

    private static boolean caretInsideBlock(WtiFlowTextBlock block, int offset) {
        def origin = block.localToStageCoordinates(new Vector2())
        def caret = block.getStageAnchorForSourceOffset(offset)
        return caret.x >= origin.x && caret.x <= origin.x + block.width &&
                caret.y >= origin.y && caret.y + caret.lineHeight <= origin.y + block.height
    }

    private static boolean linesDoNotOverlap(WtiStructuredFlowContainer container) {
        def rows = container.children.toList()
        return rows.collate(2, 1, false).every { pair ->
            pair[1].y + pair[1].height <= pair[0].y + 1f
        }
    }

    private static WtiEditorBlockTree.EmbedEntry flowEntry(WtiEditorBlockTree.BlockNode block, String label) {
        return block.slices.find { it.embed?.rawLabel == label }.embed
    }

    private static WtiLiveEditorTheme headlessTheme() {
        return new WtiLiveEditorTheme(headlessShellTheme())
    }

    private static WtiDemoShellTheme headlessShellTheme() {
        def data = new BitmapFont.BitmapFontData()
        data.capHeight = 14f
        data.lineHeight = 16f
        data.spaceXadvance = 8f
        def font = new BitmapFont(data, new TextureRegion(), false)
        for (int code = 32; code < 127; code++) {
            def glyph = new BitmapFont.Glyph()
            glyph.id = code
            glyph.width = code == 32 ? 0 : 7
            glyph.height = code == 32 ? 0 : 12
            glyph.xadvance = 8
            data.setGlyph(code, glyph)
        }
        def label = new Label.LabelStyle(font, Color.WHITE)
        def scroll = new ScrollPane.ScrollPaneStyle()
        def drawable = new BaseDrawable()
        def button = new TextButton.TextButtonStyle(drawable, drawable, null, font)
        return new WtiDemoShellTheme(
                label, label, label, label, label, label, label, label, label,
                new SelectBox.SelectBoxStyle(), scroll, button, drawable, drawable, drawable, drawable, drawable,
                new WtiDocStyle(label), [])
    }
}
