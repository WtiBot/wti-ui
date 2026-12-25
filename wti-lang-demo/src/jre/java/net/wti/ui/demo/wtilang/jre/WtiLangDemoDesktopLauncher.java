package net.wti.ui.demo.wtilang.jre;

import com.badlogic.gdx.ApplicationListener;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Graphics;
import com.badlogic.gdx.Version;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.graphics.GL20;
import net.wti.ui.components.wti.view.WtiDocStyle;
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter;
import net.wti.ui.demo.wtilang.catalog.BuiltInWtiExampleCatalog;
import net.wti.ui.demo.wtilang.editor.FileWtiDocumentStore;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.renderer.WtiLegacyDemoRendererAdapter;
import net.wti.ui.demo.wtilang.shell.WtiDemoRendererAdapterFactory;
import net.wti.ui.demo.wtilang.shell.WtiLangDemoApp;
import net.wti.ui.demo.wtilang.shell.WtiUiScale;

import java.nio.file.Path;
import java.nio.file.Paths;

/// Desktop LWJGL3 entry point launching the standalone WTI-lang demo window.
///
/// Wires the built-in example catalog and legacy parser/renderer adapter into the
/// decoupled {@link WtiLangDemoApp} shell. Supports optional `-Dwti.demo.exitAfterFrames=<N>`
/// for headless smoke verification that logs startup metadata and exits cleanly after `N` frames.
public final class WtiLangDemoDesktopLauncher {

    private static final int WINDOW_WIDTH = 1280;
    private static final int WINDOW_HEIGHT = 820;
    private static final String WINDOW_TITLE = "WTI-lang Standalone Demo (Legacy Dialect)";
    private static final String EXIT_AFTER_FRAMES_PROPERTY = "wti.demo.exitAfterFrames";
    private static final String STORE_DIR_PROPERTY = "wti.demo.storeDir";

    private WtiLangDemoDesktopLauncher() {
    }

    public static void main(String[] args) {
        final int exitAfterFrames = parseExitAfterFrames();
        final Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle(WINDOW_TITLE);
        final int[] windowSize = resolveInitialWindowSize();
        config.setWindowedMode(windowSize[0], windowSize[1]);
        config.setResizable(true);
        config.disableAudio(true);
        config.useVsync(true);
        config.setForegroundFPS(60);

        final WtiDocumentStore documentStore = new FileWtiDocumentStore(resolveStoreDir());
        final WtiLangDemoApp app = new WtiLangDemoApp(
                new BuiltInWtiExampleCatalog(),
                new WtiDemoRendererAdapterFactory() {
                    @Override
                    public WtiDemoRendererAdapter create(WtiDocStyle docStyle) {
                        return new WtiLegacyDemoRendererAdapter(docStyle);
                    }
                },
                documentStore);

        final ApplicationListener listener = exitAfterFrames > 0
                ? new SmokeExitListener(app, exitAfterFrames)
                : app;
        new Lwjgl3Application(listener, config);
    }

    private static int[] resolveInitialWindowSize() {
        try {
            final Graphics.DisplayMode mode = Lwjgl3ApplicationConfiguration.getDisplayMode();
            if (mode != null) {
                return WtiUiScale.computeInitialWindowSize(mode.width, mode.height);
            }
        } catch (Throwable ignored) {
            // Fall back cleanly to default size on headless/stubbed display environments.
        }
        return new int[]{WINDOW_WIDTH, WINDOW_HEIGHT};
    }

    private static Path resolveStoreDir() {
        final String configured = System.getProperty(STORE_DIR_PROPERTY);
        if (configured != null && !configured.trim().isEmpty()) {
            return Paths.get(configured.trim());
        }
        return Paths.get(System.getProperty("user.home"), ".local", "share", "wti-lang-demo", "saved");
    }

    private static int parseExitAfterFrames() {
        final String raw = System.getProperty(EXIT_AFTER_FRAMES_PROPERTY);
        if (raw == null || raw.trim().isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(raw.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Invalid " + EXIT_AFTER_FRAMES_PROPERTY + " value: " + raw, ex);
        }
    }

    /// Opt-in smoke wrapper that logs startup metadata and exits cleanly after a fixed frame count.
    private static final class SmokeExitListener implements ApplicationListener {

        private final ApplicationListener delegate;
        private final int maxFrames;
        private int renderedFrames;
        private boolean exitRequested;

        private SmokeExitListener(ApplicationListener delegate, int maxFrames) {
            this.delegate = delegate;
            this.maxFrames = maxFrames;
        }

        @Override
        public void create() {
            delegate.create();
            final String glVersion = Gdx.gl != null ? Gdx.gl.glGetString(GL20.GL_VERSION) : "unknown";
            final String glRenderer = Gdx.gl != null ? Gdx.gl.glGetString(GL20.GL_RENDERER) : "unknown";
            System.out.println("[wti-lang-demo] startup ok"
                    + " | java=" + System.getProperty("java.version")
                    + " | gdx=" + Version.VERSION
                    + " | gl=" + glVersion
                    + " | renderer=" + glRenderer);
        }

        @Override
        public void resize(int width, int height) {
            delegate.resize(width, height);
        }

        @Override
        public void render() {
            delegate.render();
            renderedFrames++;
            if (!exitRequested && renderedFrames >= maxFrames) {
                exitRequested = true;
                System.out.println("[wti-lang-demo] clean exit after " + renderedFrames + " frames");
                Gdx.app.exit();
            }
        }

        @Override
        public void pause() {
            delegate.pause();
        }

        @Override
        public void resume() {
            delegate.resume();
        }

        @Override
        public void dispose() {
            delegate.dispose();
        }
    }
}
