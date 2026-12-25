package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.editor.InMemoryWtiDocumentStore
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.SliceItem.Kind
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

import java.nio.charset.StandardCharsets
import java.util.Arrays

class WtiLiveEditingStorySpec extends Specification {
    def "write a nested aside, close both from the keyboard, and continue at the end"() {
        given:
        // CRLF, a supplementary code point, and authored trailing spaces are not ours to normalize.
        String original = "Café \uD83C\uDF1F\r\nReview notes:  "
        def store = new InMemoryWtiDocumentStore()
        def session = new WtiLiveEditorSession(null)
        session.loadDocument("rehearsal", original, null)
        session.setCaret(original.length(), false)

        when:
        type(session, "[parent]->{outer [child]<-{inside}}")

        then:
        String added = "[parent]->{outer [child]<-{inside}}"
        session.source == original + added
        session.snapshot.caretOffset == session.source.length()
        with(session.snapshot.rootBlock.slices.last()) {
            kind == Kind.EDITABLE_TEXT
            startOffset == session.source.length()
            endOffset == session.source.length()
        }

        when:
        type(session, " next")
        def expected = (original + added + " next").getBytes(StandardCharsets.UTF_8)
        def saved = session.save(store)
        def reopened = new WtiLiveEditorSession(null)
        def disk = store.load("rehearsal")
        reopened.loadDocument("rehearsal", new String(disk, StandardCharsets.UTF_8), disk)

        then:
        saved.saved
        Arrays.equals(disk, expected)
        reopened.source == original + added + " next"
        !reopened.snapshot.dirty
    }

    private static void type(WtiLiveEditorSession session, String keys) {
        for (char c : keys.toCharArray()) {
            session.typeChar(c)
        }
    }
}
