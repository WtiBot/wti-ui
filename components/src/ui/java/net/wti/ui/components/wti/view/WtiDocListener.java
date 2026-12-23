package net.wti.ui.components.wti.view;

import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocLink;

/// What a {@link WtiDocPage} tells its host. The page never loads, fetches or saves anything
/// itself: following a link or opening a separate embed is the host's decision.
public interface WtiDocListener {

    /// The reader picked a link.
    void linkOpened(WtiDocLink link);

    /// The reader picked a separate `[x]` embed. Large ones open as a page on the rail, small
    /// ones as a peek (WTI-UI-01.4); the rail is the host's until step 7 lands.
    void separateEmbedOpened(WtiDocEmbed embed);

    /// A listener that ignores everything.
    WtiDocListener NONE = new WtiDocListener() {
        @Override
        public void linkOpened(WtiDocLink link) {
        }

        @Override
        public void separateEmbedOpened(WtiDocEmbed embed) {
        }
    };
}
