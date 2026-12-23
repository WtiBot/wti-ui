package net.wti.ui.quest.impl;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.Align;

/** Compact presentation only. The composer owns the draft, transport, and acknowledgement. */
final class NotePanelChrome {
    private final Table detail, form;
    private final NoteTextArea body;
    private final Label status;
    private final Label draftWarning;
    private final Button unfold, reload;
    private final Button save, cancel, closePanel;
    private final boolean editorFirst = Boolean.getBoolean("lifequest.practice.noteEditorFirst");
    private final Cell<Table> draftActions, recoveryAction;
    private final Table compactDraft, compactRecovery;
    private Cell<Button> compactSave, compactCancel;
    private Label savedState;
    private static final String HELP = "Saved means on this device, not posted. Disk or Ctrl+Enter posts. Enter inserts a new line. Cross discards the draft.";
    private static final float COLLAPSED_HEIGHT = 44;
    /** Editor-first only: one box that draws around the text and its buttons (WTI-UI-02 note editor). */
    private Table frame;
    private Drawable frameBackground, frameFocused;
    private final Cell<ScrollPane> bodyCell;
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
            frame = new Table(skin);
            frame.setName("quest-note-frame");
            // The field's own background moves to the frame, so its buttons sit inside the box.
            final TextField.TextFieldStyle own = new TextField.TextFieldStyle(body.getStyle());
            frameBackground = own.background;
            frameFocused = own.focusedBackground != null ? own.focusedBackground : own.background;
            own.background = own.focusedBackground = null;
            body.setStyle(own);
            frame.setBackground(frameBackground);
            body.addListener(new FocusListener() {
                @Override public void keyboardFocusChanged(FocusEvent event, Actor actor, boolean focused) {
                    frame.setBackground(focused ? frameFocused : frameBackground);
                }
            });
            // The legend: a comment icon on the box, its word only in the tooltip.
            final Image legend = new Image(NoteToolbarIcon.drawable(skin, NoteToolbarIcon.Kind.COMMENT));
            legend.setName("quest-note-legend");
            NoteTooltip.attach(legend, skin, "Comments", true);
            legend.addListener(new ClickListener() {
                @Override public void clicked(InputEvent event, float x, float y) { focusDraft(); }
            });
            frame.add(legend).size(18).top().left().padLeft(6).padTop(12).padRight(2);
            bodyCell = frame.add(body.viewport()).growX().minWidth(0).minHeight(80);
            frame.row();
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
            final Button help = textButton(skin, "?", () -> {
                helpSlot.setActor(helpSlot.getActor() == null ? hint : null);
                detail.invalidateHierarchy();
            });
            help.setName("Help");
            NoteTooltip.attachHelp(help, skin, HELP);
            compactDraft = new Table(skin);
            draftWarning = addInlineActions(compactDraft, help, save, cancel);
            final Table compactStrip = (Table) draftWarning.getParent();
            compactSave = compactStrip.getCell(save);
            compactCancel = compactStrip.getCell(cancel);
            final Label.LabelStyle badgeStyle = new Label.LabelStyle(skin.get(Label.LabelStyle.class));
            savedState = new Label("", badgeStyle);
            savedState.setName("quest-note-saved");
            savedState.setFontScale(.8f);
            compactStrip.add(savedState).padLeft(4);
            // Inside the box, below the typing area: the box's fat bottom pad.
            draftActions = frame.add((Table) null).colspan(2).growX().minWidth(0); frame.row();
            compactRecovery = new Table(skin);
            compactRecovery.left().add(reload).minSize(48);
            recoveryAction = form.add((Table) null).growX().minWidth(0); form.row();
            formSlot.setActor(form);
            collapse(true);
        } else {
            draftWarning = addInlineActions(form, save, cancel);
            draftActions = recoveryAction = null;
            compactDraft = compactRecovery = null;
        }
        refreshToolbar();
    }

    private static Button textButton(Skin skin, String label, Runnable action) {
        final TextButton button = new TextButton(label, skin);
        button.setName(label);
        button.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) {
                if (!button.isDisabled()) action.run();
            }
        });
        return button;
    }

    boolean isAdding() { return formSlot.getActor()!=null; }

    boolean ownsDraftFocus(final Actor focus) {
        return focus != null && focus.isDescendantOf(form);
    }

    /** Small until used: one short line while the draft is empty and focus is elsewhere. */
    private void updateCollapsed() {
        if (!editorFirst) return;
        final Stage stage = body.getStage();
        final boolean idle = body.getText().isEmpty() && (stage == null || !ownsDraftFocus(stage.getKeyboardFocus()));
        if (idle != collapsed) collapse(idle);
    }

    private void collapse(final boolean value) {
        collapsed = value;
        body.setCollapsed(value);
        // Full width either way, so the box lines up with its row; the empty line centers its prompt.
        bodyCell.minHeight(value ? COLLAPSED_HEIGHT : 80);
        body.setAlignment(value ? Align.center : Align.left);
        placeDraftActions();
        detail.invalidateHierarchy();
    }

    private void placeDraftActions() {
        final Table draft = !editing && !collapsed ? compactDraft : null;
        if (draftActions.getActor() != draft) {
            draftActions.setActor(draft);
            detail.invalidateHierarchy();
        }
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
            final boolean hasText = !body.getText().isEmpty();
            if ((compactSave.getActor() != null) != hasText) {
                compactSave.setActor(hasText ? save : null).minSize(hasText ? 48 : 0);
                compactCancel.setActor(hasText ? cancel : null).minSize(hasText ? 48 : 0);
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
            placeDraftActions();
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
        // Keep the warning in the same visible row as the two ways to resolve it.
        final Label.LabelStyle style = new Label.LabelStyle(row.getSkin().get(Label.LabelStyle.class));
        style.fontColor = new Color(1f, .8f, .34f, 1f);
        final Label warning = new Label("", style);
        warning.setName("quest-note-warning");
        warning.setTouchable(Touchable.disabled);
        warning.setWrap(true);
        strip.add(warning).growX().minWidth(0).padLeft(6);
        row.add(strip).growX().minWidth(0).row();
        return warning;
    }

    boolean keepsFormOpen() { return editorFirst; }

    void status(final String text) {
        draftWarning.setText("");
        if (savedState != null) {
            final boolean saved = "Draft saved on this device.".equals(text);
            final boolean waiting = "Loading notes...".equals(text) || "Reloading notes...".equals(text)
                    || "Adding note...".equals(text);
            savedState.setText(saved ? "Saved" : waiting ? "Wait" : "");
            savedState.setColor(saved ? new Color(.50f, .85f, .60f, 1f) : Color.LIGHT_GRAY);
            statusSlot.setActor(text.isEmpty() || saved || waiting ? null : status);
        } else statusSlot.setActor(text.isEmpty() ? null : status);
        detail.invalidateHierarchy();
    }

}
