package net.wti.ui.demo.wtilang.shell;

import net.wti.ui.components.wti.view.WtiDocStyle;
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter;

/// Factory seam allowing the LibGDX app shell to instantiate a renderer adapter after
/// constructing its theme-backed {@link WtiDocStyle} without depending on a specific
/// parser or renderer implementation package.
public interface WtiDemoRendererAdapterFactory {

    /// Creates a renderer adapter configured with the supplied document style.
    ///
    /// @param docStyle document typography and drawable style owned by the shell theme
    /// @return configured renderer adapter; never null
    WtiDemoRendererAdapter create(WtiDocStyle docStyle);
}
