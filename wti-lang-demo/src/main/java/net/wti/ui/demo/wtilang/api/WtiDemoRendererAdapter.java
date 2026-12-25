package net.wti.ui.demo.wtilang.api;

/// Seam between the demo shell and the concrete parser+renderer pipeline.
public interface WtiDemoRendererAdapter {

    /// @return the exact dialect, parser, and renderer revisions used by this adapter
    WtiDialectPin getDialectPin();

    /// Parses and renders one example entry without altering its exact source text.
    ///
    /// @param entry    the example to parse and display
    /// @param listener callback target for links, separate embeds, and view-state updates
    /// @return a rendered document wrapper; never null
    WtiRenderedDocument render(WtiExampleEntry entry, WtiDemoInteractionListener listener);
}
