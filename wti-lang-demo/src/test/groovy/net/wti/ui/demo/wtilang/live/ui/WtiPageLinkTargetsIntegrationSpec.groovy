package net.wti.ui.demo.wtilang.live.ui

import com.badlogic.gdx.Application
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Graphics
import com.badlogic.gdx.Input
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.Batch
import com.badlogic.gdx.graphics.g2d.BitmapFont
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.scenes.scene2d.Actor
import com.badlogic.gdx.scenes.scene2d.Group
import com.badlogic.gdx.scenes.scene2d.InputEvent
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox.SelectBoxStyle
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.editor.FileWtiDocumentStore
import net.wti.ui.demo.wtilang.live.model.WtiCitationProvider
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement
import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.file.Path

import static net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant.SEPARATE_LARGE
import static net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion.Kind.DOCUMENT
import static net.wti.ui.demo.wtilang.live.ui.WtiBoardManifestStore.MANIFEST_DOC_ID
import static java.nio.charset.StandardCharsets.UTF_8

class WtiPageLinkTargetsIntegrationSpec extends Specification {
    @TempDir Path directory
    private final Application oldApp = Gdx.app
    private final Graphics oldGraphics = Gdx.graphics
    private final Input oldInput = Gdx.input
    private final GL20 oldGl = Gdx.gl
    private Stage stage
    private FileWtiDocumentStore files
    private WtiEditorWorkspaceHost workspace
    private WtiLinkTargetProvider delegate
    private ScrollPane pane
    private final List<Runnable> posted = []

    void setup() {
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
            postRunnable(_) >> { Runnable task -> posted.add(task) }
        }
        Gdx.graphics = Stub(Graphics) {
            getWidth() >> 1280
            getHeight() >> 820
            getDensity() >> 1f
            getBackBufferScale() >> 1f
        }
        Gdx.input = Stub(Input)
        Gdx.gl = Stub(GL20)
        def viewport = new ScreenViewport() {
            @Override
            void update(int width, int height, boolean centerCamera) {
                setWorldSize(width, height)
                setScreenBounds(0, 0, width, height)
            }
        }
        stage = new Stage(viewport, Stub(Batch))
        stage.viewport.update(1280, 820, true)
        files = new FileWtiDocumentStore(directory)
    }

    void cleanup() {
        stage?.dispose()
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
        Gdx.input = oldInput
        Gdx.gl = oldGl
    }

    def "picker sorts existing sibling pages by display title and stable ID without sorting the board or other results"() {
        given:
        files.save(MANIFEST_DOC_ID, 'fixture', (
                '# wti-board-manifest v1\norigin\tfalse\tWrite here\n' +
                'z-page\tfalse\tZebra\nb-page\tfalse\tApricot\na-page\ttrue\tApricot\n').getBytes(UTF_8))
        files.save('origin', 'fixture', '[go]'.getBytes(UTF_8))
        files.save('z-page', 'fixture', '[z-topic]->{first text}'.getBytes(UTF_8))
        files.save('b-page', 'fixture', '[b-topic]->{second text}'.getBytes(UTF_8))
        files.save('a-page', 'fixture', '[a-topic]->{third text}'.getBytes(UTF_8))
        def variant = WtiLinkSuggestion.forEmbedVariant(SEPARATE_LARGE, 'go')
        def catalog = WtiLinkSuggestion.forDocument('doc:catalog', 'Catalog', 'catalog', null)
        def external = WtiLinkSuggestion.forExternalUrl('https://example.com')
        def base = { long rev, String label, String query, String source, WtiLinkTargetProvider.Callback reply ->
            reply.onResults(rev, [external, variant, catalog])
        } as WtiLinkTargetProvider
        mountBoard(base)
        workspace.setActiveView(workspace.views[0])

        when:
        def all = query('')

        then:
        all.first().is(variant)
        all.takeRight(2) == [external, catalog]
        all.findAll { it.kind == DOCUMENT }*.targetText == ['a-page', 'b-page', 'z-page', 'catalog']
        all.findAll { it.kind == DOCUMENT }.take(2)*.displayTitle == ['Panel: Apricot', 'Panel: Apricot']
        all.findAll { it.kind == DOCUMENT }.take(2)*.subtitle == ['a-page', 'b-page']
        all.findAll { it.id.startsWith('anchor:') }*.targetText == ['z-page#z-topic', 'b-page#b-topic', 'a-page#a-topic']
        query(' APRICOT ').findAll { it.id.startsWith('panel:') }*.targetText == ['a-page', 'b-page']
        query('Z-PAGE').findAll { it.id.startsWith('panel:') }*.targetText == ['z-page']
        workspace.views*.session*.documentId == ['origin', 'z-page', 'b-page', 'a-page']
        new WtiBoardManifestStore(files).loadManifest()*.docId == ['origin', 'z-page', 'b-page', 'a-page']
    }

    def "a page row click belongs to the filter that rendered it even when another page takes its slot"() {
        given:
        files.save(MANIFEST_DOC_ID, 'fixture', (
                '# wti-board-manifest v1\norigin\tfalse\tNotes\n' +
                'guide\tfalse\tGuide\nindex\tfalse\tIndex\n').getBytes(UTF_8))
        files.save('origin', 'fixture', '[go] now'.getBytes(UTF_8))
        files.save('guide', 'fixture', 'Guide text'.getBytes(UTF_8))
        files.save('index', 'fixture', 'Index text'.getBytes(UTF_8))
        mountBoard(null)
        def view = workspace.views.first()
        workspace.setActiveView(view)
        def session = view.session
        session.setCaret(2, false)
        assert session.engageLinkPopover(false)
        def filter = { String query ->
            session.updatePopoverQuery(query)
            view.linkPopup.updateIntent(session.snapshot.linkIntent, new WtiFlowTextBlock.StageAnchor(20, 300, 20))
            def list = view.linkPopup.children.find { it instanceof ScrollPane }.actor
            def row = list.children.first()
            assert hasLabel(row, 'Panel: ' + query)
            row.listeners.find { it instanceof ClickListener }
        }
        def oldClick = filter('Guide')
        def currentClick = filter('Index')

        when:
        oldClick.clicked(new InputEvent(), 0f, 0f)

        then:
        session.source == '[go] now'
        !session.snapshot.canUndo()
        session.popoverEngaged

        when:
        currentClick.clicked(new InputEvent(), 0f, 0f)

        then:
        session.source == '[go](index) now'
        session.undo()
        session.source == '[go] now'
        !session.snapshot.canUndo()
    }

    def "New Page creates a canonical target and title changes in reopened metadata cannot retarget the saved link"() {
        given:
        files.save(MANIFEST_DOC_ID, 'fixture',
                '# wti-board-manifest v1\norigin\tfalse\tWrite here\n'.getBytes(UTF_8))
        files.save('origin', 'fixture', '[go]'.getBytes(UTF_8))
        def board = mountBoard(null)
        def add = findButton(board, '+ New Page')
        assert add != null
        String pageTitle = 'Field Guide'
        String pageBody = 'Target body.\n'

        when:
        add.listeners.findAll { it instanceof ClickListener }.last().clicked(new InputEvent(target: add, listenerActor: add), 0f, 0f)
        assert board.isNewPageBarVisible()
        assert stage.keyboardFocus.is(board.newPageTitleField)
        board.newPageTitleField.setText(pageTitle)
        assert stage.keyDown(Input.Keys.ENTER)
        drainPosted()
        assert !board.isNewPageBarVisible()
        assert board.panelCount == 2
        String pageId = board.selectedPageId
        def addedPage = board.findPanelById(pageId)
        assert addedPage != null
        addedPage.session.pasteRaw(pageBody)
        def original = workspace.views.find { it.session.documentId == 'origin' }
        workspace.setActiveView(original)
        original.session.setCaret(2, false)
        assert original.session.engageLinkPopover(false)
        def target = original.session.snapshot.linkIntent.suggestions.find { it.id == 'panel:' + pageId }
        assert target != null
        original.session.applyLinkSuggestion(target)
        assert !board.saveAllPanels().hasFailures()
        byte[] boardBytes = files.load(MANIFEST_DOC_ID)
        byte[] createdBytes = files.load(pageId)
        String metadata = new String(boardBytes, UTF_8)
        String expectedLink = '[go](' + pageId + ')'
        def rows = metadata.readLines().findAll { it && !it.startsWith('#') }
                .collect { it.split('\t', -1) as List }

        then:
        pageId == 'page-field-guide'
        addedPage.panelTitle == pageTitle
        target.binding.idValue == pageId
        target.displayTitle == 'Panel: ' + pageTitle
        files.load('origin') == expectedLink.getBytes(UTF_8)
        rows == [['origin', 'false', 'Write here'], [pageId, 'false', pageTitle]]
        createdBytes == pageBody.getBytes(UTF_8)

        when: 'a fresh board and file-store instance load the same v1 metadata with only the title revised'
        String originalRow = pageId + '\tfalse\t' + pageTitle + '\n'
        String renamedRow = pageId + '\tfalse\tRenamed\n'
        files.save(MANIFEST_DOC_ID, 'retitle fixture',
                metadata.replace(originalRow, renamedRow).getBytes(UTF_8))
        files = new FileWtiDocumentStore(directory)
        mountBoard(null)
        workspace.setActiveView(workspace.views[0])
        def reopened = query('Renamed').find { it.id == 'panel:' + pageId }

        then:
        reopened != null
        reopened.binding.idValue == target.binding.idValue
        workspace.views*.session*.documentId == ['origin', pageId]
        workspace.views.last().panelTitle == 'Renamed'
        workspace.views.first().session.source == expectedLink
        files.load('origin') == expectedLink.getBytes(UTF_8)
        workspace.views.last().session.source.getBytes(UTF_8) == createdBytes
        files.load(pageId) == createdBytes
    }

    def "Menu then Enter opens the exact mounted page without replacing drafts or stealing focus back"() {
        given:
        files.save(MANIFEST_DOC_ID, 'fixture', (
                '# wti-board-manifest v1\norigin\tfalse\tWrite here\n' +
                'b-page\tfalse\tApricot\na-page\tfalse\tApricot\n').getBytes(UTF_8))
        files.save('origin', 'fixture', '[go](a-page) original'.getBytes(UTF_8))
        files.save('b-page', 'fixture', 'Wrong duplicate.'.getBytes(UTF_8))
        files.save('a-page', 'fixture', ('Target body.\n' * 24).getBytes(UTF_8))
        mountBoard(null, true)
        def origin = workspace.views[0]
        def duplicate = workspace.views[1]
        def target = workspace.views[2]
        origin.session.setCaret(0, false)
        origin.session.pasteRaw('Unpublished ')
        origin.session.setCaret(origin.session.source.indexOf('go') + 1, false)
        target.session.setCaret(0, false)
        target.session.pasteRaw('Unpublished ')
        target.session.setCaret(3, false)
        origin.openFindBar(false)
        origin.focusCaretBlock()
        drainPosted()
        pane.setScrollY(0f)
        pane.updateVisualScroll()
        def sourceBefore = origin.session.snapshot
        def targetBefore = target.session.snapshot

        when:
        boolean menuHandled = stage.keyDown(Input.Keys.MENU)
        boolean offeredOpen = hasLabel(origin.contextMenu, 'Open page')
        boolean openHandled = stage.keyDown(Input.Keys.ENTER)
        drainPosted()
        def focus = stage.keyboardFocus

        then:
        menuHandled && openHandled && offeredOpen
        workspace.activeView.is(target)
        focus.isDescendantOf(target)
        pane.getScrollY() > 0f
        origin.session.source == sourceBefore.source
        origin.session.snapshot.caretOffset == sourceBefore.caretOffset
        origin.session.snapshot.dirty
        target.session.source == targetBefore.source
        target.session.snapshot.caretOffset == targetBefore.caretOffset
        target.session.snapshot.dirty

        when:
        stage.keyTyped('!' as char)

        then:
        origin.session.source == sourceBefore.source
        duplicate.session.source == 'Wrong duplicate.'
        target.session.source == targetBefore.source.take(3) + '!' + targetBefore.source.drop(3)
        new String(files.load('origin'), UTF_8) == '[go](a-page) original'
        new String(files.load('a-page'), UTF_8) == 'Target body.\n' * 24
    }

    def "Jump to Cited Source selects only the proven occurrence on the target panel (#proof)"() {
        given:
        String raw = "  same\r\n😀 same"
        String digest = WtiCitationStatement.shortSha256Hex(raw)
        String pin = proof == 'changed' ? '0123456789ab' : digest
        String link = "cite:panel:note@${pin}#c9-13"
        String citation = "@alex: [Note](${link}) \"same\""
        files.save(MANIFEST_DOC_ID, 'fixture',
                '# wti-board-manifest v1\norigin\tfalse\tReview\nnote\tfalse\tNote\n'.getBytes(UTF_8))
        files.save('origin', 'fixture', citation.getBytes(UTF_8))
        files.save('note', 'fixture', raw.getBytes(UTF_8))
        mountBoard(null)
        def origin = workspace.views.first()
        def target = workspace.views.last().session
        def statement = new WtiCitationStatement('panel:note', 'alex', 'Alex', 'Note',
                'cite:panel:note', raw.substring(2), 'note', '', proof == 'missing' ? '' : digest,
                2, 'live-card-label')
        origin.session.citationProvider = Stub(WtiCitationProvider) {
            resolveByTarget(link) >> statement
        }
        target.selectRange(2, 6)
        origin.session.setCaret(3, false)
        origin.focusCaretBlock()
        drainPosted()

        when:
        assert stage.keyDown(Input.Keys.MENU)
        assert hasLabel(origin.contextMenu, 'Jump to Cited Source ↗')
        assert stage.keyDown(Input.Keys.DOWN)
        assert stage.keyDown(Input.Keys.ENTER)
        drainPosted()

        then:
        [target.snapshot.selectionStart, target.snapshot.selectionEnd] == expected
        origin.session.source == citation
        target.source == raw

        where:
        proof      | expected
        'missing'  | [2, 6]
        'changed'  | [2, 6]
        'matching' | [11, 15]
    }

    def "non-page or non-exact targets never offer local page activation (#link)"() {
        given:
        files.save(MANIFEST_DOC_ID, 'fixture',
                '# wti-board-manifest v1\norigin\tfalse\tWrite here\na-page\tfalse\tApricot\n'.getBytes(UTF_8))
        files.save('origin', 'fixture', ('[go](' + link + ')').getBytes(UTF_8))
        files.save('a-page', 'fixture', 'Target remains.'.getBytes(UTF_8))
        mountBoard(null)
        def origin = workspace.views.first()
        def target = workspace.views.last()
        origin.session.setCaret(2, false)
        origin.focusCaretBlock()

        when:
        boolean handled = stage.keyDown(Input.Keys.MENU)

        then:
        handled
        !hasLabel(origin.contextMenu, 'Open page')
        workspace.activeView.is(origin)
        target.session.source == 'Target remains.'

        where:
        link << ['missing', 'origin', 'A-page', 'a%2Dpage', 'Apricot', '../a-page', 'a-page#top', 'https://example.com/a-page']
    }

    private static boolean hasLabel(Actor root, String text) {
        if (root instanceof Label && root.text.toString() == text) {
            return true
        }
        root instanceof Group && root.children.any { hasLabel(it, text) }
    }

    private void drainPosted() {
        while (!posted.isEmpty()) {
            posted.remove(0).run()
        }
    }

    private WtiMultiPanelBoardView mountBoard(WtiLinkTargetProvider base, boolean scroll = false) {
        stage.clear()
        workspace = new WtiEditorWorkspaceHost(theme())
        delegate = base
        def board = new WtiMultiPanelBoardView(workspace, base, files, null)
        if (scroll) {
            pane = new ScrollPane(board)
            pane.setScrollingDisabled(true, false)
            pane.setSize(960f, 300f)
            board.setEnclosingScrollPane(pane)
            stage.addActor(pane)
            pane.validate()
        } else {
            stage.addActor(board)
        }
        board
    }

    private List<WtiLinkSuggestion> query(String filter) {
        def collected = []
        new WtiCrossPanelLinkTargetProvider(delegate, workspace).query(
                17L, 'go', filter, '', { long rev, List suggestions ->
            assert rev == 17L
            collected.addAll(suggestions)
        } as WtiLinkTargetProvider.Callback)
        collected
    }

    private static TextButton findButton(Actor root, String text) {
        if (root instanceof TextButton && root.text.toString() == text) {
            return root
        }
        if (root instanceof Group) {
            for (Actor child : root.children) {
                def button = findButton(child, text)
                if (button != null) {
                    return button
                }
            }
        }
        null
    }

    private static WtiDemoShellTheme theme() {
        def data = new BitmapFont.BitmapFontData(capHeight: 16f, lineHeight: 20f, down: -20f, spaceXadvance: 8f)
        def font = new BitmapFont(data, new TextureRegion(), false)
        (32..126).each { int code ->
            data.setGlyph(code, new BitmapFont.Glyph(id: code, xadvance: 8, width: 8, height: 16))
        }
        // The citation fixture needs a supplementary glyph when the board measures its text.
        int emoji = '😀'.codePointAt(0)
        data.setGlyph(emoji, new BitmapFont.Glyph(id: emoji, xadvance: 16, width: 16, height: 16))
        data.missingGlyph = data.getGlyph('?' as char)
        def label = new LabelStyle(font, Color.WHITE)
        def bg = new BaseDrawable()
        def button = new TextButtonStyle(bg, bg, null, font)
        button.fontColor = Color.WHITE
        new WtiDemoShellTheme(label, label, label, label, label, label, label, label, label,
                new SelectBoxStyle(), new ScrollPaneStyle(), button, bg, bg, bg, bg, bg,
                new WtiDocStyle(label), [])
    }
}
