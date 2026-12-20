package net.wti.ui.quest.impl;

import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextArea;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.Value;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;

/** Compact presentation only. The composer owns the draft, transport, and acknowledgement. */
final class NotePanelChrome {
    private final Table detail, form, strip;
    private final TextArea body;
    private final Label status;
    private final TextButton unfold;
    private final Button reload;
    private final Button save, cancel, closePanel;
    private boolean editing;
    private final Cell<Button> saveSlot, cancelSlot;
    private final Cell<Table> formSlot, stripSlot;
    private final Cell<Label> statusSlot;

    NotePanelChrome(final Table detail, final TextArea body, final Label status, final Runnable submit,
                    final Runnable refresh, final Runnable close, final Runnable cancelDraft,
                    final Runnable controls) {
        this.detail=detail; this.body=body; this.status=status;
        final Skin skin=detail.getSkin();
        form=new Table(skin);
        strip=new Table(skin);
        // The host currently presents an LTR interface and exposes no layout direction.
        strip.left().padLeft(12);
        unfold=icon(skin,"+ Note","Add note","note-pane-add",()->{
            showForm(true);controls.run();
        });
        reload=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.RELOAD,"Reload notes",refresh);
        save=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.SAVE,"Save",submit);
        cancel=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.CANCEL,"Cancel",cancelDraft);
        closePanel=NoteToolbarIcon.create(skin,NoteToolbarIcon.Kind.CANCEL,"Close subquest",close);
        saveSlot=strip.add((Button)null);cancelSlot=strip.add((Button)null);
        strip.add(unfold).size(96,48);
        strip.add(reload).minSize(48);
        stripSlot=detail.add(strip).growX().minWidth(0);detail.row();
        formSlot=detail.add((Table)null).growX().minWidth(0);detail.row();
        statusSlot=detail.add((Label)null).growX().minWidth(0);detail.row();

        form.add(body).growX().minWidth(0).minHeight(80).row();
        refreshToolbar();
    }

    boolean isAdding() { return formSlot.getActor()!=null; }

    void showForm(final boolean value) {
        final Stage stage=detail.getStage();
        if (!value && stage!=null && stage.getKeyboardFocus()==body) stage.setKeyboardFocus(null);
        formSlot.setActor(value ? form : null);
        refreshToolbar();
        detail.invalidateHierarchy();
        if (value && stage!=null) stage.setKeyboardFocus(body);
    }

    void focusAdd() {
        final Stage stage=unfold.getStage();
        if (stage!=null && !unfold.isDisabled()) stage.setKeyboardFocus(unfold);
    }

    void apply(boolean blocked, boolean canAdd, boolean canSubmit, boolean pending, boolean editing) {
        unfold.setDisabled(blocked || !canAdd || formSlot.getActor()!=null);
        reload.setDisabled(blocked);
        save.setDisabled(!canSubmit);
        cancel.setDisabled(pending);
        if (this.editing!=editing) {
            this.editing=editing;
            refreshToolbar();
        }
    }

    Table editor(TextArea edit, Button commit, Button dismiss, Button trash) {
        final Table editor=new Table(detail.getSkin());
        editor.setName("quest-note-editor");
        final Table actions=new Table(detail.getSkin());
        actions.add(commit).size(48);
        actions.add(dismiss).size(48);
        actions.add(trash).size(48);
        editor.add(actions).left().padLeft(4).row();
        editor.add(edit).growX().minWidth(0).minHeight(80).row();
        return editor;
    }

    // Focus reveals the field alone. Include its actions when both fit in the viewport.
    void revealEditor(Actor editor) {
        final ScrollPane pane=editor.firstAscendant(ScrollPane.class);
        if (pane==null) return;
        pane.validate();
        final Actor content=pane.getActor();
        if (content==null || !editor.isDescendantOf(content) || editor.getHeight()>pane.getScrollHeight()) return;
        // Scene2D coordinates start at the bottom, while scrollY starts at the top.
        final float bottom=content.getHeight()-editor.localToAscendantCoordinates(content,new Vector2()).y;
        pane.setScrollY(MathUtils.clamp(pane.getScrollY(),bottom-pane.getScrollHeight(),bottom-editor.getHeight()));
        pane.updateVisualScroll();
    }

    private void refreshToolbar() {
        final boolean adding = formSlot.getActor()!=null;
        // Keep the strip in traversal order ahead of the saved notes.
        strip.setVisible(!editing);
        stripSlot.height(editing ? Value.zero : Value.prefHeight);
        setControl(saveSlot, adding ? save : null);
        setControl(cancelSlot, adding ? cancel : closePanel);
        // Cell replacements append to the child list used for keyboard traversal.
        cancelSlot.getActor().setZIndex(0);
        if (adding) save.setZIndex(0);
        detail.invalidateHierarchy();
    }

    private static void setControl(Cell<Button> slot, Button actor) {
        if(slot.getActor()==actor) return;
        slot.setActor(actor).minSize(actor==null ? 0 : 48);
    }

    void status(final String text) {
        statusSlot.setActor(text.isEmpty() ? null : status);
        detail.invalidateHierarchy();
    }

    private static TextButton icon(final Skin skin, final String glyph, final String description,
                                   final String actorName, final Runnable action) {
        final TextButton button=new TextButton(glyph,skin);
        button.setName(actorName);
        NoteTooltip.attachAbove(button,skin,description,false);
        button.addListener(new ChangeListener() {
            @Override public void changed(ChangeEvent event, Actor actor) { action.run(); }
        });
        return button;
    }
}
