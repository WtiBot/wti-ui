package net.wti.ui.demo.wtilang.api;

import com.badlogic.gdx.scenes.scene2d.Actor;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;

import java.util.List;

/// One rendered instance of a demo example, exposing both its Scene2D actor and honest
/// diagnostic metadata for the shell UI and tests.
public interface WtiRenderedDocument {

    /// @return the Scene2D actor mounted in the right pane of the demo shell
    Actor getActor();

    /// @return true when parsing succeeded, false when the parser rejected the input
    boolean isSuccess();

    /// @return projected document on success, or null on parse failure
    WtiDoc getDocument();

    /// @return failure details on parse failure, or null on success
    WtiDocFailure getFailure();

    /// @return immutable list of unsupported/marker nodes collected recursively in source order
    List<WtiDocUnsupported> getUnsupportedNodes();

    /// @return immutable snapshot of currently open inline embed addresses
    List<String> getOpenEmbedAddresses();

    /// Toggles an inline embed by address and returns true when it is open afterwards.
    boolean toggleEmbed(String address);

    /// Closes all currently open inline embeds and rebuilds the view.
    void collapseAll();

    /// Scrolls the enclosing ScrollPane to an open embed's body when supported.
    void jumpTo(String address);

    /// @return concise honest status summary (clean parse, unsupported marker count, or failure line:col)
    String getStatusSummary();
}
