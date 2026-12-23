package net.wti.ui.quest.impl;

import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;

/** Blinks while something is being kept or read, and is gone when it is done. */
final class BusyDot extends Image {
    /** A local save takes a few milliseconds; shorter than this nobody sees it. */
    private static final float SHOWN = .6f;
    private boolean busy;
    private float left, phase;

    BusyDot(final Skin skin) {
        super(NoteToolbarIcon.drawable(skin, NoteToolbarIcon.Kind.DOT));
        setName("quest-note-busy");
        setTouchable(Touchable.disabled);
        getColor().a = 0;
    }

    void busy(final boolean value) {
        if (value && !busy) {
            if (left <= 0) {
                phase = 0;
            }
            left = SHOWN;
            getColor().a = 1;
        }
        busy = value;
    }

    /** Something needs reading instead, so do not finish the blink. */
    void stop() {
        busy = false;
        left = 0;
        getColor().a = 0;
    }

    boolean isShown() {
        return busy || left > 0;
    }

    @Override public void act(final float delta) {
        super.act(delta);
        if (left > 0) {
            left -= delta;
        }
        phase += delta;
        // One blink takes .6 seconds, so even the shortest save shows a whole one.
        getColor().a = isShown() ? .25f + .75f * (float) Math.abs(Math.cos(phase * Math.PI / SHOWN)) : 0;
    }
}
