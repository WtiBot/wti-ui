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
import com.badlogic.gdx.scenes.scene2d.Stage
import com.badlogic.gdx.scenes.scene2d.ui.Label
import com.badlogic.gdx.scenes.scene2d.ui.List as GdxList
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox
import com.badlogic.gdx.scenes.scene2d.ui.TextButton
import com.badlogic.gdx.scenes.scene2d.ui.TextField
import com.badlogic.gdx.scenes.scene2d.utils.BaseDrawable
import com.badlogic.gdx.utils.viewport.ScreenViewport
import net.wti.ui.components.wti.view.WtiDocStyle
import net.wti.ui.demo.wtilang.editor.FileWtiDocumentStore
import net.wti.ui.demo.wtilang.editor.InMemoryWtiDocumentStore
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore
import net.wti.ui.demo.wtilang.live.model.InMemoryWtiLinkTargetProvider
import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme
import spock.lang.Specification
import spock.lang.TempDir
import spock.lang.Unroll

import java.nio.charset.StandardCharsets
import java.nio.file.Path
import java.util.Arrays
import java.util.Collections

import static net.wti.ui.demo.wtilang.live.ui.WtiBoardManifestStore.MANIFEST_DOC_ID

/// Integration specification verifying real multi-panel page creation, locked-card protection,
/// inline rename, sorted cross-panel link target discovery, visible selection preservation,
/// and link/backlink navigation across save and reopen through {@link FileWtiDocumentStore}.
class WtiMultiPanelNewPageSpec extends Specification {

    @TempDir
    Path tempDir

    private final Application oldApp = Gdx.app
    private final Graphics oldGraphics = Gdx.graphics
    private final Input oldInput = Gdx.input
    private final GL20 oldGl = Gdx.gl

    private WtiDemoShellTheme theme
    private Stage stage
    private Stage reopenedStage

    void setup() {
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
            postRunnable(_ as Runnable) >> { Runnable r -> r.run() }
        }
        Gdx.graphics = Stub(Graphics) {
            getWidth() >> 1280
            getHeight() >> 820
            getDensity() >> 1.0f
            getBackBufferScale() >> 1.0f
        }
        Gdx.input = Stub(Input) {
            isKeyPressed(_ as Integer) >> false
        }
        Gdx.gl = Stub(GL20)
        theme = headlessTheme()
        stage = newHeadlessStage()
    }

    void cleanup() {
        reopenedStage?.dispose()
        stage?.dispose()
        Gdx.app = oldApp
        Gdx.graphics = oldGraphics
        Gdx.input = oldInput
        Gdx.gl = oldGl
    }

    def "new editable page persists safely, preserves dirty/locked siblings, sorts as link target, and keeps selection and links across rename, save, and reopen"() {
        given: "an initialized board with a dirty editable neighbor, a locked card, and a colliding store file"
        def store = new FileWtiDocumentStore(tempDir)
        def host = new WtiEditorWorkspaceHost(theme)
        def board = new WtiMultiPanelBoardView(
                host,
                new InMemoryWtiLinkTargetProvider(Collections.emptyList()),
                store,
                null)
        mountBoard(board, stage)
        assert !board.saveAllPanels().hasFailures()

        def checklist = board.findPanelById('board-checklist')
        byte[] checklistDiskBefore = store.load('board-checklist')
        checklist.session.setCaret(0, false)
        checklist.session.pasteRaw('Unsaved neighbor draft\n')
        assert checklist.session.snapshot.dirty

        def lockedCard = board.findPanelById('board-alice-comment')
        byte[] lockedDiskBefore = store.load('board-alice-comment')
        String lockedTitleBefore = lockedCard.panelTitle
        assert lockedCard.session.readOnly

        byte[] collidingBytes = 'Preexisting unrelated file\n'.getBytes(StandardCharsets.UTF_8)
        store.save('page-zeta-plan', 'preexisting', collidingBytes)

        when: "opening the New Page bar, rejecting a blank title, and creating 'Zeta Plan'"
        board.openNewPageBar()
        assert board.isNewPageBarVisible()
        assert stage.keyboardFocus.is(board.newPageTitleField)

        board.newPageTitleField.setText('   ')
        stage.keyDown(Input.Keys.ENTER)
        assert board.panelCount == 4
        assert board.isNewPageBarVisible()

        board.newPageTitleField.setText('Zeta Plan')
        stage.keyDown(Input.Keys.ENTER)

        def newPage = board.findPanelById('page-zeta-plan-2')
        def newPageFrame = board.findFrameById('page-zeta-plan-2')

        then: "the new editable page has a collision-safe canonical ID, is selected, and never flushes dirty or locked siblings"
        !board.isNewPageBarVisible()
        board.panelCount == 5
        newPage != null
        newPageFrame != null
        newPage.panelTitle == 'Zeta Plan'
        newPageFrame.title == 'Zeta Plan'
        !newPage.session.readOnly
        newPage.session.source == ''
        !newPage.session.snapshot.dirty
        host.activeView.is(newPage)
        board.selectedPageId == 'page-zeta-plan-2'
        newPageFrame.focused
        stage.keyboardFocus instanceof WtiFlowTextBlock
        store.exists('page-zeta-plan-2')
        Arrays.equals(store.load('page-zeta-plan'), collidingBytes)
        checklist.session.snapshot.dirty
        Arrays.equals(store.load('board-checklist'), checklistDiskBefore)
        lockedCard.session.readOnly
        Arrays.equals(store.load('board-alice-comment'), lockedDiskBefore)

        when: "authoring a backlink in the new page and linking to the new page from Quest Overview via sorted suggestions"
        String newPageBody = "Back to [Overview](board-quest-overview) café\r\n"
        newPage.session.pasteRaw(newPageBody)
        openPageLinkAt(newPage, '[Overview](board-quest-overview)', stage)

        def overview = board.findPanelById('board-quest-overview')
        assert host.activeView.is(overview)

        overview.session.setCaret(overview.session.source.length(), false)
        overview.session.pasteRaw('\nSee [Plan]')
        overview.session.setCaret(overview.session.source.indexOf('[Plan]') + 2, false)
        assert overview.session.engageLinkPopover(false)
        def initialPageTargets = siblingPageSuggestions(overview)
        def zetaSuggestion = initialPageTargets.find { it.targetText == 'page-zeta-plan-2' }
        assert zetaSuggestion != null
        overview.session.applyLinkSuggestion(zetaSuggestion)
        openPageLinkAt(overview, '[Plan](page-zeta-plan-2)', stage)

        then: "sorted sibling discovery includes the new page by canonical ID and forward/backlink navigation works"
        initialPageTargets*.displayTitle == [
                'Panel: @alice Comment (Read-only)',
                'Panel: Inline Aside Checklist',
                'Panel: Scratch Pad',
                'Panel: Zeta Plan'
        ]
        zetaSuggestion.binding.idValue == 'page-zeta-plan-2'
        overview.session.source.contains('[Plan](page-zeta-plan-2)')
        host.activeView.is(newPage)
        newPageFrame.focused

        when: "attempting to rename the locked card and renaming the new page inline to 'Alpha Plan'"
        def lockedFrame = board.findFrameById('board-alice-comment')
        lockedFrame.beginInlineRename()
        boolean lockedRenameResult = board.renamePanel('board-alice-comment', 'Mutated Title')

        newPageFrame.beginInlineRename()
        assert newPageFrame.renaming
        assert stage.keyboardFocus.is(newPageFrame.renameField)
        newPageFrame.renameField.setText('Alpha Plan')
        stage.keyDown(Input.Keys.ENTER)

        then: "locked card is untouched while renamed page keeps its canonical ID, visible selection, and leaves drafts unflushed"
        !lockedRenameResult
        !lockedFrame.renaming
        lockedFrame.renameButton.disabled
        lockedCard.panelTitle == lockedTitleBefore
        lockedFrame.title == lockedTitleBefore
        lockedCard.session.readOnly
        Arrays.equals(store.load('board-alice-comment'), lockedDiskBefore)

        !newPageFrame.renaming
        newPage.session.documentId == 'page-zeta-plan-2'
        newPage.panelTitle == 'Alpha Plan'
        newPageFrame.title == 'Alpha Plan'
        host.activeView.is(newPage)
        board.selectedPageId == 'page-zeta-plan-2'
        newPageFrame.focused
        newPage.session.snapshot.dirty
        checklist.session.snapshot.dirty
        Arrays.equals(store.load('board-checklist'), checklistDiskBefore)
        new String(store.load(MANIFEST_DOC_ID), StandardCharsets.UTF_8).contains('page-zeta-plan-2\tfalse\tAlpha Plan')

        when: "saving all edits and reopening a fresh board on a fresh stage backed by the same FileWtiDocumentStore"
        def saveSummary = board.saveAllPanels()
        assert !saveSummary.hasFailures()

        reopenedStage = newHeadlessStage()
        def reopenedStore = new FileWtiDocumentStore(tempDir)
        def reopenedHost = new WtiEditorWorkspaceHost(theme)
        def reopenedBoard = new WtiMultiPanelBoardView(
                reopenedHost,
                new InMemoryWtiLinkTargetProvider(Collections.emptyList()),
                reopenedStore,
                null)
        mountBoard(reopenedBoard, reopenedStage)

        def reopenedPage = reopenedBoard.findPanelById('page-zeta-plan-2')
        def reopenedPageFrame = reopenedBoard.findFrameById('page-zeta-plan-2')
        def reopenedOverview = reopenedBoard.findPanelById('board-quest-overview')
        def reopenedLocked = reopenedBoard.findPanelById('board-alice-comment')

        then: "reopen restores exact bytes, renamed title, locked state, and visible page selection"
        reopenedBoard.panelCount == 5
        reopenedPage != null
        reopenedPage.panelTitle == 'Alpha Plan'
        reopenedPageFrame.title == 'Alpha Plan'
        reopenedPage.session.source == newPageBody
        !reopenedPage.session.readOnly
        reopenedHost.activeView.is(reopenedPage)
        reopenedBoard.selectedPageId == 'page-zeta-plan-2'
        reopenedPageFrame.focused
        reopenedLocked.session.readOnly
        Arrays.equals(reopenedStore.load('board-alice-comment'), lockedDiskBefore)
        Arrays.equals(reopenedStore.load('page-zeta-plan'), collidingBytes)

        when: "navigating backlink from the reopened page, checking re-sorted targets, and navigating forward link back"
        openPageLinkAt(reopenedPage, '[Overview](board-quest-overview)', reopenedStage)
        assert reopenedHost.activeView.is(reopenedOverview)

        int linkPos = reopenedOverview.session.source.indexOf('[Plan](page-zeta-plan-2)')
        reopenedOverview.session.setCaret(linkPos + 2, false)
        assert reopenedOverview.session.engageLinkPopover(false)
        reopenedOverview.session.updatePopoverQuery('')
        def reopenedTargets = siblingPageSuggestions(reopenedOverview)
        reopenedOverview.session.dismissLinkPopover()

        openPageLinkAt(reopenedOverview, '[Plan](page-zeta-plan-2)', reopenedStage)

        then: "re-sorted link targets reflect 'Alpha Plan' with canonical ID 'page-zeta-plan-2' and both links resolve"
        reopenedTargets*.displayTitle == [
                'Panel: @alice Comment (Read-only)',
                'Panel: Alpha Plan',
                'Panel: Inline Aside Checklist',
                'Panel: Scratch Pad'
        ]
        reopenedTargets.find { it.displayTitle == 'Panel: Alpha Plan' }.targetText == 'page-zeta-plan-2'
        reopenedHost.activeView.is(reopenedPage)
        reopenedPageFrame.focused
    }

    @Unroll
    def "malformed but readable manifest (#fixture) fails closed without adopting entries or writing on Add"() {
        given: "a corrupt-but-readable manifest and genuine saved bytes under a demo ID"
        byte[] originalBytes = Arrays.copyOf(corruptBytes, corruptBytes.length)
        byte[] realCard = 'Private saved scratch\n'.getBytes(StandardCharsets.UTF_8)
        def backing = new InMemoryWtiDocumentStore()
        backing.save(MANIFEST_DOC_ID, 'corrupt', originalBytes)
        backing.save('board-scratch', 'existing', realCard)
        List<String> reads = []
        int saveCalls = 0
        WtiDocumentStore store = [
                exists: { String id -> backing.exists(id) },
                load  : { String id ->
                    reads.add(id)
                    backing.load(id)
                },
                save  : { String id, String revision, byte[] bytes ->
                    saveCalls++
                    backing.save(id, revision, bytes)
                }
        ] as WtiDocumentStore
        def host = new WtiEditorWorkspaceHost(theme)
        def board = new WtiMultiPanelBoardView(
                host,
                new InMemoryWtiLinkTargetProvider(Collections.emptyList()),
                store,
                null)
        mountBoard(board, stage)

        when: "attempting to add a new page directly"
        def created = board.createNewPage('Blocked Page')

        then: "only the manifest is read; neither parsed nor fallback cards are exposed"
        created == null
        reads == [MANIFEST_DOC_ID]
        saveCalls == 0
        Arrays.equals(backing.load(MANIFEST_DOC_ID), originalBytes)
        Arrays.equals(backing.load('board-scratch'), realCard)
        !backing.exists('page-blocked-page')
        !board.isNewPageBarVisible()
        board.panelCount == 0
        board.findPanelById('page-blocked-page') == null
        board.findPanelById('custom-card') == null
        board.findPanelById('board-scratch') == null
        board.selectedPageId == ''
        host.activeView == null
        host.views.empty

        when: "attempting to add a new page via the New Page prompt bar"
        board.openNewPageBar()
        board.newPageTitleField.setText('Blocked Page Two')
        stage.keyDown(Input.Keys.ENTER)

        then: "prompt submission also performs no write or board mutation and preserves original bytes"
        saveCalls == 0
        Arrays.equals(backing.load(MANIFEST_DOC_ID), originalBytes)
        Arrays.equals(backing.load('board-scratch'), realCard)
        !backing.exists('page-blocked-page-two')
        board.isNewPageBarVisible()
        board.panelCount == 0
        board.findPanelById('page-blocked-page-two') == null
        board.selectedPageId == ''
        host.activeView == null
        host.views.empty

        when: "explicitly attempting Save All"
        def saveAll = board.saveAllPanels()

        then: "recovery is reported without consulting, changing, or unlocking the real card"
        saveAll.firstFailureStatus == WtiSaveReceipt.Status.CONFLICT
        saveAll.toSummaryLine().contains('Restore and reopen.')
        reads == [MANIFEST_DOC_ID]
        saveCalls == 0
        Arrays.equals(backing.load(MANIFEST_DOC_ID), originalBytes)
        Arrays.equals(backing.load('board-scratch'), realCard)

        where:
        fixture                   | corruptBytes
        'malformed UTF-8'         | malformedUtf8ManifestBytes()
        'duplicate canonical IDs' | "# wti-board-manifest v1\n# active=custom-card\ncustom-card\tfalse\tCustom\nboard-scratch\ttrue\tScratch\nboard-scratch\tfalse\tScratch Copy\n".getBytes(StandardCharsets.UTF_8)
        'invalid lock token'      | "# wti-board-manifest v1\n# active=custom-card\ncustom-card\tfalse\tCustom\nboard-scratch\tlocked\tScratch\n".getBytes(StandardCharsets.UTF_8)
        'missing row columns'     | "# wti-board-manifest v1\n# active=custom-card\ncustom-card\tfalse\tCustom\nboard-scratch\ttrue\tScratch\ncorrupt-row\n".getBytes(StandardCharsets.UTF_8)
        'extra tab column'        | "# wti-board-manifest v1\n# active=custom-card\ncustom-card\tfalse\tCustom\nboard-scratch\ttrue\tScratch\textra\n".getBytes(StandardCharsets.UTF_8)
        'whitespace-padded ID'    | "# wti-board-manifest v1\n# active=custom-card\ncustom-card\tfalse\tCustom\n board-scratch \ttrue\tScratch\n".getBytes(StandardCharsets.UTF_8)
        'unknown header/comment'  | "# wti-board-manifest v2\n# active=custom-card\ncustom-card\tfalse\tCustom\nboard-scratch\ttrue\tScratch\n".getBytes(StandardCharsets.UTF_8)
        'orphaned active header'  | "# wti-board-manifest v1\n# active=missing-page\ncustom-card\tfalse\tCustom\nboard-scratch\ttrue\tScratch\n".getBytes(StandardCharsets.UTF_8)
        'empty manifest'          | "".getBytes(StandardCharsets.UTF_8)
    }

    def "direct card Save and Save All refuse existing bytes without trusted manifest locks"() {
        given:
        def backing = new InMemoryWtiDocumentStore()
        byte[] originalManifest = ("# wti-board-manifest v1\nboard-scratch\ttrue\tSaved Scratch\n"
                + "torn-row\n").getBytes(StandardCharsets.UTF_8)
        byte[] originalCard = 'Existing scratch\n'.getBytes(StandardCharsets.UTF_8)
        backing.save(MANIFEST_DOC_ID, 'corrupt', originalManifest)
        backing.save('board-scratch', 'existing', originalCard)
        List<String> writes = []
        WtiDocumentStore store = [
                exists: { String id -> backing.exists(id) },
                load  : { String id -> backing.load(id) },
                save  : { String id, String revision, byte[] bytes ->
                    writes.add(id)
                    backing.save(id, revision, bytes)
                }
        ] as WtiDocumentStore
        def manifest = new WtiBoardManifestStore(store)
        assert manifest.loadManifest().empty
        def session = new WtiLiveEditorSession(null)
        def card = manifest.openCard('board-scratch', 'Fallback Scratch', session)
        assert Arrays.equals(card.diskBytes, originalCard)
        session.loadDocument('board-scratch', 'Existing scratch\n', card.diskBytes)
        session.pasteRaw('Local edit ')
        assert session.snapshot.dirty

        when:
        def direct = session.save(card)
        def all = manifest.persist(true)

        then:
        direct.status == WtiSaveReceipt.Status.CONFLICT
        direct.message.contains('Restore and reopen.')
        all.firstFailureStatus == WtiSaveReceipt.Status.CONFLICT
        all.savedCount == 0
        session.snapshot.dirty
        writes.empty
        Arrays.equals(backing.load(MANIFEST_DOC_ID), originalManifest)
        Arrays.equals(backing.load('board-scratch'), originalCard)
    }

    @Unroll
    def "valid legacy manifest (#fixture) loads cleanly, preserves lock state, and allows adding a new page"() {
        given: "an in-memory store with a valid legacy manifest and saved card bytes"
        def store = new InMemoryWtiDocumentStore()
        store.save(MANIFEST_DOC_ID, 'legacy', manifestText.getBytes(StandardCharsets.UTF_8))
        store.save('legacy-notes', 'v1', 'Existing notes\n'.getBytes(StandardCharsets.UTF_8))
        store.save('legacy-locked', 'v1', 'Locked log\n'.getBytes(StandardCharsets.UTF_8))
        def host = new WtiEditorWorkspaceHost(theme)
        def board = new WtiMultiPanelBoardView(
                host,
                new InMemoryWtiLinkTargetProvider(Collections.emptyList()),
                store,
                null)
        mountBoard(board, stage)

        when: "adding a new editable page on top of the loaded legacy board"
        def created = board.createNewPage('Follow Up')

        then: "legacy cards, lock states, and new page persist cleanly"
        created != null
        board.panelCount == 3
        board.findPanelById('legacy-notes').panelTitle == 'Legacy Notes'
        !board.findPanelById('legacy-notes').session.readOnly
        board.findPanelById('legacy-locked').panelTitle == 'Legacy Locked'
        board.findPanelById('legacy-locked').session.readOnly
        board.findPanelById('page-follow-up').is(created)
        store.exists('page-follow-up')
        new String(store.load(MANIFEST_DOC_ID), StandardCharsets.UTF_8).contains('# active=page-follow-up\n')
        new String(store.load(MANIFEST_DOC_ID), StandardCharsets.UTF_8).contains('legacy-locked\ttrue\tLegacy Locked\n')

        where:
        fixture             | manifestText
        'v1 without active' | "# wti-board-manifest v1\nlegacy-notes\tfalse\tLegacy Notes\nlegacy-locked\ttrue\tLegacy Locked\n"
        'headerless rows'   | "legacy-notes\tfalse\tLegacy Notes\nlegacy-locked\ttrue\tLegacy Locked\n"
    }

    def "legacy and new titles with interior Unicode that does not delimit a v1 row round-trip"() {
        given:
        def store = new FileWtiDocumentStore(tempDir.resolve('unicode-titles'))
        String legacyTitle = 'Legacy\u0085Notes'
        String newTitle = 'New\u0085Page'
        String renamedTitle = 'Final\u0085Page'
        store.save(MANIFEST_DOC_ID, 'legacy', ("# wti-board-manifest v1\nlegacy\ttrue\t"
                + legacyTitle + "\n").getBytes(StandardCharsets.UTF_8))
        store.save('legacy', 'legacy', 'Original note\n'.getBytes(StandardCharsets.UTF_8))
        def host = new WtiEditorWorkspaceHost(theme)
        def board = new WtiMultiPanelBoardView(
                host, new InMemoryWtiLinkTargetProvider(Collections.emptyList()), store, null)
        mountBoard(board, stage)
        assert board.findPanelById('legacy').panelTitle == legacyTitle
        assert board.findPanelById('legacy').session.readOnly

        when: "saving a new title, then renaming without changing its ID"
        def created = board.createNewPage(newTitle)
        assert created != null
        String id = created.session.documentId
        def beforeRename = new WtiBoardManifestStore(store).loadManifest()
        def renamed = board.renamePanel(id, renamedTitle)
        def afterRename = new WtiBoardManifestStore(store).loadManifest()

        then:
        beforeRename*.title == [legacyTitle, newTitle]
        renamed
        afterRename*.docId == ['legacy', id]
        afterRename*.title == [legacyTitle, renamedTitle]
        afterRename*.readOnly == [true, false]
        new String(store.load('legacy'), StandardCharsets.UTF_8) == 'Original note\n'
    }

    private static byte[] malformedUtf8ManifestBytes() {
        byte[] validPrefix = (
                "# wti-board-manifest v1\n"
                        + "# active=custom-card\n"
                        + "custom-card\tfalse\tCustom\n"
                        + "board-scratch\ttrue\tScratch Pad\n"
                        + "other-card\tfalse\tBad "
        ).getBytes(StandardCharsets.UTF_8)
        byte[] invalidTail = [(byte) 0xC3, (byte) 0x28, (byte) 0x0A] as byte[]
        return concatBytes(validPrefix, invalidTail)
    }

    private static byte[] concatBytes(byte[] first, byte[] second) {
        byte[] combined = new byte[first.length + second.length]
        System.arraycopy(first, 0, combined, 0, first.length)
        System.arraycopy(second, 0, combined, first.length, second.length)
        return combined
    }

    private static List<WtiLinkSuggestion> siblingPageSuggestions(WtiStructuredDocumentView view) {
        def intent = view.session.snapshot.linkIntent
        assert intent != null
        return intent.suggestions.findAll {
            it.kind == WtiLinkSuggestion.Kind.DOCUMENT && it.id.startsWith('panel:')
        }
    }

    private static void openPageLinkAt(WtiStructuredDocumentView sourceView, String linkSnippet, Stage activeStage) {
        int idx = sourceView.session.source.indexOf(linkSnippet)
        assert idx >= 0
        sourceView.session.setCaret(idx + 2, false)
        sourceView.focusCaretBlock()
        sourceView.contextMenu.showAtStage(100f, 100f)
        assert sourceView.contextMenu.visible
        activeStage.keyDown(Input.Keys.ENTER)
    }

    private void mountBoard(WtiMultiPanelBoardView board, Stage targetStage) {
        def scrollPane = new ScrollPane(board, theme.scrollPane)
        scrollPane.setFillParent(true)
        board.setEnclosingScrollPane(scrollPane)
        targetStage.addActor(scrollPane)
        scrollPane.setSize(1280f, 820f)
        scrollPane.validate()
    }

    private Stage newHeadlessStage() {
        def viewport = new ScreenViewport() {
            @Override
            void update(int width, int height, boolean centerCamera) {
                setWorldSize((float) width, (float) height)
                setScreenBounds(0, 0, width, height)
            }
        }
        def s = new Stage(viewport, Stub(Batch))
        s.viewport.update(1280, 820, true)
        return s
    }

    private static WtiDemoShellTheme headlessTheme() {
        def data = new BitmapFont.BitmapFontData() {
            @Override
            BitmapFont.Glyph getGlyph(char ch) {
                if (ch < 65536 && glyphs[ch >> 9] != null && glyphs[ch >> 9][ch & 511] != null) {
                    return glyphs[ch >> 9][ch & 511]
                }
                return missingGlyph
            }
        }
        data.capHeight = 16f
        data.lineHeight = 20f
        data.down = -20f
        data.spaceXadvance = 8f
        def font = new BitmapFont(data, new TextureRegion(), false)
        (32..126).each { int code ->
            data.setGlyph(code, new BitmapFont.Glyph(id: code, xadvance: 8, width: 8, height: 16))
        }
        data.missingGlyph = data.getGlyph('?' as char)
        def labelStyle = new Label.LabelStyle(font, Color.WHITE)
        def listStyle = new GdxList.ListStyle(font, Color.WHITE, Color.LIGHT_GRAY, new BaseDrawable())
        def scrollStyle = new ScrollPane.ScrollPaneStyle()
        def selectBoxStyle = new SelectBox.SelectBoxStyle(
                font, Color.WHITE, new BaseDrawable(), scrollStyle, listStyle)
        def buttonStyle = new TextButton.TextButtonStyle(
                new BaseDrawable(), new BaseDrawable(), null, font)
        buttonStyle.fontColor = Color.WHITE
        def editorStyle = new TextField.TextFieldStyle(
                font, Color.WHITE, new BaseDrawable(), new BaseDrawable(), new BaseDrawable())
        def docStyle = new WtiDocStyle(new Label.LabelStyle(font, Color.BLACK))
        return new WtiDemoShellTheme(
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                labelStyle,
                selectBoxStyle,
                scrollStyle,
                buttonStyle,
                editorStyle,
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                new BaseDrawable(),
                docStyle,
                Collections.emptyList())
    }
}
