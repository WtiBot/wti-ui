package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.Disableable;
import com.badlogic.gdx.scenes.scene2d.utils.Layout;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import net.wti.quest.api.ChecklistSnapshot;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Stable goal cards with direct completion checkboxes. Expansion is local view state only.
 * Callers supply acknowledged snapshots; a click never optimistically checks a task. */
public final class ChecklistTreeView extends Table {
    private final Map<String, ChecklistGoalView> goals = new LinkedHashMap<>();
    public interface Notes {
        default boolean supportsDurableDrafts() { return false; }
        default void loadDraft(String root, String member, Consumer<NoteDraft> done) { done.accept(NoteDraft.unavailable()); }
        default void storeDraft(String root, String member, NoteDraft draft, Consumer<NoteDraft> done) { done.accept(NoteDraft.unavailable()); }
        default void clearDraft(String root, String member, String exactVersion, Consumer<NoteDraft> done) { done.accept(NoteDraft.unavailable()); }
        /** A switch was refused to protect unsaved input. Never passes note contents or IDs. */
        default void switchBlocked() {}
        /** Optional local preview beside the raw saved note. Return null to keep the usual row. */
        default Actor savedNotePreview(String rootKey, String memberId, NoteItem item, Skin skin) {
            return null;
        }
        /// Optional saved-note editor actor factory capability on a {@link Notes} host.
        /// Hosts that do not implement this interface (or return null) keep the built-in NoteTextArea unchanged.
        interface SavedNoteEditorFactory {
            /// Creates a handle for one open saved-note edit session, or returns null to use NoteTextArea.
            SavedNoteEditor createSavedNoteEditor(String rootKey, String memberId, NoteItem item,
                                                  String initialText, int initialCursor, Skin skin,
                                                  SavedNoteEditorCallbacks callbacks);
        }
        /// Platform-neutral handle for one mounted saved-note editor actor inside a single row edit.
        interface SavedNoteEditor {
            /// Scene2D actor mounted in the row's saved-note edit slot. Never cast to TextArea.
            Actor actor();

            /// Exact current text held by this editor.
            String text();

            /// Current caret offset for session resume on Escape; defaults to the end of text.
            default int cursorPosition() {
                final String value = text();
                return value == null ? 0 : value.length();
            }

            /// Actor inside {@link #actor()} that receives keyboard focus; defaults to {@link #actor()}.
            default Actor focusTarget() {
                return actor();
            }

            /// Places keyboard focus in this editor on the given stage; defaults to focusing {@link #focusTarget()}.
            default void focus(Stage stage) {
                final Actor target = focusTarget();
                if (stage != null && target != null) {
                    stage.setKeyboardFocus(target);
                }
            }

            /// Disables or re-enables editing while saving, confirming deletion, or recovering.
            default void setDisabled(boolean disabled) {
                final Actor target = focusTarget();
                if (target instanceof Disableable) {
                    ((Disableable) target).setDisabled(disabled);
                }
            }

            /// Optional cleanup invoked at most once after the editor is detached on save, cancel, escape, or close.
            default void dispose() {}
        }
        /// Scoped callbacks from one active {@link SavedNoteEditor} back into its owning row.
        interface SavedNoteEditorCallbacks {
            /// Notifies the row that the editor's text changed (for example, to clear a stale edit warning).
            void changed();

            /// Triggers the owning row's single Save action (for example, on Ctrl+S). Never a second persistence path.
            void requestSave();

            /// Triggers normal Escape handling (retain session draft if changed, otherwise cancel).
            void requestEscape();

            /// Triggers explicit Cancel (discard session draft and close the edit).
            void requestCancel();
        }
        void load(String rootKey, String memberId, Consumer<NoteResult> done);
        void append(String rootKey, String memberId, long revision, String id, String text, Consumer<NoteResult> done);
        void change(String rootKey,String memberId,long revision,String id,String target,String text,boolean delete,Consumer<NoteResult> done);
    }
    /** A host that can keep comments on a top-level quest too, and count them without opening any. */
    public interface CommentSummary {
        /** The member a top-level quest's own comments are kept under. */
        String rootMember();
        /** Members by root key. Answers with the ones that have comments; a missing answer changes nothing. */
        void counts(Map<String, List<String>> members, Consumer<Map<String, Map<String, Integer>>> done);
    }
    /** A host that knows an address others can open for a quest. */
    public interface QuestLinks {
        /** Null when this quest has no address yet; the button then stays disabled. */
        String link(String root, String member);
    }
    /** A host that can turn a saved comment into a quest inside the quest it was written on. */
    public interface CommentPromotion {
        boolean canPromote(String root, String member);
        /** Answers with the comments left and the comment's id as the operation, or with an error. The comment
         * goes only after its text is safe in the new quest. Revision -409 or -2 means the list must be read again. */
        void promote(String root, String member, NoteItem comment, Consumer<NoteResult> done);
    }
    /** A host that can save a new place for a quest. Keys are definition keys; a null parent is the top level. */
    public interface Arranger {
        /** False where a drop could not be saved, so the drag never offers it. */
        boolean allows(String quest, String parent, String newParent);
        /** {@code before} is the new sibling after it, or null for last. The view changes with the next snapshots. */
        void move(String quest, String parent, String newParent, String before);
        /** The quest was dropped where {@link #allows} said no, so the host can say why. */
        default void refused(String quest, String parent, String newParent) {}
    }
    /** Host explicitly enrolled in machine-local draft I/O. Legacy Notes never touches the draft port. */
    public interface DurableNotes extends Notes {}
    /** Optional trailing ordinary row action factory supplied by a host surface.
     * Receives the exact currently bound entry and skin. Return a fresh, unparented Actor or null.
     * The row guards Scene2D input/change events while detached, superseded or waiting. The host
     * still owns the authority and lifetime of any action it initiates. */
    @FunctionalInterface
    public interface RowActionFactory {
        Actor create(ChecklistSnapshot.Entry entry, Skin skin);
    }
    /** Local, unpublished composer text; UUID version names one exact edit, not a server revision. */
    public static final class NoteDraft {
        public final String version, text, attemptId, attemptText, error;
        public NoteDraft(String version, String text, String attemptId, String attemptText, String error) {
            this.version = version; this.text = text; this.attemptId = attemptId; this.attemptText = attemptText; this.error = error;
        }
        public static NoteDraft empty() { return new NoteDraft(null, "", null, null, null); }
        public static NoteDraft unavailable() { return new NoteDraft(null, "", null, null, "Draft not saved on this device."); }
    }
    public static final class NoteItem {
        public final String id,text;
        public final long revision;
        public NoteItem(String id,long revision,String text){this.id=id;this.revision=revision;this.text=text;}
    }
    public static final class NoteResult {
        public final long revision;
        public final List<NoteItem> notes;
        public final String error,operation;
        public NoteResult(long revision,List<NoteItem> notes,String error){this(revision,notes,error,null);}
        public NoteResult(long revision,List<NoteItem> notes,String error,String operation){
            this.revision=revision;this.notes=notes;this.error=error;this.operation=operation;
        }
    }
    private final Consumer<String> complete;
    private final Notes notes;
    private Predicate<String> titleHold;
    private Consumer<String> uncheck;
    private RowActionFactory rowActionFactory;
    private final boolean separateRowActions;
    private ChecklistNoteRow menuOwner, noteOwner;
    private boolean loading, fixedOrder;
    private ChecklistNoteRow anchorOwner;
    private ChecklistDrag drag;
    private Arranger arranger;
    private ScrollPane anchorPane;
    private float anchorDistance;
    private boolean countsWanted = true;
    private final Map<String, Actor> headers = new LinkedHashMap<>();
    private final LinkedHashSet<String> folded = new LinkedHashSet<>();

    public ChecklistTreeView(final Skin skin, final Consumer<String> complete) {
        this(skin, complete, null);
    }

    public ChecklistTreeView(final Skin skin, final Consumer<String> complete, final Notes notes) {
        this(skin, complete, notes, false);
    }

    /** Opt in on a host surface with distinct completion and row actions. */
    public ChecklistTreeView(final Skin skin, final Consumer<String> complete, final Notes notes,
                             final boolean separateRowActions) {
        super(skin);
        this.separateRowActions = separateRowActions;
        this.complete = complete;
        this.notes = notes;
        top().left();
    }

    /** Whether a host may put this tree away for a while: the same rule as folding every goal, so no typed text is hidden. */
    public boolean mayLeaveForSourceSwitch() {
        for (final ChecklistGoalView goal : goals.values()) {
            if (!goal.mayFold()) {
                return false;
            }
        }
        return true;
    }

    /** Initial/refresh reads must settle before the first visible goal can accept an intent. */
    public void setLoading(final boolean value) {
        countsWanted |= loading && !value;
        loading = value;
        for (final ChecklistGoalView goal : goals.values()) goal.setLoading(loading);
    }

    /**
     * Lets a quest be dragged by its title to another place on the board. Only for a pointer that does not
     * also scroll by dragging; a touch host must not enable it.
     */
    public void setArranger(final Arranger host) {
        if (drag != null) {
            drag.cancel();
            removeCaptureListener(drag);
        }
        arranger = host;
        drag = host == null ? null : new ChecklistDrag(this, getSkin().has("white", TextureRegion.class)
                ? getSkin().newDrawable("white", new Color(.55f, .75f, 1, 1)) : null);
        if (drag != null) {
            addCaptureListener(drag);
        }
    }

    /** Displayed quests in order. Quests a host has filed under a header of its own keep their place. */
    List<ChecklistDrag.Row> dragRows() {
        final List<ChecklistDrag.Row> rows = new ArrayList<>();
        for (final Map.Entry<String, ChecklistGoalView> goal : goals.entrySet()) {
            if (!headers.containsKey(goal.getKey())) {
                goal.getValue().dragRows(rows);
            }
        }
        rows.removeIf(row -> !ChecklistDrag.within(row.actor, this));
        return rows;
    }

    /** Moving a quest rebuilds its row, so nothing unsaved may be open and no save may be running. */
    boolean mayDrag() {
        for (final ChecklistGoalView goal : goals.values()) {
            if (goal.isPending() || !goal.mayFold()) {
                return false;
            }
        }
        return !loading;
    }

    boolean allows(final String quest, final String parent, final String newParent) {
        return arranger != null && arranger.allows(quest, parent, newParent);
    }

    void refused(final String quest, final String parent, final String newParent) {
        if (arranger != null) {
            arranger.refused(quest, parent, newParent);
        }
    }

    void dropped(final String quest, final String parent, final String newParent, final String before) {
        if (arranger != null && mayDrag()) {
            arranger.move(quest, parent, newParent, before);
        }
    }

    @Override public void draw(final Batch batch, final float parentAlpha) {
        super.draw(batch, parentAlpha);
        if (drag != null) {
            drag.draw(batch, getX(), getY(), getWidth());
        }
    }

    @Override public void act(final float delta) {
        super.act(delta);
        if (drag != null) {
            drag.act(delta);
        }
        // Once per finished load, or after new rows; never once per goal while a board is still arriving.
        if (countsWanted && !loading && notes instanceof CommentSummary) {
            countsWanted = false;
            final Map<String, List<String>> wanted = new LinkedHashMap<>();
            for (final ChecklistGoalView goal : goals.values()) goal.collectCommentMembers(wanted);
            if (!wanted.isEmpty()) ((CommentSummary) notes).counts(wanted, found -> {
                if (found == null) return;
                for (final ChecklistGoalView goal : goals.values()) goal.setCommentCounts(wanted, found);
            });
        }
    }

    /** Reserve every configured row before async reads. Reapplying the same order is a no-op. */
    public void setGoalOrder(final List<String> identities) {
        final List<String> order = new ArrayList<>(identities);
        if (order.contains(null) || order.contains("") || new LinkedHashSet<>(order).size() != order.size()) {
            throw new IllegalArgumentException("Distinct goal identities required");
        }
        fixedOrder = true;
        if (new ArrayList<>(goals.keySet()).equals(order)) return;
        final Stage stage = getStage();
        final Actor focused = stage == null ? null : stage.getKeyboardFocus();
        final Map<String, ChecklistGoalView> arranged = new LinkedHashMap<>();
        for (final String identity : order) {
            ChecklistGoalView goal = goals.get(identity);
            if (goal == null) { goal = newGoal(); goal.setLoading(loading); }
            arranged.put(identity, goal);
        }
        if (noteOwner != null) {
            final ChecklistNoteRow previous = noteOwner;
            for (final Map.Entry<String, ChecklistGoalView> entry : goals.entrySet()) {
                if (!arranged.containsKey(entry.getKey()) && previous.isDescendantOf(entry.getValue())) {
                    noteOwner = null;
                    previous.closeDetached();
                    break;
                }
            }
        }
        if (rowActionFactory != null) {
            goals.forEach((identity, goal) -> {
                if (!arranged.containsKey(identity)) {
                    goal.retireRowActions();
                }
            });
        }
        goals.clear();
        goals.putAll(arranged);
        headers.keySet().retainAll(goals.keySet());
        folded.retainAll(goals.keySet());
        arrange(stage, focused);
    }

    /// A host may group a goal under a small disclosure without destroying the live row.
    public boolean setGoalHeader(String identity, Actor header, boolean collapse) {
        final ChecklistGoalView goal = goals.get(identity);
        if (goal == null || (collapse && (header == null || !goal.mayFold()))) {
            return false;
        }
        if (headers.get(identity) == header && folded.contains(identity) == collapse) {
            return true;
        }
        if (header == null) {
            headers.remove(identity);
        } else {
            headers.put(identity, header);
        }
        if (collapse) {
            folded.add(identity);
        } else {
            folded.remove(identity);
        }
        final Stage stage = getStage();
        arrange(stage, stage == null ? null : stage.getKeyboardFocus());
        return true;
    }

    private void arrange(Stage stage, Actor focused) {
        clearChildren();
        for (final Map.Entry<String, ChecklistGoalView> entry : goals.entrySet()) {
            if (!headers.containsKey(entry.getKey())) {
                add(entry.getValue()).growX().padBottom(16).row();
            }
        }
        for (final String identity : headers.keySet()) {
            add(headers.get(identity)).left().minWidth(0).minHeight(44).row();
            if (!folded.contains(identity)) {
                add(goals.get(identity)).growX().padBottom(16).row();
            }
        }
        if (stage != null && focused != null && focused.getStage() == stage) {
            stage.setKeyboardFocus(focused);
        }
    }

    /// Refresh only the visible editor for an externally acknowledged change.
    public void reloadOpenNotes(String root, String member) {
        if (noteOwner != null && noteOwner.getStage() != null && noteOwner.matches(root, member)) {
            noteOwner.reloadIfOpen();
        }
    }

    /** Holding a quest's title calls this with its definition key; true means the hold was handled. */
    public void setTitleHold(final Predicate<String> action) {
        titleHold = action;
    }

    /** Lets a checked box be unchecked. Without it, or with null, finished boxes stay locked. */
    public void setUncheck(final Consumer<String> action) {
        uncheck = action;
        for (final ChecklistGoalView goal : goals.values()) goal.setUncheck(action);
    }

    /** Sets an optional factory for one trailing ordinary action per displayed row.
     * Passing null removes any existing trailing row actions. */
    public void setRowActionFactory(final RowActionFactory factory) {
        if (rowActionFactory == factory) {
            return;
        }
        rowActionFactory = factory;
        for (final ChecklistGoalView goal : goals.values()) {
            goal.setRowActionFactory(factory);
        }
    }

    private ChecklistGoalView newGoal() {
        final ChecklistGoalView goal = new ChecklistGoalView(getSkin(), complete, notes,
                separateRowActions ? this::claimMenu : null, separateRowActions ? this::claimNotes : null);
        goal.setTitleHold(() -> titleHold);
        goal.setUncheck(uncheck);
        goal.setRowActionFactory(rowActionFactory);
        goal.setCommentHost(() -> countsWanted = true, row -> noteOwner == null || noteOwner == row
                || noteOwner.getStage() == null || !noteOwner.hasOpenNotePanel());
        return goal;
    }

    private void claimMenu(final ChecklistNoteRow owner) {
        if (menuOwner != null && menuOwner != owner) menuOwner.dismissMenu();
        menuOwner = owner;
    }

    private boolean claimNotes(final ChecklistNoteRow owner) {
        if (noteOwner != null && noteOwner != owner) {
            if (noteOwner.getStage() != null) {
                final ScrollPane pane = ancestorPane(owner);
                final float before = pane == null ? 0 : distanceFromTop(pane, owner);
                if (!noteOwner.dismissForSwitch()) {
                    return false;
                }
                if (pane != null) {
                    anchorOwner = owner;
                    anchorPane = pane;
                    anchorDistance = before;
                }
            } else if (noteOwner.getParent() == null) {
                noteOwner.closeDetached();
            }
        }
        noteOwner = owner;
        return true;
    }

    static ScrollPane ancestorPane(final Actor actor) {
        Group parent = actor.getParent();
        while (parent != null) {
            if (parent instanceof ScrollPane) {
                return (ScrollPane) parent;
            }
            parent = parent.getParent();
        }
        return null;
    }

    private void settle(final Actor owner) {
        final List<Layout> chain = new ArrayList<>();
        for (Actor a = owner; a != null && a != this; a = a.getParent()) {
            if (a instanceof Layout) {
                chain.add(0, (Layout) a);
            }
        }
        for (final Layout layout : chain) {
            layout.validate();
        }
    }

    /** Distance from the top of the pane's content to the top of the actor, in content units. */
    private static float distanceFromTop(final ScrollPane pane, final Actor actor) {
        final Actor content = pane.getActor();
        if (content == null) {
            return 0;
        }
        final Vector2 top = new Vector2(0, actor.getHeight());
        actor.localToAscendantCoordinates(content, top);
        return content.getHeight() - top.y;
    }

    /** Closing another row's notes shrinks the content above the clicked row; scroll to cancel the jump. */
    @Override public void layout() {
        super.layout();
        // The first pass runs inside the pane's preferred-size query, before this view has its final
        // height; positions are only trustworthy once height matches the preferred height.
        if (anchorOwner != null && Math.abs(getHeight() - getPrefHeight()) < .5f) {
            final ChecklistNoteRow owner = anchorOwner;
            final ScrollPane pane = anchorPane;
            final float before = anchorDistance;
            anchorOwner = null;
            anchorPane = null;
            if (owner.getStage() != null && ancestorPane(owner) == pane) {
                // Nested tables lay out lazily, so settle them before measuring the owner's new position.
                settle(owner);
                final float after = distanceFromTop(pane, owner);
                final float target = Math.max(0, Math.min(pane.getMaxY(), pane.getScrollY() + (after - before)));
                pane.setScrollY(target);
                pane.updateVisualScroll();
                // The pane positions its content before validating it, so lay it out again with the new scroll.
                pane.invalidate();
            }
        }
    }

    public List<String> getGoalOrder() { return Collections.unmodifiableList(new ArrayList<>(goals.keySet())); }

    public void setGoal(final String identity, final ChecklistSnapshot snapshot) {
        ChecklistGoalView goal = goals.get(identity);
        if (goal == null) {
            if (fixedOrder) throw new IllegalArgumentException("Goal is outside the configured order");
            goal = newGoal(); goal.setLoading(loading); goals.put(identity, goal);
            add(goal).growX().padBottom(16).row();
        }
        goal.setSnapshot(snapshot);
    }

    /** Attaches host-owned authoring actors to a goal, without defining any write behavior. */
    public void setGoalAuthoring(final String identity, final Actor add, final Actor draft) {
        setGoalAuthoring(identity, null, add, draft);
    }

    public void setGoalAuthoring(final String identity, final String member, final Actor add, final Actor draft) {
        final ChecklistGoalView goal = goals.get(identity);
        if (goal != null) {
            if (member == null) goal.setAuthoring(add, draft);
            else goal.setMemberAuthoring(member, add, draft);
        }
    }

    public void setPending(final String identity, final boolean pending) {
        final ChecklistGoalView goal = goals.get(identity);
        if (goal != null) { goal.setPending(pending); }
    }

    public void setError(final String identity, final String error) {
        final ChecklistGoalView goal = goals.get(identity);
        if (goal != null) { goal.setError(error); }
    }

    public boolean hasGoal(final String identity) { return goals.containsKey(identity); }

    public boolean isExpanded(final String identity) { return goals.get(identity).isExpanded(); }

}
