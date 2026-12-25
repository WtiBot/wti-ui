package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.editor.FileWtiDocumentStore
import net.wti.ui.demo.wtilang.live.model.LocalStoreWtiSaveTarget
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import net.wti.ui.demo.wtilang.live.model.WtiSaveReceipt
import spock.lang.Specification
import spock.lang.TempDir

import java.nio.charset.StandardCharsets
import java.nio.file.Path

class WtiLiveSaveStorySpec extends Specification {
    @TempDir Path directory

    def 'a repeat save is a no-op and undo can cross a save without rewriting disk'() {
        given:
        def store = new FileWtiDocumentStore(directory)
        def target = new LocalStoreWtiSaveTarget(store)
        def session = new WtiLiveEditorSession(null)
        session.loadDocument('example', 'Original\r\n', null)
        session.setCaret(0, false)
        session.paste('Café ')
        String edited = session.source

        expect:
        session.save(target).status == WtiSaveReceipt.Status.SAVED
        session.save(target).status == WtiSaveReceipt.Status.NOTHING_NEW

        when:
        assert session.undo()

        then:
        session.source == 'Original\r\n'
        session.snapshot.dirty
        new String(store.load('example'), StandardCharsets.UTF_8) == edited

        when:
        assert session.redo()

        then:
        session.source == edited
        !session.snapshot.dirty
    }

    def 'a read-only card ignores edits and leaves its stored bytes alone'() {
        given:
        def store = new FileWtiDocumentStore(directory)
        def session = new WtiLiveEditorSession(null)
        session.loadDocument('protected', 'Read only.', null)
        session.setReadOnly(true)

        when:
        session.setCaret(0, false)
        session.typeChar('X' as char)
        session.paste('Overwrite')

        then:
        session.source == 'Read only.'
        !session.snapshot.dirty
        !store.exists('protected')

        when:
        session.setReadOnly(false)
        session.paste('Editable: ')

        then:
        session.source == 'Editable: Read only.'
        session.snapshot.dirty
    }
}
