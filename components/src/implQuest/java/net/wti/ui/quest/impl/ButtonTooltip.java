package net.wti.ui.quest.impl;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Container;
import com.badlogic.gdx.scenes.scene2d.ui.Tooltip;

/**
 * A tooltip that opens beside its button instead of at the pointer: left edges line up, and the box sits
 * just above or just below the button, growing away from it. Scene2D's own placing sets the container
 * origin for the pointer position, so the origin is reset here after every placement.
 */
public final class ButtonTooltip<T extends Actor> extends Tooltip<T> {
    private final boolean preferAbove;

    public ButtonTooltip(final T contents, final boolean preferAbove) {
        super(contents);
        this.preferAbove = preferAbove;
    }

    /** Show at the button for keyboard focus, where there is no pointer. */
    public void showAtFocus(final Actor actor) {
        if (actor == null || actor.getStage() == null) {
            return;
        }
        final InputEvent anchor = new InputEvent();
        anchor.setListenerActor(actor);
        super.enter(anchor, actor.getWidth() / 2, actor.getHeight() / 2, -1, null);
        place(this, actor, preferAbove);
    }

    @Override public void enter(final InputEvent event, final float x, final float y, final int pointer, final Actor from) {
        super.enter(event, x, y, pointer, from);
        if (pointer == -1) {
            place(this, event.getListenerActor(), preferAbove);
        }
    }

    @Override public boolean mouseMoved(final InputEvent event, final float x, final float y) {
        final boolean handled = super.mouseMoved(event, x, y);
        place(this, event.getListenerActor(), preferAbove);
        return handled;
    }

    /** Shared by every tooltip that opens from a button. Needs the container already sized by Scene2D. */
    static void place(final Tooltip<?> tip, final Actor button, final boolean preferAbove) {
        place(tip, button, preferAbove, false);
    }

    /** As above, but centred on a narrow button instead of starting at its left edge. */
    static void place(final Tooltip<?> tip, final Actor button, final boolean preferAbove, final boolean centred) {
        if (button == null || button.getStage() == null) {
            return;
        }
        final Stage stage = button.getStage();
        final Container<?> box = tip.getContainer();
        final float gap = tip.getManager().edgeDistance;
        final float width = box.getWidth(), height = box.getHeight();
        final Vector2 low = button.localToStageCoordinates(new Vector2());
        final float top = button.localToStageCoordinates(new Vector2(0, button.getHeight())).y;

        final float right = button.localToStageCoordinates(new Vector2(button.getWidth(), 0)).x;
        final float wanted = centred ? (low.x + right - width) / 2 : low.x;
        final float x = Math.max(0, Math.min(wanted, stage.getWidth() - gap - width));
        final float aboveY = top + gap;
        final float belowY = low.y - gap - height;
        final boolean fitsAbove = aboveY + height <= stage.getHeight() - gap;
        final boolean fitsBelow = belowY >= gap;
        final boolean above = preferAbove ? fitsAbove || !fitsBelow : !fitsBelow && fitsAbove;
        final float y = MathUtils.clamp(above ? aboveY : belowY, 0, Math.max(0, stage.getHeight() - height));
        box.setPosition(x, y);
        box.setOrigin(MathUtils.clamp(low.x - x, 0, width), above ? 0 : height);
    }
}
