package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.ui.WidgetGroup;

/// Smooth cubic ease-out vertical height wrapper for an opening {@link WtiSectionEditorBox}.
///
/// Clips content cleanly during its short 140ms expand animation and snaps to exact layout
/// height as soon as complete, avoiding any permanent overhead while typing.
public final class WtiAnimatedCollapseBox extends WidgetGroup {

    private static final float OPEN_DURATION_SECONDS = 0.14f;
    private static final float CLOSE_DURATION_SECONDS = 0.11f;

    private final WtiSectionEditorBox content;
    private float progress = 1f;
    private boolean animating;
    private boolean closing;
    private Runnable onCloseFinished;

    public WtiAnimatedCollapseBox(WtiSectionEditorBox content, boolean animateOpen) {
        this.content = content;
        addActor(content);
        if (animateOpen) {
            this.progress = 0.12f;
            this.animating = true;
        }
    }

    public WtiSectionEditorBox getContent() {
        return content;
    }

    public void triggerOpenAnimation() {
        this.closing = false;
        this.onCloseFinished = null;
        this.progress = 0.12f;
        this.animating = true;
        invalidateHierarchy();
    }

    public void animateClose(Runnable onFinished) {
        this.closing = true;
        this.onCloseFinished = onFinished;
        this.progress = 1f;
        this.animating = true;
        invalidateHierarchy();
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        if (!animating || delta <= 0f) {
            return;
        }
        if (closing) {
            progress = Math.max(0f, progress - delta / CLOSE_DURATION_SECONDS);
            if (progress <= 0f) {
                progress = 0f;
                animating = false;
                closing = false;
                final Runnable cb = onCloseFinished;
                onCloseFinished = null;
                invalidateHierarchy();
                if (cb != null) {
                    cb.run();
                }
                return;
            }
        } else {
            progress = Math.min(1f, progress + delta / OPEN_DURATION_SECONDS);
            if (progress >= 1f) {
                progress = 1f;
                animating = false;
            }
        }
        invalidateHierarchy();
    }

    @Override
    public float getPrefWidth() {
        return content.getPrefWidth();
    }

    @Override
    public float getPrefHeight() {
        final float target = content.getPrefHeight();
        if (!animating) {
            return target;
        }
        final float eased = easeOutCubic(progress);
        return Math.max(1f, target * eased);
    }

    @Override
    public void layout() {
        final float w = getWidth();
        final float fullH = content.getPrefHeight();
        content.setBounds(0f, getHeight() - fullH, w, fullH);
        content.validate();
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        if (!animating) {
            super.draw(batch, parentAlpha);
            return;
        }
        if (clipBegin(getX(), getY(), getWidth(), getHeight())) {
            super.draw(batch, parentAlpha * Math.min(1f, 0.35f + 0.65f * progress));
            clipEnd();
        }
    }

    private static float easeOutCubic(float t) {
        final float inv = 1f - t;
        return 1f - inv * inv * inv;
    }
}
