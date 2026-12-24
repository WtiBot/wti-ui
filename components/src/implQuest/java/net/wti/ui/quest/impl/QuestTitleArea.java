package net.wti.ui.quest.impl;

import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;

/** One title, wrapped the way its label is, and as tall as its lines. It never takes a line break. */
public final class QuestTitleArea extends TextArea {
    private int rows = 1;

    public QuestTitleArea(final Skin skin) {
        super("", QuestFieldStyle.title(skin));
        writeEnters = false;
        setPrefRows(rows);
    }

    @Override public void layout() {
        super.layout();
        // Measure from line zero, or the area scrolls inside itself before its row has grown.
        final int caret = cursor;
        cursor = 0;
        try {
            calculateOffsets();
        } finally {
            cursor = caret;
        }
        final int needed = Math.max(1, getLines());
        if (rows != needed) {
            rows = needed;
            setPrefRows(rows);
            invalidateHierarchy();
        }
        super.sizeChanged();
    }

    @Override protected void updateDisplayText() {
        super.updateDisplayText();
        invalidateHierarchy();
    }
}
