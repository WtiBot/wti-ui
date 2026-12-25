package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.ApplicationAdapter;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.InputAdapter;
import com.badlogic.gdx.InputMultiplexer;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.utils.viewport.ScreenViewport;
import net.wti.gdx.theme.raeleus.sgx.GdxThemeSgx;
import net.wti.ui.demo.wtilang.api.WtiDemoRendererAdapter;
import net.wti.ui.demo.wtilang.api.WtiExampleCatalog;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;

/// LibGDX application lifecycle host for the standalone WTI-lang split demo.
///
/// Loads the SGX skin, constructs {@link WtiDemoShellTheme} and the injected renderer adapter,
/// mounts {@link WtiDemoSplitShell} on a {@link ScreenViewport} stage, and wires keyboard
/// shortcuts and pane-aware scroll focus.
public final class WtiLangDemoApp extends ApplicationAdapter {

    private final WtiExampleCatalog catalog;
    private final WtiDemoRendererAdapterFactory adapterFactory;
    private final WtiDocumentStore documentStore;

    private Stage stage;
    private GdxThemeSgx sgxTheme;
    private WtiDemoShellTheme shellTheme;
    private WtiDemoSplitShell shell;

    /// Creates the app host with decoupled catalog and renderer factory collaborators.
    public WtiLangDemoApp(WtiExampleCatalog catalog, WtiDemoRendererAdapterFactory adapterFactory) {
        this(catalog, adapterFactory, null);
    }

    /// Creates the app host with an optional {@link WtiDocumentStore} for M2 scoped edits.
    public WtiLangDemoApp(
            WtiExampleCatalog catalog,
            WtiDemoRendererAdapterFactory adapterFactory,
            WtiDocumentStore documentStore) {
        if (catalog == null) {
            throw new IllegalArgumentException("catalog must not be null");
        }
        if (adapterFactory == null) {
            throw new IllegalArgumentException("adapterFactory must not be null");
        }
        this.catalog = catalog;
        this.adapterFactory = adapterFactory;
        this.documentStore = documentStore;
    }

    @Override
    public void create() {
        stage = new Stage(new ScreenViewport());
        sgxTheme = new GdxThemeSgx();
        shellTheme = WtiDemoShellTheme.fromSgx(sgxTheme);
        final WtiDemoRendererAdapter renderer = adapterFactory.create(shellTheme.getDocStyle());
        shell = new WtiDemoSplitShell(catalog, renderer, shellTheme, documentStore);

        stage.addActor(shell);
        attachScrollFocusListener(shell.getSourceScrollPane());
        attachScrollFocusListener(shell.getRenderedScrollPane());
        stage.setScrollFocus(shell.getRenderedScrollPane());

        final InputMultiplexer multiplexer = new InputMultiplexer(new InputAdapter() {
            @Override
            public boolean keyDown(int keycode) {
                return handleKeyDown(keycode);
            }
        }, stage);
        Gdx.input.setInputProcessor(multiplexer);
    }

    private void attachScrollFocusListener(final ScrollPane pane) {
        pane.addListener(new InputListener() {
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (pointer == -1 && stage != null && !shell.isOverlayOpen()) {
                    stage.setScrollFocus(pane);
                }
            }
        });
    }

    /// @return true when a {@link TextField} (including a scoped text editor) holds keyboard focus
    public boolean isEditingText() {
        return stage != null && stage.getKeyboardFocus() instanceof TextField;
    }

    /// Test seam returning the mounted split shell, or null before {@link #create()}.
    WtiDemoSplitShell getShell() {
        return shell;
    }

    /// Test seam returning the stage, or null before {@link #create()}.
    Stage getStage() {
        return stage;
    }

    /// Test seam delegating directly to the app-level shortcut guard before Stage dispatch.
    boolean dispatchKeyDown(int keycode) {
        return handleKeyDown(keycode);
    }

    private boolean handleKeyDown(int keycode) {
        if (shell == null) {
            return false;
        }
        if (keycode == Input.Keys.ESCAPE && shell.isOverlayOpen()) {
            shell.closeOverlay();
            return true;
        }
        if (isEditingText()) {
            return false;
        }
        final boolean altDown = Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT);
        if (keycode == Input.Keys.LEFT_BRACKET || (altDown && keycode == Input.Keys.LEFT)) {
            shell.selectPrevious();
            return true;
        }
        if (keycode == Input.Keys.RIGHT_BRACKET || (altDown && keycode == Input.Keys.RIGHT)) {
            shell.selectNext();
            return true;
        }
        return false;
    }

    @Override
    public void render() {
        Gdx.gl.glClearColor(0.11f, 0.14f, 0.18f, 1f);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        final float delta = Gdx.graphics.getDeltaTime();
        stage.act(delta);
        stage.draw();
    }

    @Override
    public void resize(int width, int height) {
        if (stage != null) {
            stage.getViewport().update(width, height, true);
        }
    }

    @Override
    public void dispose() {
        if (stage != null) {
            stage.dispose();
            stage = null;
        }
        if (shellTheme != null) {
            shellTheme.dispose();
            shellTheme = null;
        }
        if (sgxTheme != null && sgxTheme.getSkin() != null) {
            sgxTheme.getSkin().dispose();
            sgxTheme = null;
        }
    }
}
