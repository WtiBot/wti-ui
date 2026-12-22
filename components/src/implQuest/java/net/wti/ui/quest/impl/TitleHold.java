package net.wti.ui.quest.impl;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.utils.Timer;
import java.util.function.BooleanSupplier;

/** Holding the left button or a finger on an actor for 0.52 seconds, without moving more than 12 units. */
final class TitleHold {
    private TitleHold() {}

    /** A stale hold is ignored when the owner is no longer on screen. */
    static void attach(final Actor actor, final BooleanSupplier ready, final Runnable action) {
        actor.addListener(new InputListener() {
            private int pointer = -1;
            private float left, top;
            private Timer.Task hold;

            @Override public boolean touchDown(InputEvent event, float x, float y, int pressed, int button) {
                if (button != Input.Buttons.LEFT && button != -1) {
                    return false;
                }
                if (pointer != -1) {
                    stop();
                    return false;
                }
                pointer = pressed;
                left = x;
                top = y;
                hold = Timer.schedule(new Timer.Task() {
                    @Override public void run() {
                        if (hold != this) {
                            return;
                        }
                        final boolean active = pointer == pressed && actor.getStage() != null && ready.getAsBoolean();
                        stop();
                        if (active) {
                            action.run();
                        }
                    }
                }, .52f);
                return true;
            }

            @Override public void touchDragged(InputEvent event, float x, float y, int pressed) {
                if (pressed == pointer && (Math.abs(x - left) > 12 || Math.abs(y - top) > 12)) {
                    stop();
                }
            }

            @Override public void touchUp(InputEvent event, float x, float y, int pressed, int button) {
                if (pressed == pointer || event.isTouchFocusCancel()) {
                    stop();
                }
            }

            private void stop() {
                pointer = -1;
                if (hold != null) {
                    hold.cancel();
                    hold = null;
                }
            }
        });
    }
}
