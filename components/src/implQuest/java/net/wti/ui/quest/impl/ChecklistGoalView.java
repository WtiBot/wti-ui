package net.wti.ui.quest.impl;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.Disableable;
import net.wti.quest.api.ChecklistSnapshot;
import net.wti.quest.api.QuestStatus;
import net.wti.ui.controls.focus.KeyboardFocusScope;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** One acknowledged goal and its display branches. Save states update existing actors;
 * only changed membership, branch boundaries or explicit expansion changes rebuild the layout. */
final class ChecklistGoalView extends Table {
    private final Consumer<String> complete;
    private final ChecklistTreeView.Notes notes;
    private final Consumer<ChecklistNoteRow> claimMenu;
    private final Predicate<ChecklistNoteRow> claimNotes;
    private final Map<String, ChecklistNoteRow> actionRows = new LinkedHashMap<>();
    private final Map<String, CheckBox> boxes = new LinkedHashMap<>();
    private final Map<String, ChecklistSnapshot.Entry> entries = new LinkedHashMap<>();
    private final Map<String, Boolean> branches = new LinkedHashMap<>();
    private final Set<String> nestedTitles = new HashSet<>();
    /** Rows whose description is shown in full; keyed per displayed row so rebuilds keep the choice. */
    private final Set<String> expandedDescriptions = new HashSet<>();
    private final Map<String, TextButton> branchHeaders = new LinkedHashMap<>();
    private final Label status;
    private final CheckBox.CheckBoxStyle normalStyle, waitingStyle;
    private ChecklistSnapshot snapshot;
    private List<String> shape;
    private TextButton toggle, retry;
    private Supplier<Predicate<String>> titleHold = () -> null;
    private Supplier<Predicate<ChecklistSnapshot.Entry>> scopedTitleHold = () -> null;
    private final Map<String, Actor> memberAdds = new LinkedHashMap<>(), memberDrafts = new LinkedHashMap<>();
    private Actor authoringAdd, authoringDraft;
    private Label count, placeholder;
    private Cell<?> retryCell;
    private boolean expanded = true, pending, loading, retryShown;
    private String error;
    private String requestedDefinition, requestedLive;
    private ChecklistNoteRow requestedRow;

    ChecklistGoalView(final Skin skin, final Consumer<String> complete) {
        this(skin, complete, null);
    }

    ChecklistGoalView(final Skin skin, final Consumer<String> complete, final ChecklistTreeView.Notes notes) {
        this(skin, complete, notes, null, null);
    }

    ChecklistGoalView(final Skin skin, final Consumer<String> complete, final ChecklistTreeView.Notes notes,
                      final Consumer<ChecklistNoteRow> claimMenu, final Predicate<ChecklistNoteRow> claimNotes) {
        super(skin);
        this.complete = complete;
        this.notes = notes;
        this.claimMenu = claimMenu;
        this.claimNotes = claimNotes;
        normalStyle = skin.get(CheckBox.CheckBoxStyle.class);
        waitingStyle = new CheckBox.CheckBoxStyle(normalStyle);
        // Disable interaction while preserving acknowledged content contrast, rather than dimming every task.
        waitingStyle.disabledFontColor = normalStyle.fontColor;
        waitingStyle.checkboxOnDisabled = normalStyle.checkboxOn;
        waitingStyle.checkboxOffDisabled = normalStyle.checkboxOff;
        status = new Label("", skin); status.setWrap(true);
        top().left();
    }

    void setSnapshot(final ChecklistSnapshot value) {
        final ChecklistSnapshot previous = snapshot;
        snapshot = value;
        render(previous);
        if (value == null || requestedRow == null) return;
        final ChecklistSnapshot.Entry acknowledged = entries.get(requestedDefinition);
        if (acknowledged != null && acknowledged.isComplete()
                && Objects.equals(acknowledged.getLiveKey(), requestedLive)) {
            final ChecklistNoteRow row = requestedRow;
            clearRequestedFold();
            // Only the row that requested the write may fold; a view replaced meanwhile is not its receipt.
            if (row.getParent() != null && actionRows.get(acknowledged.getDefinitionKey()) == row) {
                row.foldAfterCompletion();
            }
        }
    }

    void setAuthoring(final Actor add, final Actor draft) {
        if (authoringAdd == add && authoringDraft == draft) {
            return;
        }
        authoringAdd = add;
        authoringDraft = draft;
        if (draft != null) {
            expanded = true;
        }
        layoutPreservingFocus(retainMatchingRows(snapshot));
        updateState();
    }

    void setMemberAuthoring(final String key, final Actor add, final Actor draft) {
        if (memberAdds.get(key) == add && memberDrafts.get(key) == draft) return;
        if (add == null) memberAdds.remove(key); else memberAdds.put(key, add);
        final Actor previousDraft = draft == null ? memberDrafts.remove(key) : memberDrafts.put(key, draft);
        if (previousDraft != draft && (appendsChild(previousDraft) || appendsChild(draft))) {
            // The insertion point belongs to the parent subtree, not the title row.
            layoutPreservingFocus(new LinkedHashMap<>(actionRows));
            updateState();
            return;
        }
        final ChecklistNoteRow row = actionRows.get(key);
        if (row != null) {
            row.authoring(add, inlineDraft(key));
        }
        if (previousDraft != draft) updateState();
    }

    private static boolean appendsChild(final Actor draft) {
        return draft != null && "new-subquest-inline".equals(draft.getName());
    }

    private Actor inlineDraft(final String key) {
        final Actor draft = memberDrafts.get(key);
        return appendsChild(draft) ? null : draft;
    }

    private void clearRequestedFold() {
        requestedDefinition = null;
        requestedLive = null;
        requestedRow = null;
    }

    boolean isPending() { return pending; }

    void setPending(final boolean value) {
        pending = value;
        if (!value) clearRequestedFold();
        render();
    }
    void setLoading(final boolean value) { loading = value; render(); }
    void setError(final String value) { error = value; render(); }
    boolean mayFold() {
        if (authoringDraft != null || !memberDrafts.isEmpty()) {
            return false;
        }
        for (final ChecklistNoteRow row : actionRows.values()) {
            if (!row.mayLeave()) {
                return false;
            }
        }
        return true;
    }

    boolean isExpanded() { return expanded; }

    private void render() { render(null); }

    private void render(final ChecklistSnapshot previous) {
        final List<String> next = new ArrayList<>();
        entries.clear();
        if (snapshot != null) {
            entries.put(snapshot.getRoot().getDefinitionKey(), snapshot.getRoot());
            for (final ChecklistSnapshot.Entry entry : snapshot.getChildren()) entries.put(entry.getDefinitionKey(), entry);
            addIdentity(next,snapshot.getRoot());
            final List<ChecklistSnapshot.Entry> children=snapshot.getChildren();
            for (int start=0; start<children.size();) {
                final int end=branchEnd(children,start);
                // Track boundaries, not their labels. Renaming the whole group preserves its actors.
                next.add(Integer.toString(end-start));
                for (int i=start;i<end;i++) {
                    addIdentity(next,children.get(i));
                }
                start=end;
            }
        }
        if (!next.equals(shape)) {
            // Reuse the actor, not a copy of draft text or a reconstructed request.
            final Map<String, ChecklistNoteRow> retained = shape == null
                    ? Collections.emptyMap() : retainMatchingRows(previous);
            shape = next;
            layoutPreservingFocus(retained);
        }
        updateState();
    }

    private static void addIdentity(List<String> shape,ChecklistSnapshot.Entry entry) {
        shape.add(entry.getDefinitionKey());
        shape.add(entry.getMemberId());
        shape.add(Integer.toString(entry.getNestingLevel()));
        shape.add(entry.getLiveKey());
        shape.add(entry.getDescription());
    }

    private Map<String, ChecklistNoteRow> retainMatchingRows(final ChecklistSnapshot previous) {
        if (previous == null || snapshot == null || previous.getRoot().getLiveKey() == null
                || !sameIdentity(previous.getRoot(), snapshot.getRoot())) return Collections.emptyMap();
        final Map<String, ChecklistNoteRow> retained = new LinkedHashMap<>();
        if (previous.getChildren().isEmpty() && snapshot.getChildren().isEmpty()) {
            final String key = snapshot.getRoot().getDefinitionKey();
            if (actionRows.containsKey(key)) retained.put(key, actionRows.get(key));
            return retained;
        }
        final Map<String, ChecklistSnapshot.Entry> before = uniqueMembers(previous.getChildren());
        final Map<String, ChecklistSnapshot.Entry> after = uniqueMembers(snapshot.getChildren());
        actionRows.forEach((key, row) -> {
            final ChecklistSnapshot.Entry old = before.get(key), next = after.get(key);
            if (old != null && next != null && sameIdentity(old, next)) retained.put(key, row);
        });
        return retained;
    }

    private static Map<String, ChecklistSnapshot.Entry> uniqueMembers(final List<ChecklistSnapshot.Entry> rows) {
        final Map<String, ChecklistSnapshot.Entry> unique = new LinkedHashMap<>();
        final Set<String> definitions = new HashSet<>(), members = new HashSet<>(), collisions = new HashSet<>();
        for (final ChecklistSnapshot.Entry entry : rows) {
            if (!definitions.add(entry.getDefinitionKey())) collisions.add(entry.getDefinitionKey());
            if (entry.getMemberId() == null) continue;
            if (!members.add(entry.getMemberId())) {
                unique.values().removeIf(prior -> entry.getMemberId().equals(prior.getMemberId()));
                continue;
            }
            unique.put(entry.getDefinitionKey(), entry);
        }
        unique.keySet().removeAll(collisions);
        return unique;
    }

    private static boolean sameIdentity(final ChecklistSnapshot.Entry before, final ChecklistSnapshot.Entry after) {
        return Objects.equals(before.getDefinitionKey(), after.getDefinitionKey())
                && Objects.equals(before.getMemberId(), after.getMemberId())
                && Objects.equals(before.getLiveKey(), after.getLiveKey());
    }

    private void layoutPreservingFocus(final Map<String, ChecklistNoteRow> retainedRows) {
        final Stage stage = getStage();
        final Actor focused = stage == null ? null : stage.getKeyboardFocus();
        if (focused != null) {
            for (final ChecklistNoteRow row : actionRows.values()) {
                if (row.hasOpenNotePanel() && focused.isDescendantOf(row)) {
                    final boolean keepFocus = retainedRows.containsValue(row);
                    layoutRows(retainedRows);
                    if (keepFocus && getStage() == stage && focused.getStage() == stage && focused.isDescendantOf(row)
                            && row.isDescendantOf(this) && canRestoreFocus(focused)) {
                        stage.setKeyboardFocus(focused);
                    }
                    return;
                }
            }
        }
        KeyboardFocusScope.preserveFocus(this, () -> layoutRows(retainedRows));
    }

    private static boolean canRestoreFocus(final Actor actor) {
        if (actor instanceof Disableable && ((Disableable) actor).isDisabled()) return false;
        for (Actor parent = actor; parent != null; parent = parent.getParent()) {
            if (!parent.isVisible() || parent.getTouchable() == Touchable.disabled) return false;
        }
        return true;
    }

    private void layoutRows(final Map<String, ChecklistNoteRow> retainedRows) {
        clearChildren(); boxes.clear(); nestedTitles.clear(); branchHeaders.clear(); actionRows.clear(); toggle = null; retry = null; count = null; placeholder = null;
        if (snapshot == null) {
            placeholder = new Label("", getSkin()); placeholder.setWrap(true);
            add(placeholder).growX().minWidth(0).minHeight(48).row();
        } else if (snapshot.getChildren().isEmpty()) {
            add(task(snapshot.getRoot(),false,retainedRows)).growX().minWidth(0).minHeight(48);
            addAuthoringSlot(this);
            row();
            if (authoringDraft != null) {
                add(authoringDraft).colspan(2).growX().minWidth(0).padLeft(12).row();
            }
        } else {
            toggle = button("", "goal:" + snapshot.getRoot().getDefinitionKey(), () -> {
                if (expanded && !mayFold()) {
                    return;
                }
                expanded = !expanded; rebuild();
            });
            ChecklistRowChrome.flattenTitle(toggle, getSkin());
            final TextButton held = toggle;
            TitleHold.attach(held, () -> held.getStage() != null, () -> {
                if (holdTitle(snapshot.getRoot())) {
                    held.getClickListener().cancel();
                }
            });
            add(toggle).growX().minWidth(0).minHeight(48);
            count = new Label("", getSkin());
            final Table trailing = new Table(getSkin());
            trailing.add(count);
            addAuthoringSlot(trailing);
            add(trailing).padLeft(12).row();
            if (expanded) {
                addDescription(this, snapshot.getRoot(), 12, 2);
            }
            if (expanded) add(members(retainedRows)).colspan(2).growX().minWidth(0).padLeft(12).row();
            retry = button("Finish goal", "finish:" + snapshot.getRoot().getDefinitionKey(), () -> {
                pending = true; updateState(); complete.accept(snapshot.getRoot().getLiveKey());
            });
            retry.setVisible(false); retryShown = false;
            retryCell = add(retry).colspan(2).height(0).minWidth(48).left(); row();
        }
        add(status).colspan(2).growX().minWidth(0).minHeight(24).padLeft(12).row();
    }

    private void addAuthoringSlot(final Table row) {
        if (authoringAdd != null || authoringDraft != null) {
            row.add(authoringAdd).width(ChecklistRowChrome.ACTION_WIDTH).height(48).padRight(4).top();
        }
    }

    private Table members(final Map<String, ChecklistNoteRow> retainedRows) {
        final Table body = new Table(getSkin());
        final List<ChecklistSnapshot.Entry> children = snapshot.getChildren();
        final boolean rename = authoringDraft != null && "rename-quest-inline".equals(authoringDraft.getName());
        if (rename) {
            body.add(authoringDraft).growX().minWidth(0).padTop(4).row();
        }
        final List<ChecklistSnapshot.Entry> openAdds = new ArrayList<>();
        for (int i = 0; i < children.size();) {
            final ChecklistSnapshot.Entry first = children.get(i);
            final String prefix = prefix(first.getTitle());
            final int end=branchEnd(children,i);
            if (end == i + 1) {
                final Actor row = task(first,false,retainedRows);
                final boolean described = describe(row, first);
                body.add(row).growX().minWidth(0).minHeight(48)
                        .padLeft(16 * Math.min(first.getNestingLevel(), 6)).padTop(4).row();
                if (!described) {
                    addDescription(body, first, 16 * Math.min(first.getNestingLevel(), 6) + 4, 1);
                }
                if (appendsChild(memberDrafts.get(first.getDefinitionKey()))) {
                    openAdds.add(first);
                }
            } else {
                // Contiguous legacy "Parent: item" labels become display branches in source order.
                // This neither edits definitions nor invents nested progress/assignment identities.
                final String branch = first.getDefinitionKey();
                // A previously collapsed display group must not hide an open editor newly grouped into it.
                if (!branches.getOrDefault(branch, true)) {
                    for (int j = i; j < end; j++) {
                        final ChecklistNoteRow retained = retainedRows.get(children.get(j).getDefinitionKey());
                        if (memberDrafts.containsKey(children.get(j).getDefinitionKey())
                                || retained != null && retained.hasOpenNotePanel()) {
                            branches.put(branch, true);
                            break;
                        }
                    }
                }
                final boolean open = branches.getOrDefault(branch, true);
                final TextButton header = button((open ? "-  " : "+  ") + prefix, "branch:" + branch,
                        () -> {
                            if (!memberDrafts.isEmpty()) return;
                            for (final ChecklistNoteRow row : actionRows.values()) {
                                if (!row.mayLeave()) return;
                            }
                            branches.put(branch, !branches.getOrDefault(branch, true));
                            rebuild();
                        });
                branchHeaders.put(branch,header);
                ChecklistRowChrome.flattenTitle(header, getSkin());
                body.add(header).growX().minWidth(0).minHeight(48).padTop(4).row();
                if (open) {
                    final Table nested = new Table(getSkin());
                    for (int j = i; j < end; j++) {
                        final ChecklistSnapshot.Entry entry = children.get(j);
                        final Actor row = task(entry,true,retainedRows);
                        final boolean described = describe(row, entry);
                        nested.add(row)
                                .growX().minWidth(0).minHeight(48).padTop(4).row();
                        if (!described) {
                            addDescription(nested, entry, 4, 1);
                        }
                        addChildDraft(nested, entry);
                    }
                    body.add(nested).growX().minWidth(0).padLeft(20).row();
                }
            }
            // Entries are in preorder. Emit child editors just before leaving each subtree.
            final int nextLevel = end < children.size() ? children.get(end).getNestingLevel() : -1;
            while (!openAdds.isEmpty() && openAdds.get(openAdds.size() - 1).getNestingLevel() >= nextLevel) {
                addChildDraft(body, openAdds.remove(openAdds.size() - 1));
            }
            i = end;
        }
        if (authoringDraft != null && !rename) {
            body.add(authoringDraft).growX().minWidth(0).padTop(4).row();
        }
        return body;
    }

    /** Stable per displayed row, so two rows sharing a definition expand separately. */
    private static String descriptionKey(final ChecklistSnapshot.Entry entry) {
        if (entry.getLiveKey() != null) {
            return entry.getLiveKey();
        }
        if (entry.getMemberId() != null) {
            return entry.getMemberId() + "|" + entry.getDefinitionKey();
        }
        return "root|" + entry.getDefinitionKey();
    }

    /** Returns null for a blank description, else a tappable line that says "More" when text is hidden. */
    ChecklistDescription description(final ChecklistSnapshot.Entry entry) {
        final String text = entry.getDescription();
        if (text == null || text.trim().isEmpty()) {
            return null;
        }
        return new ChecklistDescription(getSkin(), entry.getDefinitionKey(), text.trim(),
                descriptionKey(entry), expandedDescriptions);
    }

    /** Puts the description between a row's title and its notes. False when the row has no place for it. */
    private boolean describe(final Actor row, final ChecklistSnapshot.Entry entry) {
        return row instanceof ChecklistNoteRow && ((ChecklistNoteRow) row).describe(description(entry));
    }

    private void addDescription(final Table into, final ChecklistSnapshot.Entry entry, final int padLeft,
                                final int colspan) {
        final Actor line = description(entry);
        if (line != null) {
            into.add(line).colspan(colspan).growX().minWidth(0).left().padLeft(padLeft).row();
        }
    }

    private void addChildDraft(final Table body, final ChecklistSnapshot.Entry parent) {
        final Actor draft = memberDrafts.get(parent.getDefinitionKey());
        if (appendsChild(draft)) {
            body.add(draft).growX().minWidth(0).padTop(4)
                    .padLeft(16 * Math.min(parent.getNestingLevel() + 1, 6)).row();
        }
    }

    private static int branchEnd(final List<ChecklistSnapshot.Entry> children, int start) {
        final String label=prefix(children.get(start).getTitle());
        int end=start+1;
        if (!label.isEmpty() && children.get(start).getNestingLevel() == 0) {
            while (end < children.size() && children.get(end).getNestingLevel() == 0
                    && label.equals(prefix(children.get(end).getTitle()))) end++;
            // A real subtree takes precedence over synthetic title grouping.
            if (end < children.size() && children.get(end).getNestingLevel() > 0) return start + 1;
        }
        return end;
    }

    private static String prefix(final String title) {
        if (title == null) return "";
        final int colon = title.indexOf(": ");
        return colon > 0 && colon + 2 < title.length() ? title.substring(0, colon).trim() : "";
    }

    private void rebuild() { shape = null; render(); }

    private Actor task(final ChecklistSnapshot.Entry entry, final boolean nested,
                       final Map<String, ChecklistNoteRow> retainedRows) {
        final String key = entry.getDefinitionKey();
        if (nested) nestedTitles.add(key);
        final ChecklistNoteRow retained = retainedRows.get(key);
        if (retained != null) {
            retained.authoring(memberAdds.get(key), inlineDraft(key));
            boxes.put(key, retained.completionCheckbox());
            actionRows.put(key, retained);
            return retained;
        }
        final CheckBox checkbox = check(entry);
        if (claimMenu != null) {
            final ChecklistNoteRow actions = new ChecklistNoteRow(getSkin(), checkbox,
                    snapshot.getRoot().getDefinitionKey(), entry.getMemberId(), notes, null, claimMenu, claimNotes);
            actions.authoring(memberAdds.get(key), inlineDraft(key));
            actions.titleHold(key, () -> ignored -> holdTitle(entries.get(key)));
            actionRows.put(entry.getDefinitionKey(), actions);
            return actions;
        }
        if (notes == null) return checkbox;
        final ChecklistNoteRow row=new ChecklistNoteRow(getSkin(), checkbox, snapshot.getRoot().getDefinitionKey(),
                entry.getMemberId(), notes);
        actionRows.put(entry.getDefinitionKey(),row);
        return row;
    }

    private CheckBox check(final ChecklistSnapshot.Entry entry) {
        final String key = entry.getDefinitionKey();
        final CheckBox box = new CheckBox("", getSkin());
        box.setName("task:" + key); box.getLabel().setWrap(true);
        box.getLabelCell().growX().minWidth(0).padLeft(12); box.left();
        box.setProgrammaticChangeEvents(false);
        boxes.put(key, box);
        box.addListener(new ChangeListener() {
            @Override public void changed(final ChangeEvent event, final Actor actor) {
                final ChecklistSnapshot.Entry current = entries.get(key);
                box.setChecked(current.isComplete());
                if (box.isDisabled()) return;
                final ChecklistNoteRow row = actionRows.get(key);
                if (row != null && current.getMemberId() != null) {
                    if (!row.mayLeave()) return;
                    requestedDefinition = key;
                    requestedLive = current.getLiveKey();
                    requestedRow = row;
                }
                pending = true; updateState(); complete.accept(current.getLiveKey());
            }
        });
        return box;
    }

    private void updateState() {
        // Completing the edited row (or the last sibling of a root draft) would
        // retire its Add capability and discard the unsubmitted title.
        final boolean drafting = authoringDraft != null || !memberDrafts.isEmpty();
        if (placeholder != null) placeholder.setText(error == null ? "Loading goal..." : "Goal unavailable");
        if (snapshot != null) {
            if (toggle != null) {
                toggle.setText((expanded ? "-  " : "+  ") + snapshot.getRoot().getTitle());
                int done = 0;
                for (final ChecklistSnapshot.Entry entry : snapshot.getChildren()) if (entry.isComplete()) done++;
                count.setText(done + "/" + snapshot.getChildren().size());
            }
            for (final Map.Entry<String,TextButton> branch : branchHeaders.entrySet()) {
                final String key=branch.getKey();
                branch.getValue().setText((branches.getOrDefault(key,true) ? "-  " : "+  ")
                        + prefix(entries.get(key).getTitle()));
            }
            for (final Map.Entry<String, CheckBox> row : boxes.entrySet()) {
                final ChecklistSnapshot.Entry entry = entries.get(row.getKey());
                final CheckBox box = row.getValue();
                final CheckBox.CheckBoxStyle style = (pending || loading) && !entry.isComplete() ? waitingStyle : normalStyle;
                if (box.getStyle() != style) box.setStyle(style);
                final String text=entry.getTitle();
                final String label=nestedTitles.contains(row.getKey()) ? text.substring(text.indexOf(": ")+2) : text;
                final String title=label + (entry.getQuantity() > 1 ? " x " + entry.getQuantity() : "");
                final ChecklistNoteRow actions = actionRows.get(row.getKey());
                if (actions == null) box.setText(title);
                else actions.title(title);
                box.setChecked(entry.isComplete());
                final boolean active = entry.getStatus() == null || entry.getStatus() == QuestStatus.ACTIVE;
                box.setDisabled(drafting || loading || complete == null || pending || entry.isComplete()
                        || entry.isWaitingForChildren() || entry.getLiveKey() == null || !(entry.canComplete() || snapshot.canStart() && active));
            }
            if (retry != null) {
                final boolean visible = snapshot.getRoot().canComplete() && !snapshot.getRoot().isComplete();
                if (visible != retryShown) {
                    retryShown = visible; retry.setVisible(visible); retryCell.height(visible ? 48 : 0); invalidateHierarchy();
                }
                retry.setDisabled(!visible || drafting || loading || pending || complete == null);
            }
        }
        status.setText(error != null ? error : pending ? "Saving..." : loading && snapshot != null ? "Refreshing..." : "");
    }

    /** The action is read when a hold fires, because rows and headers outlive refreshes. */
    void setTitleHold(final Supplier<Predicate<String>> action) {
        titleHold = action == null ? () -> null : action;
    }

    void setScopedTitleHold(final Supplier<Predicate<ChecklistSnapshot.Entry>> action) {
        scopedTitleHold = action;
    }

    private boolean holdTitle(final ChecklistSnapshot.Entry entry) {
        if (entry == null || snapshot == null) return false;
        final Predicate<ChecklistSnapshot.Entry> scoped = scopedTitleHold.get();
        final String key = entry.getDefinitionKey();
        if (scoped == null) {
            final Predicate<String> legacy = titleHold.get();
            return legacy != null && legacy.test(key);
        }
        // These widgets currently key local state by definition. Never authorize either
        // occurrence where this view cannot separately identify duplicate definitions.
        int matches = key.equals(snapshot.getRoot().getDefinitionKey()) ? 1 : 0;
        int placements = 0;
        final String member = entry.getMemberId();
        if (entry != snapshot.getRoot() && member == null) return false;
        for (final ChecklistSnapshot.Entry child : snapshot.getChildren()) {
            if (key.equals(child.getDefinitionKey()) && ++matches > 1) return false;
            if (member != null && member.equals(child.getMemberId()) && ++placements > 1) return false;
        }
        return matches == 1 && scoped.test(entry);
    }

    private TextButton button(final String title, final String name, final Runnable action) {
        final TextButton button = new TextButton(title, getSkin()); button.setName(name);
        button.addListener(new ChangeListener() {
            @Override public void changed(final ChangeEvent event, final Actor actor) { if (!button.isDisabled()) action.run(); }
        });
        return button;
    }
}
