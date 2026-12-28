package net.wti.ui.demo.wtilang.live.ui

import net.wti.ui.demo.wtilang.editor.FileWtiDocumentStore
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.file.Files
import java.nio.file.Path

import static net.wti.ui.demo.wtilang.live.ui.WtiBoardManifestStore.MANIFEST_DOC_ID

class WtiBoardPersistenceSpec extends Specification {
    @TempDir Path directory
    FileWtiDocumentStore files
    WtiBoardManifestStore board

    def setup() {
        files = new FileWtiDocumentStore(directory)
        board = new WtiBoardManifestStore(files)
    }

    private WtiLiveEditorSession open(String id, String seed, boolean locked = false) {
        def session = new WtiLiveEditorSession(null)
        def card = board.openCard(id, "Title " + id, session)
        byte[] bytes = card.diskBytes
        session.loadDocument(id, bytes == null ? seed : new String(bytes, 'UTF-8'), bytes)
        session.setDefaultSaveTarget(card)
        session.setReadOnly(locked)
        session
    }

    def "Save All stores untouched seeds and an edited neighbor in board order"() {
        given:
        String seed = "Café  \r\n\r\n"
        open('seed', seed, true)
        def neighbor = open('neighbor', 'draft')
        neighbor.pasteRaw('edited ')
        open('board-extra-1', 'New note\n')

        when:
        def result = board.persist(true)
        board = new WtiBoardManifestStore(new FileWtiDocumentStore(directory))
        def specs = board.loadManifest()

        then:
        !result.hasFailures()
        result.savedCount == 3
        specs*.docId == ['seed', 'neighbor', 'board-extra-1']
        specs*.title == ['Title seed', 'Title neighbor', 'Title board-extra-1']
        specs*.readOnly == [true, false, false]
        specs.collect { open(it.docId, 'missing', it.readOnly).source } == [seed, 'edited draft', 'New note\n']
        files.load('seed') == seed.getBytes('UTF-8')
        files.load('neighbor') == 'edited draft'.getBytes('UTF-8')
        files.load('board-extra-1') == 'New note\n'.getBytes('UTF-8')
        board.persist(true).unchangedCount == 3
    }

    def "Add Panel and lock publish clean cards without flushing a dirty neighbor"() {
        given:
        def original = open('original', 'before')
        assert !board.persist(false).hasFailures()
        original.pasteRaw('pending ')
        def added = open('added', 'second')

        when:
        def add = board.persist(false)
        added.setReadOnly(true)
        def lock = board.persist(false)

        then:
        !add.hasFailures()
        !lock.hasFailures()
        new WtiBoardManifestStore(files).loadManifest()*.readOnly == [false, true]
        files.load('added') == 'second'.getBytes('UTF-8')
        files.load('original') == 'before'.getBytes('UTF-8')
        original.snapshot.dirty
    }

    def "Save All points to the conflicting card and advises copying edits before reopening"() {
        given:
        def neighbor = open('neighbor', 'first')
        def draft = open('draft', 'second')
        assert !board.persist(true).hasFailures()
        byte[] previous = files.load(MANIFEST_DOC_ID)
        neighbor.pasteRaw('saved ')
        draft.pasteRaw('local ')
        byte[] external = "Café  \r\n".getBytes('UTF-8')
        files.save('draft', 'other', external)

        when:
        def result = board.persist(true)
        def line = result.toSummaryLine()

        then:
        result.savedCount == 1
        result.firstFailed == 1
        line.contains('Title draft')
        line.contains('Board metadata unsaved.')
        line.contains('Copy your edits before reopening.')
        !line.contains('Retry Save All')
        files.load('neighbor') == 'saved first'.getBytes('UTF-8')
        !neighbor.snapshot.dirty
        draft.snapshot.dirty
        draft.source == 'local second'
        files.load('draft') == external
        files.load(MANIFEST_DOC_ID) == previous
    }

    def "Save All reports a manifest conflict without suggesting retry or targeting a card"() {
        given:
        open('saved', 'first')
        assert !board.persist(true).hasFailures()
        byte[] external = "saved\ttrue\tRenamed\n".getBytes('UTF-8')
        files.save(MANIFEST_DOC_ID, 'other', external)

        when:
        def result = board.persist(true)

        then:
        result.firstFailed == -1
        result.toSummaryLine().contains('Board manifest')
        !result.toSummaryLine().contains('Retry Save All')
        files.load(MANIFEST_DOC_ID) == external
    }

    def "manifest failure leaves old membership readable and retry keeps successful writes (save edits #saveEdits)"() {
        given:
        boolean fail = false
        WtiDocumentStore store = [
            exists: { String id -> files.exists(id) },
            load: { String id -> files.load(id) },
            save: { String id, String revision, byte[] bytes ->
                if (fail && id == MANIFEST_DOC_ID) {
                    throw new IOException('injected')
                }
                files.save(id, revision, bytes)
            }
        ] as WtiDocumentStore
        board = new WtiBoardManifestStore(store)
        open('old', 'first')
        assert !board.persist(true).hasFailures()
        byte[] previous = files.load(MANIFEST_DOC_ID)
        open('new', 'second', true)
        fail = true

        when:
        def result = board.persist(saveEdits)

        then:
        result.hasFailures()
        result.firstFailed == -1
        result.toSummaryLine().contains('manifest')
        result.toSummaryLine().contains('Retry Save All')
        !result.toSummaryLine().contains('Copy your edits')
        result.savedCount == 1
        files.load('new') == 'second'.getBytes('UTF-8')
        files.load(MANIFEST_DOC_ID) == previous
        new WtiBoardManifestStore(files).loadManifest()*.docId == ['old']

        when:
        fail = false
        def retry = board.persist(true)

        then:
        !retry.hasFailures()
        retry.unchangedCount == 2
        new WtiBoardManifestStore(files).loadManifest()*.docId == ['old', 'new']

        where:
        saveEdits << [true, false]
    }

    def "refuse stale card on #change even when clean or missing on reopen"() {
        given:
        def session = open('saved', 'first')
        assert !board.persist(true).hasFailures()
        byte[] previous = files.load(MANIFEST_DOC_ID)
        if (change == 'replacement') {
            files.save('saved', 'other', 'external'.getBytes('UTF-8'))
        } else {
            Files.delete(files.resolveDocumentPath('saved'))
        }
        if (change == 'missing on reopen') {
            board = new WtiBoardManifestStore(files)
            assert board.loadManifest()*.docId == ['saved']
            session = open('saved', '')
        }
        session.setReadOnly(true)

        expect:
        board.persist(false).hasFailures()
        board.persist(true).hasFailures()

        when:
        session.setReadOnly(false)
        session.pasteRaw('local ')

        then:
        board.persist(true).hasFailures()
        session.snapshot.dirty
        files.load('saved') == (change == 'replacement' ? 'external'.getBytes('UTF-8') : null)
        files.load(MANIFEST_DOC_ID) == previous

        where:
        change << ['replacement', 'removal', 'missing on reopen']
    }

    def "a file appearing after open blocks seed creation"() {
        given:
        open('seed', 'local')
        files.save('seed', 'other', 'external'.getBytes('UTF-8'))

        expect:
        board.persist(true).hasFailures()
        files.load('seed') == 'external'.getBytes('UTF-8')
        !files.exists(MANIFEST_DOC_ID)
    }

    def "Save All writes an editable neighbor but never flushes a locked draft"() {
        given:
        def locked = open('locked', "Café 😀\r\n")
        def editable = open('editable', 'before')
        assert !board.persist(true).hasFailures()
        locked.pasteRaw('private draft ')
        locked.readOnly = true
        editable.pasteRaw('save ')

        when:
        def result = board.persist(true)

        then:
        result.hasFailures()
        result.firstFailed == 0
        result.savedCount == 1
        result.toSummaryLine().contains('Read-only card')
        files.load('locked') == "Café 😀\r\n".getBytes('UTF-8')
        files.load('editable') == 'save before'.getBytes('UTF-8')
        locked.snapshot.dirty
        locked.snapshot.canUndo()

        when:
        locked.readOnly = false

        then:
        !board.persist(true).hasFailures()
        files.load('locked') == "private draft Café 😀\r\n".getBytes('UTF-8')
    }
}
