package net.wti.ui.quest.impl;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.Align;
import java.util.function.Supplier;

/** Compact presentation only. The composer owns the draft, transport, and acknowledgement. */
final class NotePanelChrome {
    private final Table detail, form;
    private final NoteTextArea body;
    private final Label status;
    private final Label draftWarning;
    private final Button unfold, reload;
    private final Button save, cancel, closePanel;
    private final boolean editorFirst = Boolean.getBoolean("lifequest.practice.noteEditorFirst");
    private final Cell<Table> recoveryAction;
    private final Table compactRecovery;
    private Cell<Button> compactSave, compactCancel;
    private Cell<Actor> shareCell, copiedCell;
    /** Editor-first only: the one row of buttons, between the description and the field. */
    private Table bar;
    private Button help, share;
    /** As tall as the comment bubble, which stands at the start of this row. */
    static final float BAR_WIDTH = 48, BAR_HEIGHT = 34;
    static final float COPIED_SECONDS = 2;
    private DraftDot dot;
    static final String SAVING_DRAFT = "Saving draft on this device...";
    static final String DRAFT_KEPT = "Draft saved on this device.";
    private static final String HELP = "The disk or Ctrl+Enter posts your comment. Until then it is a draft, kept on this device. The dot is brown while you have changes and green once they are kept. Enter starts a new line. The cross discards the draft.";
    private static final Color EDGE = new Color(.45f, .55f, .72f, .75f);
    private static final float COLLAPSED_HEIGHT = 32;
    private static final float DOT_SIZE = 18, DOT_STRIP = 12;
    /** Editor-first only: the box around the text. */
    private Table frame;
    private final Cell<?> bodyCell;
    private boolean collapsed;
    private boolean editing;
    private final Cell<Table> formSlot;
    private final Cell<Label> statusSlot;
    private float editorWidth, editorHeight, viewportHeight;

    NotePanelChrome(final Table detail, final NoteTextArea body, final Label status, final Runnable submit,
                    final Runnable refresh, final Runnable close, final Runnable cancelDraft,
                    final Runnable controls) {
        this.detail=detail; this.body=body; this.status=status;
        final Skin skin=detail.getSkin();
        form=new Table(skin);
        final Table strip=new Table(skin);
        // The host currently presents an LTR interface and exposes no layout direction.
        strip.left().padLeft(12);
        unfold=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.PENCIL,"Add note",()->{
            showForm(true);controls.run();
        });
        unfold.setName("note-pane-add");
        reload=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.RELOAD,"Reload notes",refresh);
        save=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.SAVE,editorFirst ? "Save note" : "Save","Save note (Ctrl+Enter)",submit);
        cancel=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.CANCEL,"Cancel","Discard unsaved draft",cancelDraft);
        closePanel=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.CANCEL,"Close subquest","Close subquest",true,close);
        if (!editorFirst) {
            strip.add(closePanel).minSize(48);
            strip.add(unfold).minSize(48);
            strip.add(reload).minSize(48);
            detail.add(strip).growX().minWidth(0).row();
        }
        formSlot=detail.add((Table)null).growX().minWidth(0);detail.row();
        statusSlot=detail.add((Label)null).growX().minWidth(0);detail.row();

        if (editorFirst) {
            // The bubble beside it says what this is, so the field needs an edge but no name.
            bar = new Table(skin);
            bar.setName("quest-note-actions");
            bar.left();
            form.add(bar).growX().minWidth(0).height(BAR_HEIGHT).padBottom(2).row();
            dot = new DraftDot(skin);
            // The dot floats over the bottom right corner of the box, in a strip the text leaves free.
            frame = new Table(skin) {
                @Override public void layout() {
                    super.layout();
                    dot.setBounds(getWidth() - DOT_SIZE - 3, 0, DOT_SIZE, DOT_SIZE);
                }
            };
            frame.setName("quest-note-frame");
            frame.setBackground(OutlineDrawable.of(skin, EDGE));
            bodyCell = frame.add(body.viewport()).growX().minWidth(0).pad(1);
            frame.addActor(dot);
            form.add(frame).growX().minWidth(0).padBottom(2);
        } else {
            bodyCell = form.add(body.viewport()).growX().minWidth(0).minHeight(80).padBottom(2);
        }
        form.row();
        if (editorFirst) {
            body.setMessageText("Add comment");
            final Label hint = new Label(HELP, skin.get(Label.LabelStyle.class));
            hint.setName("quest-note-key-help");
            hint.setWrap(true);
            final Cell<Label> helpSlot = form.add((Label)null).growX().minWidth(0); form.row();
            help = NoteToolbarIcon.create(skin, NoteToolbarIcon.Kind.INFO, "Help", HELP, true, () -> {
                helpSlot.setActor(helpSlot.getActor() == null ? hint : null);
                detail.invalidateHierarchy();
            });
            shareCell = bar.add((Actor) null);
            bar.add(help).size(BAR_WIDTH, BAR_HEIGHT);
            copiedCell = bar.add((Actor) null);
            compactSave = bar.add((Button) null);
            compactCancel = bar.add((Button) null);
            draftWarning = warning(bar);
            compactRecovery = new Table(skin);
            compactRecovery.left().add(reload).minSize(48);
            recoveryAction = form.add((Table) null).growX().minWidth(0); form.row();
            formSlot.setActor(form);
            collapse(true);
        } else {
            draftWarning = addInlineActions(form, save, cancel);
            recoveryAction = null;
            compactRecovery = null;
        }
        refreshToolbar();
    }

    boolean isAdding() { return formSlot.getActor()!=null; }

    boolean ownsDraftFocus(final Actor focus) {
        return focus != null && focus.isDescendantOf(form);
    }

    /** One short line while the draft is empty. The cursor may already wait in it; typing makes room. */
    private void updateCollapsed() {
        if (!editorFirst) return;
        final boolean empty = body.getText().isEmpty();
        if (empty != collapsed) {
            collapse(empty);
        }
    }

    private void collapse(final boolean value) {
        collapsed = value;
        body.setCollapsed(value);
        bodyCell.left().minHeight(value ? COLLAPSED_HEIGHT : 80).padBottom(value ? 1 : DOT_STRIP);
        // The empty line centers its prompt, with or without the cursor; text starts at the left.
        body.setAlignment(value ? Align.center : Align.left);
        detail.invalidateHierarchy();
    }

    /** Adds the button that copies the quest's address. A quest without one yet keeps the button, disabled. */
    void share(final Supplier<String> link) {
        if (!editorFirst) return;
        final boolean known = link.get() != null;
        share = NoteToolbarIcon.create(detail.getSkin(), NoteToolbarIcon.Kind.SHARE, "Share",
                known ? "Copy link" : "No link yet", () -> copy(link.get()));
        share.setDisabled(!known);
        shareCell.setActor(share).size(BAR_WIDTH, BAR_HEIGHT);
    }

    private void copy(final String link) {
        if (link == null) return;
        Gdx.app.getClipboard().setContents(link);
        final Label copied = new Label("Link copied", detail.getSkin().get(Label.LabelStyle.class));
        copied.setName("quest-note-copied");
        copied.setTouchable(Touchable.disabled);
        copiedCell.setActor(copied).padLeft(6).padRight(6);
        copied.addAction(Actions.delay(COPIED_SECONDS, Actions.run(() -> {
            if (copiedCell.getActor() == copied) copiedCell.setActor(null).pad(0);
            detail.invalidateHierarchy();
        })));
        detail.invalidateHierarchy();
    }

    void checkDraftResize() {
        updateCollapsed();
        checkResize(form);
    }

    void showForm(final boolean value) {
        if (editorFirst) {
            if (value) focusDraft();
            return;
        }
        final Stage stage=detail.getStage();
        if (!value && stage!=null && stage.getKeyboardFocus()==body) stage.setKeyboardFocus(null);
        formSlot.setActor(value ? form : null);
        refreshToolbar();
        detail.invalidateHierarchy();
        if (value && stage!=null) {
            form.setZIndex(1);
            focusDraft();
        }
    }

    void focusDraft() {
        final Stage stage = body.getStage();
        if (stage == null || body.isDisabled()) return;
        stage.setKeyboardFocus(body);
        updateCollapsed();
        revealEditor(form);
    }

    void showBlockedDraft() {
        draftWarning.setText("Save or discard this draft first.");
        focusDraft();
    }

    void focusReload() {
        final Stage stage = reload.getStage();
        if (stage == null || reload.isDisabled()) return;
        stage.setKeyboardFocus(reload);
        revealEditor(reload);
    }

    void focusAdd() {
        if (editorFirst) { focusDraft(); return; }
        final Stage stage=unfold.getStage();
        if (stage!=null && !unfold.isDisabled()) stage.setKeyboardFocus(unfold);
    }

    void apply(boolean blocked, boolean canAdd, boolean canSubmit, boolean pending, boolean editing) {
        if (body.getText().isEmpty()) {
            draftWarning.setText("");
        }
        unfold.setDisabled(blocked || !canAdd || formSlot.getActor()!=null);
        reload.setDisabled(blocked);
        save.setDisabled(!canSubmit);
        cancel.setDisabled(pending);
        if (editorFirst) {
            final boolean hasText = !editing && !body.getText().isEmpty();
            if ((compactSave.getActor() != null) != hasText) {
                compactSave.setActor(hasText ? save : null).size(hasText ? BAR_WIDTH : 0, hasText ? BAR_HEIGHT : 0);
                compactCancel.setActor(hasText ? cancel : null).size(hasText ? BAR_WIDTH : 0, hasText ? BAR_HEIGHT : 0);
                detail.invalidateHierarchy();
            }
            final Table recovery = !editing && !canAdd && !pending ? compactRecovery : null;
            if (recoveryAction.getActor() != recovery) {
                recoveryAction.setActor(recovery);
                detail.invalidateHierarchy();
            }
        }
        if (this.editing!=editing) {
            this.editing=editing;
            refreshToolbar();
        }
        if (editorFirst) {
            updateCollapsed();
        }
    }

    // Only follow a focused row on resize. Normal scrolling belongs to the user.
    void checkResize(Actor editor) {
        final Stage stage=editor.getStage();
        final Actor focus=stage==null ? null : stage.getKeyboardFocus();
        if (focus==null || !focus.isDescendantOf(editor)) return;
        final ScrollPane pane=editor.firstAscendant(ScrollPane.class);
        if (pane!=null && (editorWidth!=editor.getWidth() || editorHeight!=editor.getHeight()
                || viewportHeight!=pane.getHeight())) {
            revealEditor(editor);
        }
    }

    // Keep the resize measurements on the whole row, even when only its focused control fits.
    void revealEditor(Actor editor) {
        final ScrollPane pane=editor.firstAscendant(ScrollPane.class);
        if (pane==null) return;
        pane.validate();
        editorWidth=editor.getWidth();
        editorHeight=editor.getHeight();
        viewportHeight=pane.getHeight();
        final Actor content=pane.getActor();
        if (content==null || !editor.isDescendantOf(content)) return;
        final float available = pane.getScrollHeight();
        Actor target = editor;
        float height = editorHeight;
        // A new note's status is the next row below the form. Saved notes already include feedback.
        if (editor == form && statusSlot.getActor() != null) height += status.getHeight();
        if (height > available) {
            final Stage stage = editor.getStage();
            final Actor focus = stage == null ? null : stage.getKeyboardFocus();
            if (focus == null || !focus.isDescendantOf(editor)) return;
            target = focus instanceof NoteTextArea ? ((NoteTextArea) focus).viewport() : focus;
            height = target.getHeight();
        }
        // Scene2D coordinates start at the bottom, while scrollY starts at the top.
        final float top = content.getHeight() - target.localToAscendantCoordinates(content,
                new Vector2(0, target.getHeight())).y;
        pane.setScrollY(MathUtils.clamp(pane.getScrollY(), top + Math.min(height, available) - available, top));
        pane.updateVisualScroll();
    }

    private void refreshToolbar() {
        final boolean canClose = !isAdding() && !editing;
        closePanel.setVisible(canClose);
        closePanel.setDisabled(!canClose);
    }

    /** Keep textbox actions inside its scrolling row, not in the notes header. */
    static Label addInlineActions(final Table row, final Button... actions) {
        final Table strip = new Table(row.getSkin());
        strip.left();
        for (final Button action : actions) {
            strip.add(action).minSize(48);
        }
        final Label warning = warning(strip);
        row.add(strip).growX().minWidth(0).row();
        return warning;
    }

    /** Keep the warning in the same visible row as the two ways to resolve it. */
    private static Label warning(final Table strip) {
        final Label.LabelStyle style = new Label.LabelStyle(strip.getSkin().get(Label.LabelStyle.class));
        style.fontColor = new Color(1f, .8f, .34f, 1f);
        final Label warning = new Label("", style);
        warning.setName("quest-note-warning");
        warning.setTouchable(Touchable.disabled);
        warning.setWrap(true);
        strip.add(warning).growX().minWidth(0).padLeft(6);
        return warning;
    }

    boolean keepsFormOpen() { return editorFirst; }

    /** The field differs from what is kept on this device. */
    void draftChanged() {
        if (dot != null) dot.changed();
    }

    void draftDiscarded() {
        if (dot != null) dot.hide();
    }

    /** The comment itself is saved, not just its draft. */
    void posted() {
        if (dot != null) {
            dot.changed();
            dot.kept();
        }
        updateCollapsed();
    }

    void status(final String text) {
        draftWarning.setText("");
        final Label shown;
        if (dot != null) {
            final boolean saved = text.isEmpty() || DRAFT_KEPT.equals(text);
            final boolean waiting = SAVING_DRAFT.equals(text) || "Loading notes...".equals(text)
                    || "Reloading notes...".equals(text) || "Adding note...".equals(text);
            if (DRAFT_KEPT.equals(text)) {
                dot.kept();
            } else if (text.isEmpty()) {
                dot.settle();
            } else if (!waiting) {
                dot.hide();
            }
            shown = saved || waiting ? null : status;
        } else {
            shown = text.isEmpty() ? null : status;
        }
        if (statusSlot.getActor() != shown) {
            statusSlot.setActor(shown);
            detail.invalidateHierarchy();
        }
    }

}
