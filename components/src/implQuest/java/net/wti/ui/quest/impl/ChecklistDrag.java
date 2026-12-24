package net.wti.ui.quest.impl;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Dragging a quest by its title. The upper part of a row drops before it, the lower part after it and the
 * middle inside it. Below the last row of a branch, moving left steps out of the branch, and so does the empty
 * space under a goal, whose quests end above it. Nothing moves until
 * the host has saved the drop and the board is read again.
 */
final class ChecklistDrag extends InputListener {
    /** One displayed quest. Keys are definition keys; the parent of a top-level quest is null. */
    static final class Row {
        final String quest, parent;
        final int depth;
        final Actor actor;
        float left, top, bottom;
        /** The first quest inside, also while this one is folded; null when it has none. */
        String first;

        Row(final String quest, final String parent, final int depth, final Actor actor) {
            this.quest = quest;
            this.parent = parent;
            this.depth = depth;
            this.actor = actor;
        }

        Row at(final float left, final float top, final float bottom) {
            this.left = left;
            this.top = top;
            this.bottom = bottom;
            return this;
        }
    }

    static final class Drop {
        /** The sibling to stand before; null for last. */
        final String parent, before;
        /** The row the mark belongs to, and whether it is a box around that row or a line. */
        final Row row;
        final boolean inside;
        final float left, line;

        Drop(final String parent, final String before, final Row row, final boolean inside, final float left, final float line) {
            this.parent = parent;
            this.before = before;
            this.row = row;
            this.inside = inside;
            this.left = left;
            this.line = line;
        }
    }

    // Less than the distance at which the surrounding scroll pane starts to pan.
    private static final float START = 8;
    private static final float EDGE = 40, SPEED = 370;
    /** More than the gap between two rows of a goal, less than the space under one. */
    private static final float UNDER = 12;
    private final ChecklistTreeView tree;
    private final Drawable mark;
    private final Vector2 start = new Vector2(), stage = new Vector2(), point = new Vector2();
    private String pressed;
    private Actor faded;
    private boolean dragging;
    private Drop drop;
    /** The place under the pointer when the host would not save a drop there. */
    private Drop refused;

    ChecklistDrag(final ChecklistTreeView tree, final Drawable mark) {
        this.tree = tree;
        this.mark = mark;
    }

    boolean isDragging() { return dragging; }

    @Override public boolean touchDown(final InputEvent event, final float x, final float y, final int pointer, final int button) {
        if (pointer != 0 || button != Input.Buttons.LEFT || pressed != null) {
            return false;
        }
        pressed = titleOf(event.getTarget());
        start.set(x, y);
        stage.set(event.getStageX(), event.getStageY());
        return pressed != null;
    }

    private String titleOf(final Actor target) {
        for (Actor actor = target; actor != null && actor != tree; actor = actor.getParent()) {
            final String name = actor.getName();
            if (name == null) {
                continue;
            }
            if (name.startsWith("open:task:")) {
                return name.substring("open:task:".length());
            }
            if (name.startsWith("goal:")) {
                return name.substring("goal:".length());
            }
        }
        return null;
    }

    @Override public void touchDragged(final InputEvent event, final float x, final float y, final int pointer) {
        if (pressed == null || pointer != 0) {
            return;
        }
        stage.set(event.getStageX(), event.getStageY());
        if (!dragging) {
            if (start.dst2(x, y) < START * START) {
                return;
            }
            final Row row = find(tree.dragRows(), pressed);
            if (row == null || !tree.mayDrag()) {
                pressed = null;
                return;
            }
            dragging = true;
            // The press must not also open, fold, rename or scroll.
            event.getStage().cancelTouchFocusExcept(this, tree);
            faded = row.actor;
            faded.getColor().a = .45f;
        }
        aim();
    }

    @Override public void touchUp(final InputEvent event, final float x, final float y, final int pointer, final int button) {
        if (pointer != 0) {
            return;
        }
        final String quest = pressed;
        final boolean dropped = dragging && !event.isTouchFocusCancel();
        if (dropped) {
            stage.set(event.getStageX(), event.getStageY());
            aim();
        }
        final Drop target = dropped ? drop : null;
        final Drop blocked = dropped ? refused : null;
        final Row row = target == null ? null : find(tree.dragRows(), quest);
        cancel();
        if (row != null) {
            tree.dropped(quest, row.parent, target.parent, target.before);
        }
        final Row kept = blocked == null ? null : find(tree.dragRows(), quest);
        if (kept != null) {
            tree.refused(quest, kept.parent, blocked.parent);
        }
    }

    void cancel() {
        if (faded != null) {
            faded.getColor().a = 1;
        }
        faded = null;
        pressed = null;
        dragging = false;
        drop = refused = null;
    }

    private void aim() {
        final List<Row> rows = tree.dragRows();
        final Row row = find(rows, pressed);
        if (row == null) {
            drop = refused = null;
            return;
        }
        measure(rows);
        tree.stageToLocalCoordinates(point.set(stage));
        // Compare levels from where the row itself starts, not from where its title was grabbed.
        final Drop found = target(rows, pressed, row.left + point.x - start.x, point.y);
        final boolean allowed = found != null && tree.allows(pressed, row.parent, found.parent);
        drop = allowed ? found : null;
        refused = allowed ? null : found;
    }

    private void measure(final List<Row> rows) {
        for (final Row row : rows) {
            final Vector2 low = row.actor.localToAscendantCoordinates(tree, new Vector2());
            row.at(low.x, low.y + row.actor.getHeight(), low.y);
        }
    }

    /** Scrolls near the top and bottom of the view, so a drop can be further away than one screen. */
    void act(final float delta) {
        if (!dragging) {
            return;
        }
        if (tree.getStage() == null) {
            cancel();
            return;
        }
        final ScrollPane pane = ChecklistTreeView.ancestorPane(tree);
        if (pane != null) {
            pane.stageToLocalCoordinates(point.set(stage));
            final float step = point.y > pane.getHeight() - EDGE ? -SPEED : point.y < EDGE ? SPEED : 0;
            if (step != 0) {
                pane.setScrollY(Math.max(0, Math.min(pane.getMaxY(), pane.getScrollY() + step * delta)));
                pane.updateVisualScroll();
                pane.validate();
            }
        }
        aim();
    }

    void draw(final Batch batch, final float x, final float y, final float width) {
        if (drop == null || mark == null) {
            return;
        }
        if (!drop.inside) {
            mark.draw(batch, x + drop.left, y + drop.line - 1, width - drop.left, 2);
            return;
        }
        final Row row = drop.row;
        final float wide = row.actor.getWidth(), high = row.top - row.bottom;
        mark.draw(batch, x + row.left, y + row.bottom, wide, 1);
        mark.draw(batch, x + row.left, y + row.top - 1, wide, 1);
        mark.draw(batch, x + row.left, y + row.bottom, 1, high);
        mark.draw(batch, x + row.left + wide - 1, y + row.bottom, 1, high);
    }

    static Row find(final List<Row> rows, final String quest) {
        for (final Row row : rows) {
            if (row.quest.equals(quest)) {
                return row;
            }
        }
        return null;
    }

    /** Rows are in display order with a parent before its children. Null when the drop would change nothing. */
    static Drop target(final List<Row> rows, final String quest, final float x, final float y) {
        final Row dragged = find(rows, quest);
        if (dragged == null) {
            return null;
        }
        final int from = rows.indexOf(dragged), end = after(rows, from);
        int at = 0;
        while (at + 1 < rows.size() && y < rows.get(at + 1).top) {
            at++;
        }
        final Row row = rows.get(at);
        final boolean under = y < row.bottom - UNDER;
        if (at >= from && at < end && !(under && at == end - 1)) {
            return null;
        }
        final float share = (row.top - y) / Math.max(1, row.top - row.bottom);
        final Drop drop;
        if (share < .3f) {
            drop = new Drop(row.parent, row.quest, row, false, row.left, row.top);
        } else if (share <= .7f) {
            // Dropped on the title, so it stands right below it (James, playtest pt5).
            drop = new Drop(row.quest, row.first, row, true, row.left, row.bottom);
        } else {
            drop = below(rows, at, from, end, under ? Float.NEGATIVE_INFINITY : x);
        }
        final Row next = sibling(rows, from, -1, -1);
        final String stays = next == null ? null : next.quest;
        final String before = quest.equals(drop.before) ? stays : drop.before;
        if (Objects.equals(drop.parent, dragged.parent) && Objects.equals(before, stays)) {
            return null;
        }
        return Objects.equals(before, drop.before) ? drop
                : new Drop(drop.parent, before, drop.row, drop.inside, drop.left, drop.line);
    }

    private static Drop below(final List<Row> rows, final int at, final int from, final int end, final float x) {
        final Row row = rows.get(at);
        // The dragged branch is leaving, so it does not separate its neighbours.
        final int following = at + 1 == from ? end : at + 1;
        final Row next = following < rows.size() ? rows.get(following) : null;
        if (next != null && next.depth > row.depth) {
            return new Drop(row.quest, next.quest, row, false, next.left, row.bottom);
        }
        final Row dragged = rows.get(from);
        if (at + 1 == from && row.quest.equals(dragged.parent) && x >= dragged.left) {
            // An only child pressed against its parent has not left it.
            return new Drop(row.quest, null, row, false, dragged.left, row.bottom);
        }
        final int floor = next == null ? 0 : next.depth;
        int chosen = at;
        while (rows.get(chosen).depth > floor && x < rows.get(chosen).left) {
            chosen = rows.indexOf(find(rows, rows.get(chosen).parent));
        }
        final Row beside = rows.get(chosen);
        final Row before = sibling(rows, chosen, from, end);
        return new Drop(beside.parent, before == null ? null : before.quest, row, false, beside.left, row.bottom);
    }

    /** The index after everything below a row. */
    private static int after(final List<Row> rows, final int index) {
        int end = index + 1;
        while (end < rows.size() && rows.get(end).depth > rows.get(index).depth) {
            end++;
        }
        return end;
    }

    private static Row sibling(final List<Row> rows, final int index, final int from, final int end) {
        int next = after(rows, index);
        if (next == from) {
            next = end;
        }
        return next < rows.size() && rows.get(next).depth == rows.get(index).depth ? rows.get(next) : null;
    }

    static boolean within(final Actor actor, final Group tree) {
        return actor != null && actor.getStage() != null && actor.isDescendantOf(tree);
    }
}
