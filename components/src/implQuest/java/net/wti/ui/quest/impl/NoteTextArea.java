package net.wti.ui.quest.impl;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/** The full field owns caret and selection. Its viewport can scroll without moving either. */
final class NoteTextArea extends TextArea {
    private static final int MIN_ROWS = 3, MAX_ROWS = 8;
    private final ScrollPane viewport;
    private int rows = MIN_ROWS;
    private int lastCaret = -1;
    private int minRows = MIN_ROWS;

    NoteTextArea(String text, Skin skin) {
        super("", QuestFieldStyle.comment(skin));
        // Source storage must not silently drop characters absent from the current font.
        setOnlyFontChars(false);
        setText(text);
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
    }

    /** An idle empty field is one line; it takes its usual height back once in use. */
    void setCollapsed(final boolean collapsed) {
        final int next = collapsed ? 1 : MIN_ROWS;
        if (minRows == next) return;
        minRows = next;
        viewport.invalidateHierarchy();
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
        final int needed = Math.max(minRows, getLines());
        if (rows != needed) {
            rows = needed;
            setPrefRows(rows);
            invalidateHierarchy();
        }
        // Recalculate the cursor line against the final bounds, even for same-height edits.
        super.sizeChanged();
    }

    /** The one-line field keeps its prompt, in the same place, while it waits, focused, for the next comment. */
    @Override public void draw(final Batch batch, final float parentAlpha) {
        super.draw(batch, parentAlpha);
        final String prompt = getMessageText();
        if (minRows != 1 || prompt == null || !hasKeyboardFocus() || isDisabled() || !getText().isEmpty()) return;
        final TextFieldStyle style = getStyle();
        final BitmapFont font = style.messageFont == null ? style.font : style.messageFont;
        final Color color = style.messageFontColor;
        // Other fields and labels draw with this same font.
        final Color before = new Color(font.getColor());
        if (color == null) font.setColor(.7f, .7f, .7f, getColor().a * parentAlpha);
        else font.setColor(color.r, color.g, color.b, color.a * getColor().a * parentAlpha);
        final Drawable background = style.background;
        final float left = background == null ? 0 : background.getLeftWidth();
        final float right = background == null ? 0 : background.getRightWidth();
        drawMessageText(batch, font, getX() + left, getY() + getTextY(font, background), getWidth() - left - right);
        font.setColor(before);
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
