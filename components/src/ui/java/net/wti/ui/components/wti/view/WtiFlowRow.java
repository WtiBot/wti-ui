package net.wti.ui.components.wti.view;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;
import com.badlogic.gdx.utils.SnapshotArray;

/// A row of mixed-style pieces that wraps to its width like a paragraph.
///
/// Scene2D's Label wraps but holds one font; a wti-lang row mixes bold, italic, code, links
/// and embed labels, each its own style and each its own tap target. This group lays its
/// {@link WtiFlowPiece} children left to right and starts a new line when the next word
/// would pass the right edge, so nothing is ever wider than the page.
///
/// Like a wrapping Label it has no preferred width, and its preferred height follows its
/// current width; when a width change moves that height, it asks its parent to lay out again.
final class WtiFlowRow extends WidgetGroup {

    private float prefHeight = -1;
    private float lastLayoutWidth = -1;

    WtiFlowRow() {
        setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.childrenOnly);
    }

    @Override
    public float getPrefWidth() {
        return 0;
    }

    @Override
    public float getMinWidth() {
        return 0;
    }

    @Override
    public float getPrefHeight() {
        if (prefHeight < 0 || lastLayoutWidth != getWidth()) {
            prefHeight = place(getWidth(), false);
            lastLayoutWidth = getWidth();
        }
        return prefHeight;
    }

    @Override
    public void layout() {
        final float height = place(getWidth(), true);
        if (height != prefHeight) {
            prefHeight = height;
            lastLayoutWidth = getWidth();
            invalidateHierarchy();
        }
    }

    /// Flows the pieces into lines no wider than `width` (or one line when width is 0, as on
    /// the first measuring pass) and returns the total height. When `apply` is set, moves the
    /// pieces into place, top line first (Scene2D's y grows upward).
    private float place(float width, boolean apply) {
        final SnapshotArray<Actor> children = getChildren();
        final float limit = width <= 0 ? Float.MAX_VALUE : width;
        float total = 0;
        int lineStart = 0;
        while (lineStart < children.size) {
            float x = 0;
            float lineHeight = 0;
            int lineEnd = lineStart;
            while (lineEnd < children.size) {
                final WtiFlowPiece piece = (WtiFlowPiece) children.get(lineEnd);
                final float w = piece.getPrefWidth();
                // Trailing spaces may hang past the edge; the word itself may not, except when
                // it is the first on its line (an over-long word gets its own line).
                if (lineEnd > lineStart && x + w - piece.getTrailingSpace() > limit) {
                    break;
                }
                x += w;
                lineHeight = Math.max(lineHeight, piece.getPrefHeight());
                lineEnd++;
            }
            if (apply) {
                float px = 0;
                for (int i = lineStart; i < lineEnd; i++) {
                    final WtiFlowPiece piece = (WtiFlowPiece) children.get(i);
                    final float w = Math.min(piece.getPrefWidth(), Math.max(0, limit - px + piece.getTrailingSpace()));
                    // Bottom-align pieces on a line so mixed sizes share a baseline closely.
                    piece.setBounds(px, getHeight() - total - lineHeight, w, piece.getPrefHeight());
                    piece.validate();
                    px += piece.getPrefWidth();
                }
            }
            total += lineHeight;
            lineStart = lineEnd;
        }
        return total;
    }
}
