package net.wti.ui.controls.focus;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;

/**
 * Dispatches vertical wheel input within a single hover-focused viewport.
 * A registered surface owns that axis only while it has a current rendered range.
 * Reaching either end does not transfer the gesture to the outer viewport.
 */
public final class VerticalWheelScope implements AutoCloseable {

    private final ScrollPane viewport;
    private final Map<Actor, Surface> surfaces = new IdentityHashMap<>();
    private final FocusListener scrollFocus = new FocusListener() {
        @Override
        public void scrollFocusChanged(FocusEvent event, Actor actor, boolean focused) {
            // A nested ScrollPane asks for scroll focus on touchDown. Veto only that
            // transfer, leaving the actual click, keyboard focus and dragging alone.
            final Actor next = event.getRelatedActor();
            if (!focused && actor == viewport && next instanceof ScrollPane
                    && surfaces.containsKey(next) && next.isDescendantOf(viewport)) {
                event.cancel();
            }
        }
    };
    private final InputListener wheel = new InputListener() {
        @Override
        public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
            return route(event, amountX, amountY);
        }
    };

    /** Keep the outer viewport as scroll focus; use HoverScrollFocus on the viewport as usual. */
    public VerticalWheelScope(ScrollPane viewport) {
        this.viewport = Objects.requireNonNull(viewport, "viewport");
        viewport.addCaptureListener(wheel);
        viewport.addListener(scrollFocus);
    }

    /**
     * Register a clipped surface. Call the returned removal action when the view is disposed/replaced.
     * While registered, a nested ScrollPane cannot take scroll focus from the viewport,
     * even via an explicit Stage.setScrollFocus call.
     * Test rendered overflow, not cursor position or whether this particular delta can move the view.
     */
    public Runnable register(Actor actor, BooleanSupplier hasVerticalRange, DoubleConsumer scrollBy) {
        Objects.requireNonNull(actor, "actor");
        final Surface surface = new Surface(Objects.requireNonNull(hasVerticalRange, "hasVerticalRange"),
            Objects.requireNonNull(scrollBy, "scrollBy"));
        surfaces.put(actor, surface);
        return () -> surfaces.remove(actor, surface);
    }

    private boolean route(InputEvent event, float amountX, float amountY) {
        if (amountY == 0 || event.getStage() == null || event.getTarget() != viewport) {
            return false;
        }
        Actor hit = event.getStage().hit(event.getStageX(), event.getStageY(), true);
        if (hit == null || !hit.isDescendantOf(viewport)) {
            return false;
        }
        for (; hit != viewport; hit = hit.getParent()) {
            final Surface surface = surfaces.get(hit);
            if (surface == null || !surface.hasVerticalRange.getAsBoolean()) {
                continue;
            }
            surface.scrollBy.accept(amountY);
            if (amountX != 0 && viewport.isScrollX()) {
                // Forward the horizontal component to Scene2D. A vertical-only pane would
                // reinterpret that isolated component as vertical, so do not forward it there.
                event.setScrollAmountY(0);
                return false;
            }
            event.stop();
            return true;
        }
        return false;
    }

    @Override
    public void close() {
        viewport.removeCaptureListener(wheel);
        viewport.removeListener(scrollFocus);
        surfaces.clear();
    }

    private static final class Surface {
        private final BooleanSupplier hasVerticalRange;
        private final DoubleConsumer scrollBy;

        private Surface(BooleanSupplier hasVerticalRange, DoubleConsumer scrollBy) {
            this.hasVerticalRange = hasVerticalRange;
            this.scrollBy = scrollBy;
        }
    }
}
