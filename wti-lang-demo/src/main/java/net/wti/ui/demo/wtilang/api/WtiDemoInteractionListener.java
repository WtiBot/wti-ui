package net.wti.ui.demo.wtilang.api;

import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocLink;

import java.util.List;

/// Host callbacks emitted by a rendered demo document when the reader interacts with it.
public interface WtiDemoInteractionListener {

    /// The reader activated a link inside the rendered document.
    void onLinkOpened(WtiDocLink link);

    /// The reader activated a separate `[x]` embed that opens as a peek or page.
    void onSeparateEmbedOpened(WtiDocEmbed embed);

    /// The set of open inline embed addresses changed.
    void onViewStateChanged(List<String> openAddresses);

    /// No-op listener that ignores all callbacks.
    WtiDemoInteractionListener NONE = new WtiDemoInteractionListener() {
        @Override
        public void onLinkOpened(WtiDocLink link) {
        }

        @Override
        public void onSeparateEmbedOpened(WtiDocEmbed embed) {
        }

        @Override
        public void onViewStateChanged(List<String> openAddresses) {
        }
    };
}
