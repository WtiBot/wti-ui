package net.wti.ui.demo.wtilang.editor.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.UIUtils;

/// Multi-line Scene2D editor field tailored for scoped WTI-lang embed bodies.
///
/// Applies all six {@code NoteTextArea} fixes so raw UTF-8, non-BMP emoji, and WTI brackets
/// survive intact, wrapped line counts are measured from line zero, caret changes keep the
/// cursor visible inside a bounded {@link ScrollPane} viewport (`4..12` rows), hover claims
/// scroll focus without losing left-click touch events to outer panes, and excess mouse-wheel
/// scrolling bubbles to any enclosing parent {@link ScrollPane}.
public final class ScopedWtiTextArea extends TextArea {

    /// Minimum visible row count for the bounded editor viewport.
    public static final int MIN_ROWS = 4;

    /// Maximum visible row count before the editor viewport scrolls internally.
    public static final int MAX_ROWS = 12;

    /// Callback interface for keyboard shortcuts handled while editing inside the text area.
    public interface ShortcutListener {

        /// Invoked on `Ctrl+Z`.
        void onUndo();

        /// Invoked on `Ctrl+Shift+Z` or `Ctrl+Y`.
        void onRedo();

        /// Invoked on `Ctrl+S`.
        void onSave();

        /// Invoked on `Esc` without discarding the active draft.
        void onEscape();
    }

    private final ScrollPane viewport;

    private ShortcutListener shortcutListener;
    private int rows = MIN_ROWS;
    private int lastCaret = -1;
    private boolean hasPendingScrollY;
    private float pendingScrollY;

    /// Creates a scoped text area with a default {@link ScrollPaneStyle}.
    public ScopedWtiTextArea(TextFieldStyle style) {
        this(style, new ScrollPaneStyle());
    }

    /// Creates a scoped text area paired with an explicit {@link ScrollPaneStyle} for its viewport.
    public ScopedWtiTextArea(TextFieldStyle style, ScrollPaneStyle scrollPaneStyle) {
        super("", requireStyle(style));
        final ScrollPaneStyle resolvedScrollStyle = scrollPaneStyle == null
                ? new ScrollPaneStyle()
                : scrollPaneStyle;

        // Fix 1: preserve UTF-8, non-BMP emoji, and WTI brackets regardless of loaded font glyphs.
        setOnlyFontChars(false);
        setPrefRows(MIN_ROWS);
        setHeight(getPrefHeight());

        this.viewport = new ScrollPane(this, resolvedScrollStyle) {
            @Override
            public float getPrefHeight() {
                final Drawable background = ScopedWtiTextArea.this.getStyle().background;
                final float padding = background == null
                        ? 0f
                        : background.getTopHeight() + background.getBottomHeight();
                final float limit = MAX_ROWS * getStyleFontHeight() + padding;
                final ScrollPane parentPane = parentScrollPane();
                // Leave breathing room inside an enclosing ScrollPane when mounted in a short window.
                final float available;
                if (parentPane != null) {
                    available = Math.max(80f, parentPane.getHeight() - 72f);
                } else if (getStage() != null && getStage().getHeight() > 0f) {
                    available = Math.max(MIN_ROWS * getStyleFontHeight() + padding, getStage().getHeight() * 0.42f);
                } else {
                    available = limit;
                }
                return Math.min(super.getPrefHeight(), Math.min(limit, available));
            }

            @Override
            public void layout() {
                measureLines(getWidth());
                super.layout();
                calculateOffsets();
                if (hasPendingScrollY) {
                    if (getWidth() > 0f && getHeight() > 0f && !needsLayout()) {
                        hasPendingScrollY = false;
                        setScrollY(pendingScrollY);
                        updateVisualScroll();
                        lastCaret = cursor;
                    }
                } else {
                    followCaret();
                }
            }

            @Override
            protected void addScrollListener() {
                // Fix 6: stock ScrollPane stops events at bounds; let parent ScrollPane handle excess wheel motion.
                addListener(new InputListener() {
                    @Override
                    public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                        final float before = getScrollY();
                        setScrollY(before + amountY * getStyleFontHeight() * 2f);
                        if (before == getScrollY()) {
                            return false;
                        }
                        updateVisualScroll();
                        event.stop();
                        return true;
                    }
                });
            }
        };
        this.viewport.setScrollingDisabled(true, false);
        this.viewport.setFlickScroll(false);
        this.viewport.setOverscroll(false, false);
        this.viewport.setFadeScrollBars(false);

        // Fix 5: installed after TextArea's listener so left click still focuses/moves caret,
        // then stops bubbling to any outer ScrollPane flick listener; hover swaps scroll focus.
        addListener(new InputListener() {
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (pointer == -1) {
                    mouseMoved(event, x, y);
                }
            }

            @Override
            public boolean mouseMoved(InputEvent event, float x, float y) {
                if (getStage() != null) {
                    getStage().setScrollFocus(viewport);
                    event.stop();
                }
                return false;
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (pointer == -1 && getStage() != null && getStage().getScrollFocus() == viewport) {
                    if (toActor == null || !toActor.isDescendantOf(viewport)) {
                        getStage().setScrollFocus(parentScrollPane());
                    }
                }
            }

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                hasPendingScrollY = false;
                if (!isDisabled() && (button == Input.Buttons.LEFT || button == -1)) {
                    event.stop();
                }
                return false;
            }
        });
    }

    private static TextFieldStyle requireStyle(TextFieldStyle style) {
        if (style == null) {
            throw new IllegalArgumentException("style must not be null");
        }
        return style;
    }

    @Override
    protected InputListener createInputListener() {
        final InputListener baseListener = super.createInputListener();
        return new InputListener() {
            @Override
            public boolean handle(Event event) {
                if (event instanceof InputEvent) {
                    final InputEvent inputEvent = (InputEvent) event;
                    if (inputEvent.getType() == InputEvent.Type.keyDown) {
                        hasPendingScrollY = false;
                        if (handleShortcutKey(inputEvent.getKeyCode(), isCtrlPressed(), isShiftPressed())) {
                            inputEvent.stop();
                            return true;
                        }
                    }
                }
                return baseListener.handle(event);
            }
        };
    }

    /// Package-private test seam for verifying keyboard shortcut dispatch without LWJGL3.
    ///
    /// Handles `Ctrl+Z` (undo), `Ctrl+Shift+Z` / `Ctrl+Y` (redo), `Ctrl+S` (save), and `Esc`
    /// (escape/close). Never intercepts `[`, `]`, or plain typing characters.
    boolean handleShortcutKey(int keycode, boolean ctrlDown, boolean shiftDown) {
        if (shortcutListener == null) {
            return false;
        }
        if (keycode == Input.Keys.ESCAPE && !ctrlDown) {
            shortcutListener.onEscape();
            return true;
        }
        if (!ctrlDown) {
            return false;
        }
        if (keycode == Input.Keys.Z) {
            if (shiftDown) {
                shortcutListener.onRedo();
            } else {
                shortcutListener.onUndo();
            }
            return true;
        }
        if (keycode == Input.Keys.Y) {
            shortcutListener.onRedo();
            return true;
        }
        if (keycode == Input.Keys.S) {
            shortcutListener.onSave();
            return true;
        }
        return false;
    }

    private static boolean isCtrlPressed() {
        if (Gdx.input == null) {
            return false;
        }
        return Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
                || (UIUtils.isMac && Gdx.input.isKeyPressed(Input.Keys.SYM));
    }

    private static boolean isShiftPressed() {
        if (Gdx.input == null) {
            return false;
        }
        return Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT);
    }

    /// Returns the bounded {@link ScrollPane} wrapping this text area.
    public ScrollPane getViewport() {
        return viewport;
    }

    /// Registers or clears the {@link ShortcutListener} invoked for editor shortcuts.
    public void setShortcutListener(ShortcutListener shortcutListener) {
        this.shortcutListener = shortcutListener;
    }

    /// Returns the active {@link ShortcutListener}, or {@code null} if unset.
    public ShortcutListener getShortcutListener() {
        return shortcutListener;
    }

    /// Programmatically restores text, caret position, and viewport scroll offset.
    void restoreContent(String text, int caret, float scrollY) {
        final String safeText = text == null ? "" : text;
        setText(safeText);
        setCursorPosition(caret);
        lastCaret = cursor;
        pendingScrollY = Math.max(0f, scrollY);
        hasPendingScrollY = true;
        if (viewport.getParent() == null && viewport.getWidth() > 0f && viewport.getHeight() > 0f) {
            viewport.validate();
            if (viewport.needsLayout()) {
                viewport.validate();
            }
        }
    }

    @Override
    protected void updateDisplayText() {
        super.updateDisplayText();
        invalidateHierarchy();
    }

    @Override
    public void setCursorPosition(int position) {
        final int clamped = Math.max(0, Math.min(position, getText().length()));
        super.setCursorPosition(clamped);
        // Fix 3: stock setCursorPosition alone does not refresh TextArea's wrapped cursor line.
        super.setSelection(cursor, cursor);
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        if (hasKeyboardFocus() && lastCaret != cursor) {
            hasPendingScrollY = false;
            viewport.validate();
            followCaret();
        }
    }

    /// Fix 2: measure wrapped line count from line zero before TextArea can scroll internally.
    private void measureLines(float width) {
        setWidth(width);
        final int savedCaret = cursor;
        cursor = 0;
        try {
            calculateOffsets();
        } finally {
            cursor = savedCaret;
        }
        final int needed = Math.max(MIN_ROWS, getLines());
        if (rows != needed) {
            rows = needed;
            setPrefRows(rows);
            invalidateHierarchy();
        }
        super.sizeChanged();
    }

    /// Fix 4: clamp viewport scrollY so the active cursor line remains visible.
    private void followCaret() {
        lastCaret = cursor;
        final Drawable background = getStyle().background;
        final float top = (background == null ? 0f : background.getTopHeight())
                + getCursorLine() * getStyleFontHeight();
        final float minScroll = top + getStyleFontHeight() - viewport.getHeight();
        viewport.setScrollY(MathUtils.clamp(
                viewport.getScrollY(),
                Math.min(minScroll, top),
                top));
        viewport.updateVisualScroll();
    }

    private float getStyleFontHeight() {
        return Math.max(1f, getStyle().font.getLineHeight());
    }

    private ScrollPane parentScrollPane() {
        // firstAscendant includes its receiver, so start from the viewport's parent.
        return viewport.getParent() == null
                ? null
                : viewport.getParent().firstAscendant(ScrollPane.class);
    }
}
