package net.wti.ui.quest.impl;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Event;
import com.badlogic.gdx.scenes.scene2d.EventListener;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import net.wti.quest.api.ChecklistSnapshot;
import net.wti.ui.controls.focus.KeyboardFocusScope;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/// Optional trailing actors live in display slots, not in the Notes editor or a definition-key map.
final class ChecklistRowActions {
    private final Table owner;
    private final BooleanSupplier ready;
    private Map<Integer, Slot> displayed = new LinkedHashMap<>();
    private Map<Integer, Slot> previous;
    private ChecklistTreeView.RowActionFactory factory;
    private boolean wasReady;

    ChecklistRowActions(final Table owner, final BooleanSupplier ready) {
        this.owner = owner;
        this.ready = ready;
    }

    void beginLayout() {
        previous = displayed;
        displayed = new LinkedHashMap<>();
        if (factory != null) {
            // A Note row can be retained even when it moves to another display position.
            // Detach all old slots before mounting anything into those retained actors.
            previous.values().forEach(Slot::suspend);
        }
    }

    void finishLayout() {
        previous = null;
    }

    void heading(final ChecklistSnapshot.Entry entry, final Table heading) {
        final Cell<Actor> cell = heading.add((Actor) null).minSize(0).pad(0);
        show(-1, entry, actor -> put(heading, cell, actor));
    }

    void row(final int index, final ChecklistSnapshot.Entry entry, final Actor body, final Cell<Actor> cell) {
        show(index, entry, body instanceof ChecklistNoteRow ? ((ChecklistNoteRow) body)::trailingAction
                : new PlainSlot(body, cell));
    }

    private void show(final int index, final ChecklistSnapshot.Entry entry, final Consumer<Actor> mount) {
        final Slot next = new Slot(mount);
        displayed.put(index, next);
        if (factory != null) {
            final Slot prior = previous.get(index);
            if (prior != null && prior.entry == entry && prior.resolved == factory) {
                next.entry = entry;
                next.resolved = factory;
                next.attach(prior.binding);
            } else {
                next.resolve(entry);
            }
        }
    }

    void setFactory(final ChecklistTreeView.RowActionFactory next, final ChecklistSnapshot snapshot) {
        if (factory != next) {
            factory = next;
            refreshSlots(snapshot);
        }
    }

    void refresh(final ChecklistSnapshot snapshot) {
        if (factory != null) {
            refreshSlots(snapshot);
        }
    }

    private void refreshSlots(final ChecklistSnapshot snapshot) {
        if (snapshot != null) {
            displayed.forEach((index, slot) ->
                    slot.resolve(index == -1 ? snapshot.getRoot() : snapshot.getChildren().get(index)));
        }
    }

    /// An Enter press can start before or during a blocked interval. Neither may survive that interval.
    void updateReadiness() {
        final boolean now = ready.getAsBoolean();
        if (now == wasReady) {
            return;
        }
        wasReady = now;
        if (factory != null) {
            for (final Slot slot : displayed.values()) {
                if (slot.binding != null) {
                    if (now) {
                        KeyboardFocusScope.cancelActivationWithin(slot.binding.actor);
                    } else {
                        slot.binding.cancelGestures();
                    }
                }
            }
        }
    }

    boolean ownsFocus(final Actor focus) {
        if (factory != null && focus != null) {
            for (final Slot slot : displayed.values()) {
                if (slot.binding != null && focus.isDescendantOf(slot.binding.actor)) {
                    return true;
                }
            }
        }
        return false;
    }

    void retire() {
        if (factory != null) {
            displayed.values().forEach(Slot::release);
        }
        displayed.clear();
        factory = null;
    }

    private static void put(final Table parent, final Cell<Actor> cell, final Actor action) {
        cell.setActor(action).minSize(action == null ? 0 : 48).pad(0);
        parent.invalidateHierarchy();
    }

    private final class Slot {
        private final Consumer<Actor> mount;
        private ChecklistSnapshot.Entry entry;
        private ChecklistTreeView.RowActionFactory resolved;
        private Binding binding;

        private Slot(final Consumer<Actor> mount) {
            this.mount = mount;
        }

        private void resolve(final ChecklistSnapshot.Entry next) {
            if (entry == next && resolved == factory) {
                return;
            }
            final Stage stage = owner.getStage();
            final Actor focus = stage == null ? null : stage.getKeyboardFocus();
            final boolean follow = focus != null && binding != null && focus.isDescendantOf(binding.actor);
            final Binding old = disarm();
            entry = next;
            resolved = factory;
            final Binding replacement = create(next);
            if (replacement != null) {
                attach(replacement);
            } else if (old != null) {
                mount.accept(null);
            }
            if (follow && binding != null && binding.actor.getStage() == stage) {
                stage.setKeyboardFocus(binding.actor);
            }
        }

        private Binding create(final ChecklistSnapshot.Entry entry) {
            final Actor actor = factory == null ? null : factory.create(entry, owner.getSkin());
            if (actor == null || actor.getParent() != null || actor.getStage() != null) {
                return null;
            }
            for (final EventListener listener : actor.getCaptureListeners()) {
                if (listener instanceof Binding) {
                    return null; // An earlier binding's callbacks belong to that earlier row.
                }
            }
            return new Binding(actor);
        }

        private void attach(final Binding next) {
            binding = next;
            if (next != null) {
                mount.accept(next.actor);
                next.parent = next.actor.getParent();
                next.current = () -> binding == next && resolved == factory && previous == null && ready.getAsBoolean()
                        && next.actor.getStage() == owner.getStage() && next.actor.isDescendantOf(owner);
            }
        }

        private void suspend() {
            if (binding != null) {
                binding.current = null;
                binding.parent = null;
                binding.cancelGestures();
                mount.accept(null);
            }
        }

        private void release() {
            if (disarm() != null) {
                mount.accept(null);
            }
        }

        private Binding disarm() {
            final Binding old = binding;
            binding = null;
            if (old != null) {
                old.current = null;
                old.parent = null;
                old.cancelGestures();
            }
            return old;
        }
    }

    /// Keep the guard on a retired actor but drop its references to the live view.
    /// The standard keyboard activation also sends its synthetic clicks to ClickListeners.
    private static final class Binding extends ClickListener implements KeyboardFocusScope.ActivationGuard {
        private final Actor actor;
        private Group parent;
        private BooleanSupplier current;

        private Binding(final Actor actor) {
            this.actor = actor;
            actor.getCaptureListeners().insert(0, this);
        }

        /// Stage can deliver touch-up directly to a focused listener without going through Actor.fire.
        private void cancelGestures() {
            final Stage stage = actor.getStage();
            if (stage == null) {
                return;
            }
            KeyboardFocusScope.cancelActivationWithin(actor);
            final List<Actor> listenerActors = new ArrayList<>();
            collect(actor, listenerActors);
            for (final Actor listenerActor : listenerActors) {
                stage.cancelTouchFocus(listenerActor);
            }
        }

        private static void collect(final Actor actor, final List<Actor> actors) {
            actors.add(actor);
            if (actor instanceof Group) {
                for (final Actor child : ((Group) actor).getChildren()) {
                    collect(child, actors);
                }
            }
        }

        @Override public boolean allowsActivation() {
            return current != null && actor.getStage() != null && actor.getParent() == parent && current.getAsBoolean();
        }

        @Override public boolean handle(final Event event) {
            if ((event instanceof InputEvent || event instanceof ChangeListener.ChangeEvent) && !allowsActivation()) {
                event.cancel();
            }
            return false;
        }
    }

    /// Keep the existing row cell; a plain checkbox only has a wrapper while an action exists.
    private static final class PlainSlot implements Consumer<Actor> {
        private final Actor body;
        private final Cell<Actor> cell;
        private Table wrapper;
        private Cell<Actor> trailing;

        private PlainSlot(final Actor body, final Cell<Actor> cell) {
            this.body = body;
            this.cell = cell;
        }

        @Override public void accept(final Actor action) {
            final Stage stage = body.getStage();
            final boolean focused = stage != null && stage.getKeyboardFocus() == body;
            if (action == null && wrapper != null) {
                trailing.setActor(null);
                cell.setActor(body);
                trailing = null;
                wrapper = null;
            } else if (action != null && wrapper == null) {
                wrapper = new Table(cell.getTable().getSkin());
                cell.setActor(wrapper);
                wrapper.add(body).growX().minWidth(0).minHeight(48);
                trailing = wrapper.add(action).minSize(48);
            } else if (action != null) {
                put(wrapper, trailing, action);
            }
            cell.getTable().invalidateHierarchy();
            if (focused && body.getStage() == stage) {
                stage.setKeyboardFocus(body);
            }
        }
    }
}
