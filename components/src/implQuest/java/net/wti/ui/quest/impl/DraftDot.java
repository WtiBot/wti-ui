package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;

/** Yellowish brown while the field has changes that are not kept yet, green just after they are, else absent. */
final class DraftDot extends Image {
    static final Color CHANGED = new Color(.80f, .60f, .20f, 1f);
    static final Color KEPT = new Color(.35f, .80f, .40f, 1f);
    /** Seconds the green dot stays, the last one of them fading. */
    private static final float SHOWN = 3;
    private boolean changed;
    private float left;

    DraftDot(final Skin skin) {
        super(NoteToolbarIcon.drawable(skin, NoteToolbarIcon.Kind.DOT));
        setName("quest-note-dot");
        setTouchable(Touchable.disabled);
        hide();
    }

    void changed() {
        changed = true;
        left = 0;
        setColor(CHANGED);
    }

    /** Only answers a change: a draft that was merely read back is not freshly saved. */
    void kept() {
        if (changed) {
            changed = false;
            left = SHOWN;
            setColor(KEPT);
        }
    }

    /** The field matches what is stored. A green dot still finishes. */
    void settle() {
        changed = false;
        if (left <= 0) {
            getColor().a = 0;
        }
    }

    /** Discarded, or something needs reading instead. */
    void hide() {
        left = 0;
        settle();
    }

    @Override public void act(final float delta) {
        super.act(delta);
        if (left > 0) {
            left = Math.max(0, left - delta);
            getColor().a = Math.min(1, left);
        }
    }
}
