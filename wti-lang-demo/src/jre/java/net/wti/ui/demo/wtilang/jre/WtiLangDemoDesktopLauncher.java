package net.wti.ui.demo.wtilang.jre;

import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import net.wti.ui.components.wti.view.WtiDocStyle;
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter;
import net.wti.ui.demo.wtilang.catalog.BuiltInWtiExampleCatalog;
import net.wti.ui.demo.wtilang.renderer.WtiLegacyDemoRendererAdapter;
import net.wti.ui.demo.wtilang.shell.WtiDemoRendererAdapterFactory;
import net.wti.ui.demo.wtilang.shell.WtiLangDemoApp;

/// Desktop LWJGL3 entry point launching the standalone WTI-lang demo window.
///
/// Wires the built-in example catalog and legacy parser/renderer adapter into the
/// decoupled {@link WtiLangDemoApp} shell.
public final class WtiLangDemoDesktopLauncher {

    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 820;
    private static final String WINDOW_TITLE = "WTI-lang Standalone Demo (Legacy Dialect)";

    private WtiLangDemoDesktopLauncher() {
    }

    public static void main(String[] args) {
        final Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle(WINDOW_TITLE);
        config.setWindowedMode(WINDOW_WIDTH, WINDOW_HEIGHT);
        config.setResizable(true);
        config.disableAudio(true);
        config.useVsync(true);
        config.setForegroundFPS(60);

        final WtiLangDemoApp app = new WtiLangDemoApp(
                new BuiltInWtiExampleCatalog(),
                new WtiDemoRendererAdapterFactory() {
                    @Override
                    public WtiDemoRendererAdapter create(WtiDocStyle docStyle) {
                        return new WtiLegacyDemoRendererAdapter(docStyle);
                    }
                });

        new Lwjgl3Application(app, config);
    }
}
