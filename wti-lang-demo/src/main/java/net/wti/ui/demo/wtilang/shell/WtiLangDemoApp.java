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
    private final WtiUiScale uiScale;

    private ScreenViewport viewport;
    private Stage stage;
    private GdxThemeSgx sgxTheme;
    private WtiDemoShellTheme shellTheme;
    private WtiDemoSplitShell shell;

    /// Creates the app host with decoupled catalog and renderer factory collaborators.
    public WtiLangDemoApp(WtiExampleCatalog catalog, WtiDemoRendererAdapterFactory adapterFactory) {
        this(catalog, adapterFactory, null, WtiUiScale.fromSystemProperty());
    }

    /// Creates the app host with an optional {@link WtiDocumentStore} for M2 scoped edits.
    public WtiLangDemoApp(
            WtiExampleCatalog catalog,
            WtiDemoRendererAdapterFactory adapterFactory,
            WtiDocumentStore documentStore) {
        this(catalog, adapterFactory, documentStore, WtiUiScale.fromSystemProperty());
    }

    /// Creates the app host with explicit {@link WtiDocumentStore} and {@link WtiUiScale}.
    public WtiLangDemoApp(
            WtiExampleCatalog catalog,
            WtiDemoRendererAdapterFactory adapterFactory,
            WtiDocumentStore documentStore,
            WtiUiScale uiScale) {
        if (catalog == null) {
            throw new IllegalArgumentException("catalog must not be null");
        }
        if (adapterFactory == null) {
            throw new IllegalArgumentException("adapterFactory must not be null");
        }
        this.catalog = catalog;
        this.adapterFactory = adapterFactory;
        this.documentStore = documentStore;
        this.uiScale = uiScale == null ? WtiUiScale.fromSystemProperty() : uiScale;
    }

    @Override
    public void create() {
        viewport = new ScreenViewport();
        final int width = Gdx.graphics != null ? Gdx.graphics.getWidth() : 0;
        final int height = Gdx.graphics != null ? Gdx.graphics.getHeight() : 0;
        updateViewportScale(width, height);
        stage = new Stage(viewport);
        sgxTheme = new GdxThemeSgx();
        shellTheme = WtiDemoShellTheme.fromSgx(sgxTheme, WtiDemoShellTheme.isDarkPreference(
                System.getProperty(WtiDemoShellTheme.APPEARANCE_PROPERTY)));
        final WtiDemoRendererAdapter renderer = adapterFactory.create(shellTheme.getDocStyle());
        shell = new WtiDemoSplitShell(catalog, renderer, shellTheme, documentStore);
        shell.setZoomListener(new WtiDemoSplitShell.ZoomListener() {
            @Override
            public void onZoomOut() {
                zoomOut();
            }

            @Override
            public void onZoomReset() {
                resetZoom();
            }

            @Override
            public void onZoomIn() {
                zoomIn();
            }
        });
        shell.updateZoomLabel(uiScale.formatPercentLabel());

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

        if (Gdx.graphics != null) {
            System.out.println("[wti-lang-demo] uiScale=" + uiScale.formatPercentLabel()
                    + " | override=" + uiScale.hasExplicitOverride()
                    + " | density=" + Gdx.graphics.getDensity()
                    + " | ppiX=" + Gdx.graphics.getPpiX()
                    + " | backBufferScale=" + Gdx.graphics.getBackBufferScale()
                    + " | window=" + width + "x" + height);
        }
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

    /// @return true when a {@link TextField} or live structured editor actor holds keyboard focus
    public boolean isEditingText() {
        if (stage == null) {
            return false;
        }
        final Actor focused = stage.getKeyboardFocus();
        return focused instanceof TextField || (shell != null && shell.isLiveEditorActor(focused));
    }

    /// Increases the interactive UI zoom multiplier by one preset step and refreshes the viewport.
    public boolean zoomIn() {
        final boolean changed = uiScale.zoomIn();
        applyZoomUpdate();
        return changed;
    }

    /// Decreases the interactive UI zoom multiplier by one preset step and refreshes the viewport.
    public boolean zoomOut() {
        final boolean changed = uiScale.zoomOut();
        applyZoomUpdate();
        return changed;
    }

    /// Resets the interactive UI zoom multiplier back to 100% and refreshes the viewport.
    public boolean resetZoom() {
        final boolean changed = uiScale.resetZoom();
        applyZoomUpdate();
        return changed;
    }

    /// @return current combined effective UI scale factor
    public float getEffectiveUiScale() {
        return uiScale.getEffectiveScale();
    }

    /// Test seam returning the underlying {@link WtiUiScale} model.
    WtiUiScale getUiScale() {
        return uiScale;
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

    private void applyZoomUpdate() {
        final int width = Gdx.graphics != null ? Gdx.graphics.getWidth() : 0;
        final int height = Gdx.graphics != null ? Gdx.graphics.getHeight() : 0;
        updateViewportScale(width, height);
        if (shell != null) {
            shell.updateZoomLabel(uiScale.formatPercentLabel());
            shell.invalidateHierarchy();
        }
    }

    private void updateViewportScale(int width, int height) {
        if (Gdx.graphics != null) {
            uiScale.updateDisplayMetrics(Gdx.graphics.getDensity(), Gdx.graphics.getBackBufferScale());
        }
        ScreenViewport activeViewport = viewport;
        if (activeViewport == null && stage != null && stage.getViewport() instanceof ScreenViewport) {
            activeViewport = (ScreenViewport) stage.getViewport();
        }
        uiScale.applyTo(activeViewport, width, height);
    }

    private boolean isCtrlOrCommandDown() {
        if (Gdx.input == null) {
            return false;
        }
        return Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
                || Gdx.input.isKeyPressed(Input.Keys.SYM);
    }

    private boolean handleKeyDown(int keycode) {
        if (shell == null) {
            return false;
        }
        if (keycode == Input.Keys.ESCAPE && shell.isOverlayOpen()) {
            shell.closeOverlay();
            return true;
        }
        final boolean altDown = Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT));
        if (isCtrlOrCommandDown() && !altDown) {
            if (keycode == Input.Keys.EQUALS
                    || keycode == Input.Keys.PLUS
                    || keycode == Input.Keys.NUMPAD_ADD) {
                zoomIn();
                return true;
            }
            if (keycode == Input.Keys.MINUS || keycode == Input.Keys.NUMPAD_SUBTRACT) {
                zoomOut();
                return true;
            }
            if (keycode == Input.Keys.NUM_0 || keycode == Input.Keys.NUMPAD_0) {
                resetZoom();
                return true;
            }
            if (keycode == Input.Keys.E && shell.supportsLiveEditor()) {
                shell.toggleLiveEditorMode();
                return true;
            }
            if (keycode == Input.Keys.V && Gdx.input != null
                    && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                            || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT))) {
                if (!isEditingText()) {
                    shell.toggleSourcePaneVisible();
                    return true;
                }
            }
            if (shell.isLiveEditorEnabled() && !isEditingText() && shell.getWorkspaceHost() != null) {
                final boolean shiftDown = Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                        || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT));
                if (keycode == Input.Keys.S) {
                    return shell.getWorkspaceHost().saveActive();
                }
                if (keycode == Input.Keys.Z) {
                    return shiftDown
                            ? shell.getWorkspaceHost().redoActive()
                            : shell.getWorkspaceHost().undoActive();
                }
                if (keycode == Input.Keys.Y) {
                    return shell.getWorkspaceHost().redoActive();
                }
                if (keycode == Input.Keys.F) {
                    return shell.getWorkspaceHost().openFindInActive(false);
                }
                if (keycode == Input.Keys.H) {
                    return shell.getWorkspaceHost().openFindInActive(true);
                }
            }
        }
        if (isEditingText()) {
            return false;
        }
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
            updateViewportScale(width, height);
            if (shell != null) {
                shell.invalidateHierarchy();
            }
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
