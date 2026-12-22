package net.wti.ui.quest.impl;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import java.util.function.Consumer;

/** The full field owns caret and selection. Its viewport can scroll without moving either. */
final class NoteTextArea extends TextArea {
    private static final int MIN_ROWS = 3, MAX_ROWS = 8;
    private final ScrollPane viewport;
    private int rows = MIN_ROWS;
    private int lastCaret = -1;
    private Consumer<Selection> selectionContext;

    NoteTextArea(String text, Skin skin) {
        super(text, skin);
        setPrefRows(MIN_ROWS);
        setHeight(getPrefHeight());
        viewport = new ScrollPane(this) {
            @Override public float getPrefHeight() {
                final Drawable background = NoteTextArea.this.getStyle().background;
                final float padding = background == null ? 0 : background.getTopHeight() + background.getBottomHeight();
                final float limit = MAX_ROWS * getStyleFontHeight() + padding;
                final ScrollPane board = boardPane();
                // Leave a full action row and breathing room in short windows.
                final float available = board == null ? limit : Math.max(80, board.getHeight() - 72);
                return Math.min(super.getPrefHeight(), Math.min(limit, available));
            }

            @Override public void layout() {
                measureLines(getWidth());
                super.layout();
                calculateOffsets();
                followCaret();
            }

            @Override protected void addScrollListener() {
                // Stock ScrollPane cancels even at the limit. Let the board handle excess motion.
                addListener(new InputListener() {
                    @Override public boolean scrolled(InputEvent event, float x, float y, float dx, float dy) {
                        final float before = getScrollY();
                        setScrollY(before + dy * getStyleFontHeight() * 2);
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
        viewport.setScrollingDisabled(true, false);
        viewport.setFlickScroll(false);
        viewport.setOverscroll(false, false);
        // Installed after TextArea's own input listener. Stop the handled press from bubbling
        // to the ScrollPane flick listener without cancelling it or adding another touch focus.
        addListener(new InputListener() {
            @Override public void enter(InputEvent event, float x, float y, int pointer, Actor from) {
                if (pointer == -1) {
                    mouseMoved(event, x, y);
                }
            }

            @Override public boolean mouseMoved(InputEvent event, float x, float y) {
                if (getStage() != null) {
                    getStage().setScrollFocus(viewport);
                    event.stop();
                }
                return false;
            }

            @Override public void exit(InputEvent event, float x, float y, int pointer, Actor to) {
                if (pointer == -1 && getStage() != null && getStage().getScrollFocus() == viewport) {
                    getStage().setScrollFocus(boardPane());
                }
            }

            @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (!isDisabled() && (button == Input.Buttons.LEFT || button == -1)) {
                    event.stop();
                }
                return false;
            }
        });
        addCaptureListener(new InputListener() {
            private Selection pressed;
            private Consumer<Selection> action;
            private int pointer = -1;
            private float startX, startY;

            @Override public boolean touchDown(InputEvent event, float x, float y, int id, int button) {
                if (pointer != -1) {
                    pressed = null;
                    return false;
                }
                if (button != Input.Buttons.RIGHT || selectionContext == null || isDisabled()
                        || getStage() == null) return false;
                final Selection snapshot = selection();
                if (snapshot == null) return false;
                pressed = snapshot;
                action = selectionContext;
                pointer = id;
                startX = x;
                startY = y;
                event.stop();
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int id) {
                if (id == pointer && (Math.abs(x - startX) > 12 || Math.abs(y - startY) > 12)) {
                    pressed = null;
                }
            }

            @Override public void touchUp(InputEvent event, float x, float y, int id, int button) {
                if (id != pointer || button != Input.Buttons.RIGHT) return;
                final Selection snapshot = pressed;
                final Consumer<Selection> callback = action;
                pointer = -1;
                pressed = null;
                action = null;
                event.stop();
                if (snapshot != null && !event.isTouchFocusCancel() && getStage() != null && !isDisabled()
                        && callback == selectionContext
                        && getStage().hit(event.getStageX(), event.getStageY(), true) == NoteTextArea.this
                        && snapshot.matches(selection())) {
                    callback.accept(snapshot);
                }
            }

            @Override public boolean keyDown(InputEvent event, int key) {
                if (selectionContext == null || isDisabled() || !hasKeyboardFocus()) return false;
                if (key != Input.Keys.MENU && !(key == Input.Keys.F10 && Gdx.input != null
                        && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                        || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT)))) return false;
                final Selection snapshot = selection();
                if (snapshot == null) return false;
                event.stop();
                selectionContext.accept(snapshot);
                return true;
            }
        });
    }

    /** The host may offer a context action for an exact selection; null leaves ordinary editor behavior. */
    void setSelectionContext(final Consumer<Selection> action) {
        selectionContext = action;
    }

    private Selection selection() {
        if (!hasSelection) return null;
        return snapshotSelection(getText(), getSelectionStart(), getCursorPosition());
    }

    static Selection snapshotSelection(String source, int anchor, int caret) {
        final int start = Math.min(anchor, caret);
        final int end = Math.max(anchor, caret);
        if (start < 0 || end <= start || end > source.length()
                || splitsPair(source, start) || splitsPair(source, end)) return null;
        return new Selection(source, start, end);
    }

    private static boolean splitsPair(String source, int at) {
        return at > 0 && at < source.length()
                && ((source.charAt(at - 1) == '\r' && source.charAt(at) == '\n')
                || (Character.isHighSurrogate(source.charAt(at - 1)) && Character.isLowSurrogate(source.charAt(at))));
    }

    /** A half-open UTF-16 range in the exact editor buffer, not a persisted document revision. */
    static final class Selection {
        final String source;
        final int start, end;

        Selection(String source, int start, int end) {
            this.source = source; this.start = start; this.end = end;
        }

        String text() { return source.substring(start, end); }

        private boolean matches(Selection other) {
            return other != null && start == other.start && end == other.end && source.equals(other.source);
        }
    }

    ScrollPane viewport() {
        return viewport;
    }

    private ScrollPane boardPane() {
        // firstAscendant includes its receiver, so start outside the editor's pane.
        return viewport.getParent() == null ? null : viewport.getParent().firstAscendant(ScrollPane.class);
    }

    @Override protected void updateDisplayText() {
        super.updateDisplayText();
        invalidateHierarchy();
    }

    @Override public void setCursorPosition(int position) {
        super.setCursorPosition(position);
        // Opening an existing note focuses it before placing the caret at its end.
        // The stock setter alone does not refresh TextArea's wrapped cursor line.
        super.setSelection(cursor, cursor);
    }

    private float getStyleFontHeight() {
        return getStyle().font.getLineHeight();
    }

    private void measureLines(float width) {
        // Measure with the stock word breaks, anchored at line zero. Otherwise TextArea
        // can scroll internally before the parent has sized it to the new line count.
        setWidth(width);
        final int caret = cursor;
        cursor = 0;
        try {
            calculateOffsets();
        } finally {
            cursor = caret;
        }
        final int needed = Math.max(MIN_ROWS, getLines());
        if (rows != needed) {
            rows = needed;
            setPrefRows(rows);
            invalidateHierarchy();
        }
        // Recalculate the cursor line against the final bounds, even for same-height edits.
        super.sizeChanged();
    }

    @Override public void act(float delta) {
        super.act(delta);
        if (hasKeyboardFocus() && lastCaret != cursor) {
            viewport.validate();
            followCaret();
        }
    }

    private void followCaret() {
        lastCaret = cursor;
        final Drawable background = getStyle().background;
        final float top = (background == null ? 0 : background.getTopHeight()) + getCursorLine() * getStyleFontHeight();
        viewport.setScrollY(MathUtils.clamp(viewport.getScrollY(), top + getStyleFontHeight() - viewport.getHeight(), top));
        viewport.updateVisualScroll();
    }
}
