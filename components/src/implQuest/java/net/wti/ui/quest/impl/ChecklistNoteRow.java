package net.wti.ui.quest.impl;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Timer;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Independent actions around the acknowledged checkbox. Neither menu nor editor calls completion. */
final class ChecklistNoteRow extends Table {
    private final CheckBox checkbox;
    private final String root, member;
    private final ChecklistTreeView.Notes notes;
    private final Table detail;
    private Cell<Actor> childAdd, childDraft, about, titleCell, foldCell, progressCell;
    private final Cell<Actor> trailingAction;
    private Cell<Table> panel;
    private Cell<?> header, lowerCell;
    private Cell<Actor> bubbleCell;
    /** The heading above this row is unfolded, so the way into its comments stays in view. */
    private boolean unfolded;
    /** Quests folded away inside this one. Their comments count here until they are shown again. */
    private List<String> inside = Collections.emptyList();
    private Runnable showInside;
    /** Where text under the title starts: past the checkbox and the title's own margin. */
    private static final float TITLE_INSET = 52, BUBBLE_WIDTH = 48;
    static final int FOLD_WIDTH = 24;
    private float inset = TITLE_INSET;
    private ImageButton comments, foldIcon;
    private Label commentCount, progress;
    private Boolean foldOpen;
    private Runnable foldAction;
    /** Shared with the goal, so a count survives a rebuilt row. */
    private Map<String, Integer> counts;
    private boolean foldedByCompletion;
    private final Table overflowDetail;
    private final TextButton title;
    private final Consumer<ChecklistNoteRow> claimMenu;
    private final Predicate<ChecklistNoteRow> claimNotes;
    private Composer currentComposer;
    private long stageGeneration;
    private Timer.Task hold;
    private int pointer = -1;
    private float startX, startY;
    private int generation;
    private boolean menuShown, editorShown;
    private final java.util.function.BooleanSupplier attached;
    private final java.util.function.BooleanSupplier retained;

    ChecklistNoteRow(final Skin skin, final CheckBox checkbox, final String root, final String member,
                     final ChecklistTreeView.Notes notes) {
        this(skin,checkbox,root,member,notes,null);
    }

    ChecklistNoteRow(final Skin skin, final CheckBox checkbox, final String root, final String member,
                     final ChecklistTreeView.Notes notes, final java.util.function.BooleanSupplier mounted) {
        this(skin, checkbox, root, member, notes, mounted, null, null);
    }

    ChecklistNoteRow(final Skin skin, final CheckBox checkbox, final String root, final String member,
                     final ChecklistTreeView.Notes notes, final java.util.function.BooleanSupplier mounted,
                     final Consumer<ChecklistNoteRow> claimMenu, final Predicate<ChecklistNoteRow> claimNotes) {
        super(skin);
        this.claimMenu = claimMenu;
        this.claimNotes = claimNotes;
        retained = mounted == null ? () -> true : mounted;
        attached = () -> getStage()!=null && retained.getAsBoolean();
        this.checkbox = checkbox; this.root = root; this.member = member; this.notes = notes;
        detail = new Table(skin);
        overflowDetail = claimMenu == null || claimNotes != null ? null : new Table(skin);
        if (claimMenu != null) {
            final Table targets = new Table(skin);
            checkbox.setText("");
            foldCell = targets.add((Actor) null);
            targets.add(checkbox).minSize(48).fill();
            title = button("", this::openFromTitle);
            ChecklistRowChrome.flattenTitle(title, skin);
            title.setName("open:" + checkbox.getName());
            title.setDisabled(!canOpen());
            title.getLabel().setAlignment(Align.left);
            titleCell = targets.<Actor>add(title).growX().minWidth(0).minHeight(48);
            progressCell = targets.add((Actor) null);
            if (overflowDetail != null) {
                final TextButton overflow = button("...", this::menu);
                overflow.setName("actions:" + checkbox.getName());
                overflow.setDisabled(!canOpen());
                targets.add(overflow).minSize(48);
                targets.addCaptureListener(new InputListener() {
                    private int contextPointer = -1;
                    @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                        if (button != Input.Buttons.RIGHT || !canOpen()) return false;
                        contextPointer = pointer;
                        event.stop();
                        return true;
                    }
                    @Override public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                        if (pointer != contextPointer || button != Input.Buttons.RIGHT) return;
                        contextPointer = -1;
                        if (!event.isTouchFocusCancel() && targets.hit(x, y, true) != null) menu();
                        event.stop();
                    }
                    @Override public boolean keyDown(InputEvent event, int key) {
                        if (!canOpen() || (key != Input.Keys.MENU && !(key == Input.Keys.F10
                                && com.badlogic.gdx.Gdx.input != null
                                && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                                || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT))))) return false;
                        menu();
                        event.stop();
                        return true;
                    }
                });
            }
            childAdd = targets.add((Actor) null);
            trailingAction = targets.add((Actor) null);
            header = add(targets).growX().minWidth(0);
            row();
            // Under the checkbox: the comment bubble, level with the end of the description beside it.
            final Table lower = new Table(skin);
            final boolean commented = canOpen() && claimNotes != null;
            if (commented) commentButton();
            bubbleCell = lower.add((Actor) null).width(commented ? BUBBLE_WIDTH : 0).height(0).top();
            about = lower.add((Actor) null).growX().minWidth(0).top().padLeft(commented ? TITLE_INSET - BUBBLE_WIDTH : TITLE_INSET);
            lowerCell = add(lower).growX().minWidth(0);
            row();
            childDraft = add((Actor) null).growX().minWidth(0);
            row();
            if(overflowDetail!=null)add(overflowDetail).growX().minWidth(0).row();
            panel = add(detail).growX().minWidth(0).padLeft(claimNotes == null ? 0 : inset);
            row();
            placeComments();
            showCount();
            return;
        }
        title = null;
        add(checkbox).growX().minWidth(0).minHeight(48);
        final TextButton overflow = button("...", () -> { if (member==null) menu(); else if (!editorShown) openNote(); });
        overflow.setName("actions:" + checkbox.getName());
        add(overflow).minSize(48);
        trailingAction = add((Actor) null);
        row();
        add(detail).colspan(3).growX().minWidth(0).row();
        checkbox.addListener(new InputListener() {
            @Override public boolean touchDown(InputEvent e,float x,float y,int p,int b) {
                if (b != Input.Buttons.LEFT && b != -1) return false;
                if (pointer != -1) {cancelHold(); return false;}
                pointer=p; startX=x; startY=y;
                hold = Timer.schedule(new Timer.Task() {
                    @Override public void run() {
                        if (pointer != p || !attached.getAsBoolean()) return;
                        openHeldMenu();
                    }
                }, .52f);
                return true;
            }
            @Override public void touchDragged(InputEvent e,float x,float y,int p) {
                if (p==pointer && (Math.abs(x-startX)>12 || Math.abs(y-startY)>12)) cancelHold();
            }
            @Override public void touchUp(InputEvent e,float x,float y,int p,int b) {
                if (p==pointer || e.isTouchFocusCancel()) cancelHold();
            }
        });
    }
    void authoring(final Actor add, final Actor draft) {
        if (childAdd == null) return;
        // A rename happens in the title's own place; every other draft opens below the row.
        final boolean renaming = renames(draft);
        final Actor heading = renaming ? draft : title;
        final Actor below = renaming ? null : draft;
        if (childAdd.getActor() == add && childDraft.getActor() == below && titleCell.getActor() == heading) return;
        titleCell.setActor(heading);
        final boolean reserved = add != null || below != null;
        childAdd.setActor(add).width(reserved ? ChecklistRowChrome.ACTION_WIDTH : Value.zero)
                .height(reserved ? 48 : 0).padRight(reserved ? 4 : 0);
        childDraft.setActor(below);
        invalidateHierarchy();
    }

    void trailingAction(final Actor action) {
        if (trailingAction.getActor() == action) {
            return;
        }
        if (action == null) {
            trailingAction.setActor(null).minSize(0).pad(0);
        } else {
            trailingAction.setActor(action).minSize(48);
        }
        invalidateHierarchy();
    }

    void childProgress(final String value) {
        if (progress != null) progress.setText(value);
    }

    static boolean renames(final Actor draft) {
        return draft != null && "rename-quest-inline".equals(draft.getName());
    }

    /** The same comments as a click on the title, with how many there are. Never used for completion. */
    private ImageButton commentButton() {
        comments = NoteToolbarIcon.create(getSkin(), NoteToolbarIcon.Kind.COMMENT, "comments:" + checkbox.getName(),
                "Comments", this::openToWrite);
        commentCount = getSkin().has("small-white", Label.LabelStyle.class)
                ? new Label("", getSkin(), "small-white") : new Label("", getSkin());
        commentCount.setName("comment-count:" + checkbox.getName());
        commentCount.setTouchable(Touchable.disabled);
        comments.add(commentCount).padLeft(3);
        return comments;
    }

    /** For a goal whose heading is drawn elsewhere: only the bubble, the description and the comments. */
    void dropTitleLine() {
        header.setActor(null);
    }

    /** Without a description the space beside the bubble is free, so open comments start there. */
    private void placeComments() {
        if (comments == null) return;
        final boolean beside = about.getActor() == null || about.getActor() == detail;
        // Adding the panel to its new place takes it out of the old one and keeps the cursor in it.
        if (beside) about.setActor(detail);
        else if (panel.getActor() != detail) panel.setActor(detail);
        bubbleCell.align(beside ? Align.top : Align.bottom);
    }

    void commentCounts(final Map<String, Integer> shared) {
        counts = shared;
        showCount();
    }

    void showCount() {
        if (commentCount == null) {
            return;
        }
        final int value = countOf(member) + countInside();
        commentCount.setText(value == 0 ? "" : Integer.toString(value));
        final boolean some = value > 0;
        comments.getImage().getColor().a = some ? 1f : .55f;
        // A closed quest without comments shows nothing here; its title opens them (James, history #32, 12:12Z).
        final Actor shown = some || editorShown || unfolded ? comments : null;
        if (bubbleCell.getActor() != shown) {
            bubbleCell.setActor(shown).height(shown == null ? 0 : NotePanelChrome.BAR_HEIGHT);
            invalidateHierarchy();
        }
    }

    private int countOf(final String id) {
        final Integer value = counts == null ? null : counts.get(id);
        return value == null ? 0 : value;
    }

    private int countInside() {
        int sum = 0;
        for (final String id : inside) sum += countOf(id);
        return sum;
    }

    /** Members folded away under this quest, and what shows them and opens this quest. */
    void inside(final List<String> members, final Runnable show) {
        inside = members;
        showInside = show;
        showCount();
    }

    /** For the comments of a goal whose heading is drawn elsewhere. */
    void unfolded(final boolean value) {
        unfolded = value;
        showCount();
    }

    /** Opening that heading selects the quest like a click on any other title; folding it puts the comments away. */
    void headingOpened(final boolean open) {
        if (open && !editorShown) openToWrite();
        else if (!open && editorShown) dismissForSwitch();
    }

    private void counted(final int value) {
        if (counts != null) {
            counts.put(member, value);
            showCount();
        }
    }

    String commentMember() {
        return commentCount == null ? null : member;
    }

    /** Null hides the toggle but keeps its width when the list has parents, so checkboxes stay in one column. */
    void children(final boolean reserve, final Boolean open, final String left, final Runnable toggle) {
        if (foldCell == null) {
            return;
        }
        foldAction = toggle;
        if (!Objects.equals(foldOpen, open)) {
            foldOpen = open;
            foldIcon = open == null ? null : NoteToolbarIcon.create(getSkin(),
                    open ? NoteToolbarIcon.Kind.OPEN : NoteToolbarIcon.Kind.CLOSED, "fold:" + checkbox.getName(),
                    open ? "Close" : "Open", () -> foldAction.run());
            foldCell.setActor(foldIcon);
        }
        final float width = reserve ? FOLD_WIDTH : 0;
        foldCell.width(width).height(reserve ? 48 : 0);
        inset = TITLE_INSET + width;
        lowerCell.padLeft(width);
        if (claimNotes != null) {
            panel.padLeft(inset);
        }
        if (left == null) {
            progressCell.setActor(null).pad(0);
            progress = null;
        } else {
            if (progress == null) {
                progress = new Label("", getSkin());
                progress.setName("children:" + checkbox.getName());
                progressCell.setActor(progress).padLeft(6).padRight(6);
            }
            progress.setText(left);
        }
        invalidateHierarchy();
    }

    /** Shows a description directly under the title. False when this row has no title area. */
    boolean describe(final Actor description) {
        if (about == null) {
            return false;
        }
        if (comments != null && description != null && about.getActor() == detail) panel.setActor(detail);
        if (description instanceof ChecklistDescription && claimNotes != null && canOpen()) {
            final ChecklistDescription text = (ChecklistDescription) description;
            text.opens(this::openFromTitle);
            // Also after a rebuild: the text is never open without the comments, nor the other way round.
            text.showFull(editorShown);
        }
        if (comments == null || description != null) about.setActor(description);
        else if (about.getActor() != detail) about.setActor(null);
        placeComments();
        invalidateHierarchy();
        return true;
    }

    void title(final String value) {
        if (title==null) checkbox.setText(value);
        else title.setText(value);
    }

    /** Opening a quest shows its whole description. Less still folds it, and closing puts it back. */
    private void openDescription(final boolean open) {
        final Actor shown = about == null ? null : about.getActor();
        if (shown instanceof ChecklistDescription) ((ChecklistDescription) shown).showFull(open);
    }

    private boolean canOpen() { return notes != null && member != null; }

    private void openEligibleItem() {
        if (!canOpen()) return;
        foldedByCompletion = false;
        if (editorShown) {closeFromTitle();return;}
        if (claimNotes!=null && !claimNotes.test(this)) return;
        if (overflowDetail!=null) claimMenu.accept(this);
        openDescription(true);
        openNote();
    }

    /** Selecting a quest starts a comment, where the field is always there to take it. */
    private void openFromTitle() {
        openEligibleItem();
        if (editorShown && currentComposer != null && currentComposer.chrome != null
                && currentComposer.chrome.keepsFormOpen()) {
            currentComposer.writeWhenReady();
        }
    }

    /** The word bubble is for commenting, so opening from it puts the cursor in the comment field. */
    private void openToWrite() {
        if (!editorShown && countInside() > 0) {
            // Some of the counted comments are on quests inside, so show those too.
            showInside.run();
            return;
        }
        openEligibleItem();
        if (editorShown && currentComposer != null) {
            currentComposer.writeWhenReady();
        }
    }

    void dismissMenu() {
        if (!menuShown) return;
        if (overflowDetail == null) {
            close();
        } else {
            menuShown = false;
            overflowDetail.clearChildren();
            invalidateHierarchy();
        }
    }

    void openHeldMenu() {
        // Suppress the control's real ClickListener before opening the menu.
        checkbox.getClickListener().cancel();
        cancelHold();
        menu();
    }

    private void cancelHold() {
        pointer=-1;
        if (hold != null) {hold.cancel(); hold=null;}
    }

    boolean hasOpenNotePanel() { return editorShown; }

    /** With comments open, their button is the first in the field's row, so it stands level with the others. */
    @Override public void layout() {
        super.layout();
        final Actor bubble = bubbleCell == null ? null : bubbleCell.getActor();
        if (bubble == null) return;
        bubble.setY(bubbleCell.getActorY());
        final Actor actions = editorShown ? detail.findActor("quest-note-actions") : null;
        if (actions != null) {
            final float middle = actions.localToActorCoordinates(bubble.getParent(),
                    new Vector2(0, actions.getHeight() / 2)).y;
            bubble.setY(Math.round(middle - bubble.getHeight() / 2));
        }
    }

    @Override public void act(float delta) {
        super.act(delta);
        final Composer composer=currentComposer;
        if (composer!=null) {
            composer.tickDraft(delta);
            composer.leaveUnchangedEdit();
        }
        if (composer==null || composer.chrome==null) return;
        if (composer.chrome.isAdding()) {
            composer.chrome.checkDraftResize();
        } else if (composer.active!=null && !composer.active.delete && composer.active.editor!=null) {
            composer.chrome.checkResize(composer.active.noteSlot.getTable());
        }
    }

    CheckBox completionCheckbox() { return checkbox; }

    boolean mayLeave() {
        return currentComposer == null || currentComposer.mayLeave();
    }

    boolean matches(String root, String member) {
        return this.root.equals(root) && member != null && member.equals(this.member);
    }

    boolean reloadIfOpen() {
        if (!editorShown) return false;
        if (currentComposer != null) {
            currentComposer.refreshPending = true;
            currentComposer.refreshWhenReady();
        }
        return true;
    }

    // An asynchronous receipt is not a request to navigate away or move keyboard focus.
    void foldAfterCompletion() {
        if (currentComposer != null) currentComposer.flushDraft();
        if (editorShown && (currentComposer == null || currentComposer.canClose())) {
            close();
            openDescription(false);
            foldedByCompletion = true;
        }
    }

    /** An undone check puts back the comments that checking closed. The caller knows nothing else is open. */
    void reopenAfterUncheck() {
        if (!foldedByCompletion) return;
        foldedByCompletion = false;
        if (!editorShown && canOpen() && (claimNotes == null || claimNotes.test(this))) {
            openDescription(true);
            openNote();
        }
    }

    boolean dismissForSwitch() {
        if (!mayLeave()) return false;
        if (editorShown) { close(); openDescription(false); }
        return true;
    }

    private void closeFromTitle() {
        if (dismissForSwitch()) {
            final Actor heading = title != null && title.getStage() != null ? title : comments;
            if (heading != null && heading.getStage() != null) heading.getStage().setKeyboardFocus(heading);
        }
    }

    @Override protected void setStage(final Stage stage) {
        final Stage previous = getStage();
        if (previous != stage) stageGeneration++;
        final Composer open = currentComposer;
        super.setStage(stage);
        if (previous != null && stage == null && open != null && com.badlogic.gdx.Gdx.app != null) {
            // Layout can temporarily unstage and reattach a retained goal in the same turn.
            com.badlogic.gdx.Gdx.app.postRunnable(() -> {
                if (getStage() == null && currentComposer == open) closeDetached();
            });
        }
    }

    /** Ends and detaches any open note panel on a row that is no longer attached to the tree. */
    void closeDetached() {
        if (currentComposer != null) currentComposer.keepDetachedText();
        if (editorShown || menuShown || currentComposer != null) {
            close();
        }
    }

    private void close() {
        final Composer closing = currentComposer;
        if (closing != null) {
            closing.flushDraft();
            closing.disposeActiveEditor();
        }
        currentComposer = null;
        generation++;
        if (overflowDetail != null && menuShown) dismissMenu();
        menuShown=false; editorShown=false;
        if(getStage()!=null) {
            final Actor focused=getStage().getKeyboardFocus();
            if(focused instanceof TextArea && focused.isDescendantOf(detail)) {
                getStage().setKeyboardFocus(null);
                if(com.badlogic.gdx.Gdx.input!=null)com.badlogic.gdx.Gdx.input.setOnscreenKeyboardVisible(false);
            }
        }
        detail.clearChildren(); showCount(); invalidateHierarchy();
    }

    private void menu() {
        if (claimMenu != null) {
            if (overflowDetail==null || !canOpen()) return;
            if (menuShown) { dismissMenu(); return; }
            claimMenu.accept(this);
            menuShown = true;
            final TextButton note = button("Notes", () -> {
                dismissMenu();
                if (!editorShown) {
                    openEligibleItem();
                } else {
                    final TextArea body = detail.findActor("quest-note-text");
                    if (body != null && getStage() != null) getStage().setKeyboardFocus(body);
                }
            });
            note.setName("menu-notes:" + checkbox.getName());
            overflowDetail.add(note).minHeight(48).growX().row();
            invalidateHierarchy();
            return;
        }
        if (editorShown) return; // Legacy rows keep the composer instead of replacing it.
        if (menuShown) { close(); return; }
        close(); menuShown=true;
        final TextButton subtask = button("Subtask", () -> {}); subtask.setDisabled(true);
        final TextButton note = button("Notes", this::openNote); note.setDisabled(member == null);
        final TextButton settings = button("Settings", () -> {}); settings.setDisabled(true);
        detail.add(subtask).minHeight(48).growX().row();
        detail.add(note).minHeight(48).growX().row();
        detail.add(settings).minHeight(48).growX().row();
        invalidateHierarchy();
    }

    private void openNote() {
        if (claimNotes!=null) {
            final Composer composer=new Composer();
            composer.mount();
            composer.loadDraftThenNotes();
            return;
        }
        close(); editorShown=true;
        final int request=generation;
        final Label loading=label("Loading notes...");
        detail.add(loading).growX().minWidth(0).row();
        detail.add(button("Close",this::close)).growX().minWidth(0).minHeight(48).row();
        notes.load(root,member,result->{
            if(!ownsRequest(request)){return;}
            if(result.error!=null){loading.setText(result.error);return;}
            final Composer composer=new Composer();
            composer.mount();
            composer.install(result);
            composer.controls();
        });
    }

    private final class Composer {
        private long revision;
        private String attemptId,attemptText;
        private String draftVersion, storedVersion, lastWriteVersion;
        private ChecklistTreeView.NoteDraft pendingDraft;
        private float draftQuiet;
        private boolean draftReadPending;
        private Object readTicket;
        private boolean loading, readingNotes, needsReload, refreshPending;
        private int count, request;
        private boolean writeNext;
        private EntryActions active;
        private final Table saved=new Table(getSkin());
        private final NoteTextArea body=new NoteTextArea("",getSkin());
        private final Label status=label("");
        private NotePanelChrome chrome;
        private final TextButton addNote=button("Add note",this::submit);
        private final TextButton exit=button("Close",ChecklistNoteRow.this::close);
        private final TextButton reload=button("Reload notes",this::refresh);
        void mount(){
            close();editorShown=true;request=generation;currentComposer=this;showCount();
            body.setName("quest-note-text");body.setMaxLength(4096);body.setProgrammaticChangeEvents(false);
            status.setName("quest-note-status");
            if (claimNotes != null) {
                chrome=new NotePanelChrome(detail,body,status,this::submit,()->{if(!loading&&active==null)refresh();},ChecklistNoteRow.this::closeFromTitle,
                        this::cancelDraft,this::controls);
                if (notes instanceof ChecklistTreeView.QuestLinks) {
                    chrome.share(() -> ((ChecklistTreeView.QuestLinks) notes).link(root, member));
                }
                detail.add(saved).growX().minWidth(0).row();
                body.addCaptureListener(new InputListener() {
                    @Override public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                        // An open edit locks this field. A click means the user is done there, or has something to settle.
                        if (active != null && !loading) {
                            if (active.hasUncommittedEdit()) active.revealBlockedEdit();
                            else active.cancel();
                        }
                        return false;
                    }
                    @Override public boolean keyDown(InputEvent event,int key) {
                        if(key==Input.Keys.ESCAPE) escapeDraft();
                        else if((key==Input.Keys.ENTER || key==Input.Keys.NUMPAD_ENTER)
                                && controlKeyDown()) submit();
                        else return false;
                        event.stop();
                        return true;
                    }
                });
            } else {
                detail.add(saved).growX().minWidth(0).row();
                detail.add(label("New note")).growX().minWidth(0).row();
                detail.add(body.viewport()).growX().minWidth(0).minHeight(80).row();
                detail.add(status).growX().minWidth(0).row();
                detail.add(addNote).growX().minWidth(0).minHeight(48).row();
                detail.add(reload).growX().minWidth(0).minHeight(48).row();
                detail.add(exit).growX().minWidth(0).minHeight(48).row();
            }
            if (!durableDrafts()) {
                final ChecklistTreeView.NoteDraft kept = NoteEditResume.takeComposer(notes, root, member);
                if (kept != null) {
                    body.setText(kept.text);
                    attemptId = kept.attemptId;
                    attemptText = kept.attemptText;
                    if (chrome != null) chrome.showForm(true);
                }
            }
            body.addListener(new ChangeListener(){
                @Override public void changed(ChangeEvent event,Actor actor){autosaveDraft();controls();}
            });
            invalidateHierarchy();
        }

        /** The field takes no typing until the draft and comments are read, so the cursor waits for that. */
        void writeWhenReady() {
            writeNext = chrome != null;
            focusForWriting();
        }

        private void focusForWriting() {
            if (!writeNext || body.isDisabled() || body.getStage() == null) return;
            writeNext = false;
            final Actor focus = getStage().getKeyboardFocus();
            // Someone who has moved on to another quest keeps their place.
            if (focus != null && !focus.isDescendantOf(ChecklistNoteRow.this)) return;
            chrome.focusDraft();
            body.setCursorPosition(body.getText().length());
        }

        /** A click elsewhere closes an edit that changed nothing, once the click is complete so nothing moves under it. */
        void leaveUnchangedEdit() {
            if (active == null || !active.clickedAway) return;
            active.clickedAway = false;
            if (loading || active.hasUncommittedEdit()) return;
            final Stage stage = getStage();
            if (stage == null) return;
            final Actor focus = stage.getKeyboardFocus();
            final boolean moved = focus != null && !focus.isDescendantOf(active.noteSlot.getTable());
            active.cancel();
            if (moved) stage.setKeyboardFocus(focus);
        }

        private void keepDetachedText() {
            if (active != null) active.keepChangedEdit();
            if (!body.getText().isEmpty() && !durableDrafts()) {
                NoteEditResume.keepComposer(notes, root, member,
                        new ChecklistTreeView.NoteDraft(null, body.getText(), attemptId, attemptText, null));
            }
        }

        private void disposeActiveEditor() {
            if (active != null) {
                active.detachEditor();
                active = null;
            }
        }

        private boolean durableDrafts() {
            return notes instanceof ChecklistTreeView.DurableNotes && notes.supportsDurableDrafts();
        }

        private boolean liveDraft() { return ownsRequest(request) && currentComposer == this; }

        private boolean durablyStored() { return draftVersion != null && draftVersion.equals(storedVersion); }

        private void escapeDraft() {
            if (loading || draftReadPending) return;
            if (durableDrafts() && !body.getText().isEmpty()) {
                flushDraft();
                if (durablyStored()) { chrome.showForm(false); chrome.focusAdd(); }
                else setStatus("Draft is not saved on this device.");
            } else if (chrome.keepsFormOpen() && body.getText().isEmpty()) {
                // Nothing to discard: Esc puts the idle field back to its small size.
                if (getStage() != null) getStage().setKeyboardFocus(null);
            } else cancelDraft();
        }

        private void loadDraftThenNotes() {
            if (!durableDrafts()) { loadNotes(true); return; }
            draftReadPending = true;
            controls();
            notes.loadDraft(root, member, draft -> {
                if (!liveDraft()) return;
                draftReadPending = false;
                if (draft.error == null && draft.version != null) {
                    draftVersion = storedVersion = draft.version;
                    body.setText(draft.text);
                    attemptId = draft.attemptId; attemptText = draft.attemptText;
                    if (chrome != null && !draft.text.isEmpty()) chrome.showForm(true);
                }
                loadNotes(true);
            });
        }

        private ChecklistTreeView.NoteDraft newDraftVersion() {
            draftVersion = java.util.UUID.randomUUID().toString();
            return new ChecklistTreeView.NoteDraft(draftVersion, body.getText(), attemptId, attemptText, null);
        }

        private void autosaveDraft() {
            if (!durableDrafts() || !liveDraft()) return;
            pendingDraft = newDraftVersion();
            draftQuiet = .35f;
            if (chrome != null) chrome.draftChanged();
            // The compact strip says nothing while typing; it blinks for the save and shows a failure.
            if ((chrome == null || !chrome.keepsFormOpen())
                    && NotePanelChrome.DRAFT_KEPT.contentEquals(status.getText())) setStatus("");
        }

        private void tickDraft(float delta) {
            if (pendingDraft != null && (draftQuiet -= Math.max(0f, delta)) <= 0f) flushDraft();
        }

        private void flushDraft() {
            final ChecklistTreeView.NoteDraft snapshot = pendingDraft;
            if (snapshot == null) return;
            pendingDraft = null;
            lastWriteVersion = snapshot.version;
            if (chrome != null && chrome.keepsFormOpen()) setStatus(NotePanelChrome.SAVING_DRAFT);
            notes.storeDraft(root, member, snapshot, saved -> {
                if (!liveDraft() || !snapshot.version.equals(draftVersion)) return;
                if (saved.error == null && snapshot.version.equals(saved.version)) {
                    storedVersion = saved.version;
                    setStatus(NotePanelChrome.DRAFT_KEPT);
                } else setStatus("Draft is not saved on this device.");
                controls();
            });
        }

        private void clearStoredDraft() {
            final String expected = pendingDraft == null ? draftVersion : lastWriteVersion == null ? storedVersion : lastWriteVersion;
            pendingDraft = null;
            draftVersion = storedVersion = null;
            if (expected != null && durableDrafts()) notes.clearDraft(root, member, expected, cleared -> {
                if (liveDraft() && draftVersion == null && cleared.error != null) setStatus("Could not clear the local draft.");
            });
        }

        private boolean canClose() {
            return (!loading || readingNotes) && !draftReadPending && (body.getText().isEmpty() || durablyStored())
                    && (active==null || !active.hasUncommittedEdit());
        }

        private boolean mayLeave() {
            flushDraft();
            if (canClose()) return true;
            final boolean restore = chrome != null && !loading;
            if (restore) notes.switchBlocked();
            if (needsReload) {
                if (restore) chrome.focusReload();
            } else if (restore && active != null) {
                active.revealBlockedEdit();
            } else if (restore && chrome.isAdding()) {
                chrome.showBlockedDraft();
            } else {
                setStatus(loading && !readingNotes ? "Waiting for save..." : "Save or discard this draft first.");
                if (restore) chrome.focusDraft();
            }
            return false;
        }

        private void cancelDraft() {
            if (loading) return;
            final Stage stage=getStage();
            final Actor focus=stage==null ? null : stage.getKeyboardFocus();
            final boolean restoreFocus=chrome.ownsDraftFocus(focus);
            clearStoredDraft();
            body.setText("");attemptId=null;attemptText=null;
            chrome.showForm(false);setStatus("");chrome.draftDiscarded();controls();
            if (restoreFocus && stage.getKeyboardFocus()==null) chrome.focusAdd();
        }

        private void setStatus(final String text) {
            status.setText(text);
            if (chrome!=null) chrome.status(text);
        }

        void install(ChecklistTreeView.NoteResult result) {
            disposeActiveEditor();
            revision=result.revision;count=result.notes.size();
            counted(count);
            saved.clearChildren();
            if (chrome==null) saved.add(label("Saved notes")).growX().minWidth(0).row();
            boolean first = true;
            for(final ChecklistTreeView.NoteItem item:result.notes) {
                if (chrome != null && !first) saved.add(new NoteDivider(getSkin())).growX().height(1).padTop(4).padBottom(4).row();
                first = false;
                final Actor value=chrome==null ? label(item.text) : new NoteSummaryButton(item.text,getSkin());
                value.setName("quest-saved-note:"+item.id);
                final Table line=new Table(getSkin());
                final Cell<Actor> noteSlot=line.add(value).growX().minWidth(0).padBottom(chrome == null ? 8 : 2);
                final EntryActions actions=new EntryActions(item, noteSlot, value);
                final TextButton overflow=button("...",actions::openMenu);
                overflow.setName("note-actions:"+item.id);
                if (chrome==null) {
                    line.add(overflow).minSize(48);
                    saved.add(line).growX().minWidth(0).row();
                    saved.add(actions.panel).growX().minWidth(0).row();
                } else {
                    line.row();
                    line.add(actions.panel).growX().minWidth(0).row();
                    saved.add(line).growX().minWidth(0).row();
                }
                if (chrome==null) holdSavedNote(value,actions::openMenu);
                else {
                    value.addListener(new ChangeListener() {
                        @Override public void changed(ChangeEvent event, Actor actor) {
                            if (current(request)) actions.beginEdit();
                        }
                    });
                    value.addListener(new InputListener() {
                        @Override public boolean keyDown(InputEvent event,int key) {
                            if (key!=Input.Keys.F2) return false;
                            if (current(request)) actions.beginEdit();
                            event.stop();
                            return true;
                        }
                    });
                    NoteTooltip.attach(value,getSkin(),"Edit note",false);
                }
                if (claimMenu != null && chrome==null) {
                    value.addListener(new ClickListener(Input.Buttons.LEFT) {
                        @Override public void clicked(InputEvent event,float x,float y) {
                            if(current(request))actions.beginEdit();
                        }
                    });
                }
                if (chrome != null) {
                    final Actor preview = notes.savedNotePreview(root, member, item, getSkin());
                    if (preview != null) {
                        saved.add(preview).growX().minWidth(0).row();
                    }
                }
            }
            saved.invalidateHierarchy();
            if(chrome!=null && !writeNext && getStage()!=null && getStage().getKeyboardFocus()==null && count>0)
                getStage().setKeyboardFocus(saved.findActor("quest-saved-note:"+result.notes.get(0).id));
        }
        void controls() {
            exit.setText(body.getText().isEmpty()?"Close":"Discard changes");
            exit.setDisabled(loading&&!readingNotes||active!=null);
            body.setDisabled(draftReadPending||loading||needsReload||active!=null);
            addNote.setDisabled(draftReadPending||loading||needsReload||active!=null||body.getText().trim().isEmpty()||count>=32);
            reload.setDisabled(loading||active!=null);
            if (chrome!=null) chrome.apply(loading||active!=null,!needsReload&&count<32,!addNote.isDisabled(),loading,active!=null);
            focusForWriting();
        }
        void submit() {
            if(addNote.isDisabled())return;
            pendingDraft = null; // Explicit Save writes the latest buffer and attempt immediately.
            final String draft=body.getText();
            if(attemptId==null||!draft.equals(attemptText)) {
                attemptId=java.util.UUID.randomUUID().toString();attemptText=draft;
            }
            final String id=attemptId;
            loading=true;controls();
            if (durableDrafts()) {
                final ChecklistTreeView.NoteDraft submitted = newDraftVersion();
                notes.storeDraft(root, member, submitted, saved -> {
                    if (!liveDraft() || !submitted.version.equals(draftVersion)) return;
                    if (saved.error != null || !submitted.version.equals(saved.version)) {
                        loading = false; controls(); setStatus("Draft could not be saved locally; nothing was posted.");
                        return;
                    }
                    storedVersion = saved.version;
                    appendNote(id, draft);
                });
            } else appendNote(id, draft);
        }

        private void appendNote(String id, String draft) {
            setStatus("Adding note...");
            notes.append(root,member,revision,id,draft,result->{
                if(!ownsRequest(request)||currentComposer!=this||!loading||!id.equals(attemptId))return;
                loading=false;
                if(result.error==null&&(id.equals(result.operation)||acknowledged(result,id,draft))){
                    final Actor focus = getStage() == null ? null : getStage().getKeyboardFocus();
                    // Ready for the next note, unless the user has already moved on to something else.
                    final boolean refocus = chrome != null && chrome.keepsFormOpen()
                            && (focus == null || chrome.ownsDraftFocus(focus));
                    install(result);clearStoredDraft();body.setText("");attemptId=null;attemptText=null;needsReload=false;
                    if (chrome!=null) chrome.showForm(false);
                    setStatus(chrome==null ? "Note added" : "");
                    controls();
                    if (refocus) chrome.focusDraft();
                    if (chrome != null) chrome.posted();
                } else {
                    // Never clear the draft on a failure. Reload reconciles uncertain acknowledgment.
                    needsReload=result.revision==-409||result.revision==-2||result.error==null;
                    setStatus(result.error==null?"Could not confirm note. Reload to check.":result.error);
                }
                controls();
                refreshWhenReady();
            });
        }
        private void refreshWhenReady() {
            if (refreshPending && !loading && active == null) {
                refreshPending = false;
                loadNotes(false);
            }
        }

        // A refresh is a read, not permission to navigate away or discard an unsent add.
        void refresh() { if (active==null && !loading) loadNotes(false); }

        private void loadNotes(final boolean first) {
            if(loading)return;
            readingNotes=true;
            if(first)needsReload=true;
            loading=true;controls();setStatus(first?"Loading notes...":"Reloading notes...");
            final Object ticket=new Object();
            readTicket=ticket;
            notes.load(root,member,result->{
                if(!ownsRequest(request)||currentComposer!=this||readTicket!=ticket)return;
                readTicket=null;
                loading=false;readingNotes=false;
                if (refreshPending) {
                    refreshWhenReady();
                    return;
                }
                if(result.error!=null){setStatus(result.error);controls();return;}
                install(result);needsReload=false;
                if(attemptId!=null&&acknowledged(result,attemptId,attemptText)){
                    // The receipt settles only the submitted attempt, not any newer draft.
                    final boolean matched = attemptText.equals(body.getText());
                    if (matched) { clearStoredDraft(); body.setText(""); }
                    attemptId=null;attemptText=null;
                    if (!matched) autosaveDraft();
                    setStatus(body.getText().isEmpty()?"Note added":"Earlier note added. Draft kept.");
                } else setStatus(body.getText().isEmpty()?"":durablyStored()?NotePanelChrome.DRAFT_KEPT:"Draft kept.");
                controls();
            });
        }
        private final class EntryActions {
            final ChecklistTreeView.NoteItem item;
            final Cell<Actor> noteSlot;
            final Actor savedText;
            final Table panel=new Table(getSkin());
            final Label feedback=label("");
            Label editWarning;
            String id, pendingText;
            SavedNoteEditorSlot editor;
            Button commit,cancel;
            ImageButton trash, quest;
            boolean delete, retryOnly, conflict;
            boolean openedWithStage, openedWithParent;
            NoteEditResume resumed;
            ClickAway away;
            Stage awayStage;
            boolean ending;
            long activation;
            boolean clickedAway;
            private boolean isLive() {
                if (ending || !ownsRequest(request) || currentComposer != Composer.this || active != this || !editorShown) {
                    return false;
                }
                if (openedWithStage && getStage() == null) {
                    return false;
                }
                if (openedWithParent && getParent() == null) {
                    return false;
                }
                return true;
            }
            private void activate() {
                activation++;
                ending = false;
                active = this;
                openedWithStage = getStage() != null;
                openedWithParent = getParent() != null;
            }
            private Runnable forActivation(final Runnable action) {
                final long expected = activation;
                return () -> { if (activation == expected && isLive()) action.run(); };
            }
            boolean hasUncommittedEdit() {
                return delete || retryOnly || conflict || editor!=null && !item.text.equals(editor.text());
            }
            EntryActions(ChecklistTreeView.NoteItem item, Cell<Actor> noteSlot, Actor savedText) {
                this.item=item;
                this.noteSlot=noteSlot;
                this.savedText=savedText;
            }
            boolean recoveryBlocksNewMutation() {
                if (!needsReload) return false;
                if (status.getText().length() == 0) setStatus("Reload notes before making changes.");
                if (chrome != null && !loading) {
                    notes.switchBlocked();
                    chrome.focusReload();
                }
                return true;
            }
            void beginEdit() {
                if (recoveryBlocksNewMutation()) return;
                // A long press already claimed the entry menu; its release must not start editing.
                if (loading || active == this || (active != null && chrome == null)) return;
                if (chrome != null && !mayLeave()) return;
                if (active != null) active.cancel();
                if (chrome != null && chrome.isAdding()) {
                    chrome.showForm(false);
                    setStatus("");
                }
                activate();
                controls();form(false);
            }
            private void revealBlockedEdit() {
                // Preserve any existing recovery instructions and the current caret/selection.
                if (feedback.getText().length() == 0) {
                    if (!delete && editWarning != null) {
                        editWarning.setText("Save or cancel this edit first.");
                    } else {
                        feedback.setText("Confirm or cancel deletion first.");
                    }
                }
                final Stage stage = getStage();
                if (stage != null) {
                    if (editor != null && !editor.isDisabled()) editor.focus(stage);
                    else stage.setKeyboardFocus(commit.isDisabled() ? cancel : commit);
                    chrome.revealEditor(noteSlot.getTable());
                }
            }
            void openMenu(){
                if(loading||active!=null||recoveryBlocksNewMutation())return;
                activate();
                controls();
                panel.clearChildren();
                panel.add(button("Edit",forActivation(() -> form(false)))).growX().minWidth(0).minHeight(48).row();
                panel.add(button("Delete",forActivation(() -> form(true)))).growX().minWidth(0).minHeight(48).row();
                panel.add(button("Cancel",forActivation(this::cancel))).growX().minWidth(0).minHeight(48).row();
                panel.invalidateHierarchy();
            }
            void form(boolean deleting){
                if(!isLive()||loading||recoveryBlocksNewMutation())return;
                delete=deleting;panel.clearChildren();
                boolean createdEditor = false;
                int initialCursor = 0;
                if(delete){
                    if(editor!=null) editor.setDisabled(true);
                    panel.add(label("Delete this note? This cannot be undone.")).growX().minWidth(0).row();
                }else if(editor==null){
                    // R022: Esc kept this edit earlier in the session; reopen it where it was.
                    resumed=NoteEditResume.take(notes,root,member,item.id,item.revision);
                    final String initialText = resumed != null ? resumed.text : item.text;
                    initialCursor = resumed != null ? resumed.cursor : initialText.length();
                    final SavedNoteEditorSlot[] holder = new SavedNoteEditorSlot[1];
                    editor = SavedNoteEditorSlot.open(
                            notes, root, member, item, initialText, initialCursor, getSkin(),
                            claimMenu != null,
                            () -> isLive() && editor != null && editor == holder[0],
                            () -> stageGeneration,
                            () -> chrome != null && !loading && !retryOnly && !conflict,
                            () -> delete,
                            () -> {
                                if (editWarning != null && !hasUncommittedEdit()) {
                                    editWarning.setText("");
                                }
                            },
                            this::send,
                            this::escapeEdit,
                            this::cancel,
                            () -> {
                                if (chrome != null) {
                                    cancelDelete();
                                } else {
                                    escapeEdit();
                                }
                            },
                            () -> form(true),
                            ChecklistNoteRow::controlKeyDown);
                    holder[0] = editor;
                    createdEditor = true;
                    if (claimMenu == null) {
                        panel.add(editor.actor()).growX().minWidth(0).minHeight(80).row();
                    } else {
                        noteSlot.setActor(editor.actor()).minHeight(80);
                        // Cell replacement appends the field after its actions in Tab order.
                        if (chrome!=null) editor.actor().setZIndex(0);
                    }
                }
                feedback.setText("");
                if (chrome==null || delete) panel.add(feedback).growX().minWidth(0).row();
                commit=button(delete?"Delete note":claimMenu==null?"Save":"Done",forActivation(this::send));
                cancel=button("Cancel",forActivation(this::cancel));
                if(chrome!=null && !delete) {
                    commit=NoteToolbarIcon.create(getSkin(),NoteToolbarIcon.Kind.SAVE,"Save","Save (Ctrl+Enter)",forActivation(this::send));
                    cancel=NoteToolbarIcon.create(getSkin(),NoteToolbarIcon.Kind.CANCEL,"Cancel","Cancel (Esc)",forActivation(this::cancel));
                    trash=NoteToolbarIcon.create(getSkin(),NoteToolbarIcon.Kind.TRASH,"Delete note",forActivation(() -> {
                        if (!loading && !retryOnly && !conflict) form(true);
                    }));
                    if (notes instanceof ChecklistTreeView.CommentPromotion
                            && ((ChecklistTreeView.CommentPromotion) notes).canPromote(root, member)) {
                        quest=NoteToolbarIcon.create(getSkin(),NoteToolbarIcon.Kind.QUEST,"Make it a quest",forActivation(this::promote));
                        editWarning = NotePanelChrome.addInlineActions(panel, commit, cancel, trash, quest);
                    } else {
                        editWarning = NotePanelChrome.addInlineActions(panel, commit, cancel, trash);
                    }
                    panel.add(feedback).growX().minWidth(0).row();
                } else {
                    if(chrome!=null) {
                        cancel=button("Cancel",forActivation(this::cancelDelete));
                        final long expectedActivation = activation;
                        commit.addListener(new InputListener() {
                            @Override public boolean keyDown(InputEvent event,int key) {
                                if (activation != expectedActivation || !isLive()) return false;
                                if (key==Input.Keys.ESCAPE) cancelDelete();
                                else if (key==Input.Keys.ENTER || key==Input.Keys.NUMPAD_ENTER) send();
                                else return false;
                                event.stop();
                                return true;
                            }
                        });
                    }
                    panel.add(commit).growX().minWidth(0).minHeight(48).row();
                    panel.add(cancel).growX().minWidth(0).minHeight(48).row();
                    if(chrome!=null && getStage()!=null) getStage().setKeyboardFocus(commit);
                }
                if(!delete&&claimMenu!=null){
                    if (chrome==null) panel.add(label("Ctrl+Enter: Done  |  Esc: Cancel")).growX().minWidth(0).row();
                    noteSlot.getTable().invalidateHierarchy();
                    editor.setDisabled(false);
                    if(getStage()!=null) {
                        editor.focusForForm(getStage(), initialCursor, createdEditor && resumed != null);
                        if (chrome!=null) {
                            chrome.revealEditor(noteSlot.getTable());
                            if (away == null) {
                                away = new ClickAway(() -> isLive() && away != null,
                                        () -> clickedAway = true, noteSlot.getTable());
                                awayStage = getStage();
                                awayStage.addCaptureListener(away);
                            }
                        }
                    }
                }
                resumed=null;
                panel.invalidateHierarchy();
            }
            void cancelDelete() {
                if(loading||!isLive())return;
                if(retryOnly||conflict){cancel();return;}
                // An earlier rejected delete has no relationship to an eventual edit action.
                id=null;pendingText=null;
                form(false);
            }
            void promote() {
                if (!isLive() || loading || retryOnly || conflict || recoveryBlocksNewMutation()) return;
                if (editor == null || !item.text.equals(editor.text())) {
                    revealBlockedEdit();
                    return;
                }
                loading = true;
                controls();
                feedback.setText("Adding quest...");
                lockEditor(true);
                ((ChecklistTreeView.CommentPromotion) notes).promote(root, member, item, result -> {
                    if (!isLive() || !loading) return;
                    loading = false;
                    if (result.error == null && item.id.equals(result.operation)) {
                        finishEditor();
                        active = null;
                        install(result);
                        setStatus("");
                    } else {
                        conflict = result.revision == -409 || result.revision == -2;
                        feedback.setText(result.error);
                        lockEditor(conflict);
                        cancel.setDisabled(false);
                    }
                    controls();
                    refreshWhenReady();
                });
            }
            private void lockEditor(final boolean locked) {
                commit.setDisabled(locked);
                cancel.setDisabled(locked);
                trash.setDisabled(locked);
                quest.setDisabled(locked);
                if (editor != null) {
                    editor.setDisabled(locked);
                }
            }
            void send(){
                if(!isLive()||loading||conflict||(!retryOnly&&recoveryBlocksNewMutation()))return;
                final String value=delete?"":(editor==null?"":editor.text());
                if (editWarning != null) {
                    editWarning.setText("");
                }
                if(!delete&&claimMenu!=null&&id==null&&value.equals(item.text)){cancel();return;}
                if(!delete&&value.trim().isEmpty()){feedback.setText("Enter note text before saving.");return;}
                if(id==null||(!retryOnly&&!value.equals(pendingText))){
                    id=java.util.UUID.randomUUID().toString();pendingText=value;
                }
                final String operation=id;
                final String body=retryOnly?pendingText:value;
                loading=true;controls();
                commit.setDisabled(true);cancel.setDisabled(true);
                if(trash!=null)trash.setDisabled(true);
                if(quest!=null)quest.setDisabled(true);
                if(editor!=null)editor.setDisabled(true);
                feedback.setText(delete?"Deleting note...":"Saving edit...");
                notes.change(root,member,item.revision,operation,item.id,body,delete,result->{
                    if(!isLive()||!loading||!operation.equals(id))return;
                    loading=false;
                    if ("Waiting for save...".contentEquals(status.getText())) setStatus("");
                    if(result.error==null&&operation.equals(result.operation)){
                        NoteEditResume.forget(notes,root,member,item.id);
                        final boolean wasDelete = delete;
                        final boolean hadFocus = finishEditor();
                        active=null;install(result);
                        if (!wasDelete && hadFocus && chrome != null && getStage() != null) {
                            final Actor updated = saved.findActor("quest-saved-note:" + item.id);
                            if (updated != null) {
                                getStage().setKeyboardFocus(updated);
                            }
                        }
                        setStatus(chrome!=null?"":wasDelete?"Note deleted":"Note updated");
                    }else{
                        conflict=result.revision==-409;
                        retryOnly=result.revision==-2||result.error==null;
                        feedback.setText(conflict?"This note changed. Cancel and reload before trying again."
                                :retryOnly?"Couldn't confirm the change. Retry to verify.":result.error);
                        cancel.setDisabled(false);commit.setDisabled(conflict);
                        if(trash!=null)trash.setDisabled(conflict||retryOnly);
                        if(quest!=null)quest.setDisabled(conflict||retryOnly);
                        if(editor!=null)editor.setDisabled(delete||retryOnly);
                    }
                    controls();
                    refreshWhenReady();
                });
            }
            /// Esc closes the edit but keeps changed text for this session (R022). Cancel discards.
            void escapeEdit(){
                if(loading||!isLive())return;
                if (!retryOnly && !conflict && keepChangedEdit()) closeEdit();
                else cancel();
            }
            private boolean keepChangedEdit() {
                if (editor == null || delete) return false;
                final String text = editor.text();
                if (item.text.equals(text)) return false;
                NoteEditResume.keep(notes, root, member, item.id, item.revision, text, editor.cursorPosition());
                return true;
            }
            void cancel(){
                if(loading||!isLive())return;
                NoteEditResume.forget(notes,root,member,item.id);
                closeEdit();
            }
            private void closeEdit(){
                final boolean requiresReload=conflict||retryOnly;
                detachEditor();
                active=null;panel.clearChildren();panel.invalidateHierarchy();controls();
                if(chrome!=null && getStage()!=null) getStage().setKeyboardFocus(savedText);
                if(requiresReload){
                    needsReload=true;
                    setStatus("Reload notes to check the current state.");
                    controls();
                }
                refreshWhenReady();
            }
            private boolean finishEditor() {
                ending = true;
                final boolean hadFocus = clearEditorFocus();
                removeClickAway();
                if (editor != null) {
                    final SavedNoteEditorSlot closing = editor;
                    editor = null;
                    closing.actor().remove();
                    closing.end();
                }
                commit = cancel = null;
                trash = quest = null;
                id = pendingText = null;
                delete = retryOnly = conflict = false;
                clickedAway = false;
                return hadFocus;
            }
            private void detachEditor() {
                ending = true;
                clearEditorFocus();
                removeClickAway();
                if (editor != null) {
                    final SavedNoteEditorSlot closing = editor;
                    editor = null;
                    if (claimMenu != null && noteSlot.getActor() == closing.actor()) {
                        noteSlot.setActor(savedText).minHeight(Value.minHeight);
                        noteSlot.getTable().invalidateHierarchy();
                    } else {
                        closing.actor().remove();
                    }
                    closing.end();
                }
                commit = cancel = null;
                trash = quest = null;
                id = pendingText = null;
                delete = retryOnly = conflict = false;
                clickedAway = false;
            }
            private void removeClickAway() {
                if (away != null) {
                    final ClickAway listener = away;
                    away = null;
                    if (awayStage != null) awayStage.removeCaptureListener(listener);
                    awayStage = null;
                }
            }
            boolean clearEditorFocus(){
                final Stage stage = getStage();
                if (stage == null) {
                    return false;
                }
                final Actor focused = stage.getKeyboardFocus();
                if (focused != null && (focused == commit || focused == cancel
                        || focused == trash || focused == quest
                        || (editor != null && editor.ownsFocus(focused)))) {
                    stage.setKeyboardFocus(null);
                    if(com.badlogic.gdx.Gdx.input!=null)com.badlogic.gdx.Gdx.input.setOnscreenKeyboardVisible(false);
                    return true;
                }
                return false;
            }
        }
        boolean acknowledged(ChecklistTreeView.NoteResult result,String id,String text) {
            for(final ChecklistTreeView.NoteItem value:result.notes)
                if(value.id.equals(id)&&value.text.equals(text))return true;
            return false;
        }
    }

    private static boolean controlKeyDown() {
        return com.badlogic.gdx.Gdx.input!=null &&
                (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                 || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT));
    }

    private void holdSavedNote(Actor actor,Runnable open) {
        TitleHold.attach(actor, attached, open);
    }

    /** Holding the title calls the host; when it handles the hold, the release must not open notes. */
    void titleHold(final String key, final Supplier<Predicate<String>> action) {
        if (title == null) {
            return;
        }
        TitleHold.attach(title, attached, () -> {
            final Predicate<String> current = action.get();
            if (current != null && current.test(key)) {
                title.getClickListener().cancel();
            }
        });
    }
    private boolean ownsRequest(int value) {
        return generation==value && retained.getAsBoolean();
    }

    private boolean current(int value) {return ownsRequest(value) && attached.getAsBoolean();}
    private Label label(String s) {final Label out=new Label(s,getSkin());out.setWrap(true);return out;}
    private TextButton button(String text,Runnable run) {
        final TextButton out=new TextButton(text,getSkin());
        out.getLabel().setWrap(true);
        out.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent e,Actor a) {if (!out.isDisabled()) run.run();}
        });
        return out;
    }
}
