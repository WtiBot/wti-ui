package net.wti.ui.demo.wtilang.live

import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant
import net.wti.ui.demo.wtilang.live.model.WtiLinkTargetProvider
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession
import spock.lang.Specification

class WtiLiveReadOnlySectionSpec extends Specification {
    def "changing a section opening mode leaves locked source and undo state untouched"() {
        given:
        String original = "Before.\r\n[Review]->{Keep this text.}\r\n"
        def session = new WtiLiveEditorSession(Mock(WtiLinkTargetProvider))
        session.loadDocument("review", original, null)
        long sectionId = session.snapshot.rootBlock.slices.find { it.embed != null }.embed.embedId
        session.setReadOnly(true)

        when:
        session.changeEmbedVariant(sectionId, WtiEmbedVariant.SEPARATE_SMALL)

        then:
        session.source == original
        !session.snapshot.dirty
        !session.snapshot.canUndo()
        session.snapshot.statusMessage.startsWith("Read-only card")

        when:
        session.setReadOnly(false)
        session.changeEmbedVariant(sectionId, WtiEmbedVariant.SEPARATE_SMALL)

        then:
        session.source == "Before.\r\n[Review]<-{Keep this text.}\r\n"
        session.snapshot.dirty
        session.snapshot.canUndo()
    }
}
