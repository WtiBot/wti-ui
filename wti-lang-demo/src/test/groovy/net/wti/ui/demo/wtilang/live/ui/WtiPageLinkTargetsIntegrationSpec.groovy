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

    void setup() {
        Gdx.app = Stub(Application) {
            getType() >> Application.ApplicationType.HeadlessDesktop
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

    def "adding a panel creates a canonical target and title changes in reopened metadata cannot retarget the saved link"() {
        given:
        files.save(MANIFEST_DOC_ID, 'fixture',
                '# wti-board-manifest v1\norigin\tfalse\tWrite here\n'.getBytes(UTF_8))
        files.save('origin', 'fixture', '[go]'.getBytes(UTF_8))
        def board = mountBoard(null)
        def add = findButton(board, '+ Panel')
        assert add != null

        when:
        add.listeners.findAll { it instanceof ClickListener }.last().clicked(new InputEvent(target: add, listenerActor: add), 0f, 0f)
        assert board.panelCount == 2
        def original = workspace.views.find { it.session.documentId == 'origin' }
        workspace.setActiveView(original)
        original.session.setCaret(2, false)
        assert original.session.engageLinkPopover(false)
        def target = original.session.snapshot.linkIntent.suggestions.find { it.id == 'panel:board-extra-1' }
        assert target != null
        original.session.applyLinkSuggestion(target)
        assert !board.saveAllPanels().hasFailures()
        byte[] boardBytes = files.load(MANIFEST_DOC_ID)
        byte[] createdBytes = files.load('board-extra-1')
        String metadata = new String(boardBytes, UTF_8)

        then:
        target.binding.idValue == 'board-extra-1'
        new String(files.load('origin'), UTF_8) == '[go](board-extra-1)'
        metadata.readLines().drop(1).collect { it.split('\t')[0] } == ['origin', 'board-extra-1']
        createdBytes != null

        when: 'the same v1 metadata is loaded by a fresh board instance with a revised title'
        files.save(MANIFEST_DOC_ID, 'retitle fixture',
                metadata.replaceFirst(/(?m)^board-extra-1\tfalse\t[^\n]+$/, 'board-extra-1\tfalse\tRenamed').getBytes(UTF_8))
        mountBoard(null)
        workspace.setActiveView(workspace.views[0])
        def reopened = query('Renamed').find { it.id == 'panel:board-extra-1' }

        then:
        reopened != null
        reopened.binding.idValue == target.binding.idValue
        workspace.views*.session*.documentId == ['origin', 'board-extra-1']
        workspace.views.last().panelTitle == 'Renamed'
        workspace.views.first().session.source == '[go](board-extra-1)'
        workspace.views.last().session.source.getBytes(UTF_8) == createdBytes
    }

    private WtiMultiPanelBoardView mountBoard(WtiLinkTargetProvider base) {
        stage.clear()
        workspace = new WtiEditorWorkspaceHost(theme())
        delegate = base
        def board = new WtiMultiPanelBoardView(workspace, base, files, null)
        stage.addActor(board)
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
