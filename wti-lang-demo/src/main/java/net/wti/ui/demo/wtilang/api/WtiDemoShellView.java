package net.wti.ui.demo.wtilang.api;

import com.badlogic.gdx.scenes.scene2d.Actor;

/// Observable contract for the standalone split-pane WTI-lang demo shell.
public interface WtiDemoShellView {

    /// @return the root Scene2D actor to attach to a Stage
    Actor getRootActor();

    /// Selects an example by ID and updates both source and rendered panes.
    ///
    /// @param exampleId catalog entry id
    /// @return true if the example existed and was selected
    boolean selectExample(String exampleId);

    /// @return currently selected example entry, or null if the catalog is empty
    WtiExampleEntry getSelectedExample();

    /// @return currently rendered document wrapper, or null if none is rendered
    WtiRenderedDocument getCurrentRender();

    /// @return exact verbatim source text currently displayed in the left pane
    String getDisplayedSourceText();

    /// @return latest footer status message shown to the user
    String getStatusMessage();

    /// @return true while a separate-embed peek or page overlay is open
    boolean isOverlayOpen();

    /// Dismisses any open separate-embed overlay.
    void closeOverlay();
}
