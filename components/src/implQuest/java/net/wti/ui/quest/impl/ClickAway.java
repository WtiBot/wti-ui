package net.wti.ui.quest.impl;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import java.util.function.BooleanSupplier;

/**
 * Hears a complete click outside one editor, wherever it lands, without taking it from what was clicked.
 * A drag or a scroll is not a click. Added to the stage as a capture listener, it removes itself once the editor is gone.
 */
public final class ClickAway extends InputListener {
    private static final float SLOP = 12;
    private final Actor[] editor;
    private final BooleanSupplier open;
    private final Runnable then;
    private final Vector2 pressed = new Vector2();

    /** The editor may stand in several places, such as a field and its buttons elsewhere in the row. */
    public ClickAway(final BooleanSupplier open, final Runnable then, final Actor... editor) {
        this.open = open;
        this.then = then;
        this.editor = editor;
    }

    @Override public boolean touchDown(final InputEvent event, final float x, final float y, final int pointer,
                                       final int button) {
        if (!open.getAsBoolean()) {
            event.getStage().removeCaptureListener(this);
            return false;
        }
        if (pointer != 0) return false;
        for (final Actor part : editor) {
            if (part != null && event.getTarget().isDescendantOf(part)) return false;
        }
        pressed.set(event.getStageX(), event.getStageY());
        return true;
    }

    @Override public void touchUp(final InputEvent event, final float x, final float y, final int pointer,
                                  final int button) {
        if (event.isTouchFocusCancel() || pressed.dst(event.getStageX(), event.getStageY()) > SLOP) return;
        then.run();
    }
}
