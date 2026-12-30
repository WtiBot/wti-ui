package net.wti.ui.quest.impl;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/// Manages one mounted saved-note editor session inside {@link ChecklistNoteRow}: either an optional
/// host-supplied {@link ChecklistTreeView.Notes.SavedNoteEditor} or the built-in {@link NoteTextArea}.
///
/// Guarantees no cast of a custom editor actor to {@code TextArea}, scoped callbacks that go inert
/// immediately when the edit ends or the row switches, and at-most-once {@code dispose()} on cleanup.
final class SavedNoteEditorSlot {
    private final BooleanSupplier liveSession;
    private final LongSupplier stageGeneration;
    private NoteTextArea builtIn;
    private ChecklistTreeView.Notes.SavedNoteEditor custom;
    private Actor mounted;
    private InputListener customKeyListener;
    private boolean disabled;
    private boolean ended;

    private SavedNoteEditorSlot(final BooleanSupplier liveSession, final LongSupplier stageGeneration) {
        this.liveSession = liveSession;
        this.stageGeneration = stageGeneration;
    }

    /// Opens a saved-note editor for one edit session. Falls back to {@link NoteTextArea} whenever
    /// the host does not implement {@link ChecklistTreeView.Notes.SavedNoteEditorFactory} or returns null.
    static SavedNoteEditorSlot open(
            final ChecklistTreeView.Notes notes,
            final String rootKey,
            final String memberId,
            final ChecklistTreeView.NoteItem item,
            final String initialText,
            final int initialCursor,
            final Skin skin,
            final boolean installKeys,
            final BooleanSupplier liveSession,
            final LongSupplier stageGeneration,
            final BooleanSupplier canDelete,
            final BooleanSupplier deleting,
            final Runnable onChanged,
            final Runnable onSave,
            final Runnable onEscape,
            final Runnable onCancel,
            final Runnable onCancelDelete,
            final Runnable onRequestDelete,
            final BooleanSupplier controlDown) {
        final SavedNoteEditorSlot slot = new SavedNoteEditorSlot(liveSession, stageGeneration);
        if (notes instanceof ChecklistTreeView.Notes.SavedNoteEditorFactory) {
            final ChecklistTreeView.Notes.SavedNoteEditorCallbacks callbacks = slot.createCallbacks(
                    deleting, onChanged, onSave, onEscape, onCancel, onCancelDelete);
            final ChecklistTreeView.Notes.SavedNoteEditor created =
                    ((ChecklistTreeView.Notes.SavedNoteEditorFactory) notes).createSavedNoteEditor(
                            rootKey, memberId, item, initialText, initialCursor, skin, callbacks);
            if (created != null) {
                final Actor actor = created.actor();
                if (actor != null) {
                    slot.attachCustom(created, actor, installKeys, canDelete, deleting,
                            onSave, onEscape, onCancelDelete, onRequestDelete, controlDown);
                    return slot;
                }
                created.dispose();
            }
        }
        slot.attachBuiltIn(initialText, skin, installKeys, canDelete, deleting,
                onChanged, onSave, onEscape, onCancelDelete, onRequestDelete, controlDown);
        return slot;
    }

    private ChecklistTreeView.Notes.SavedNoteEditorCallbacks createCallbacks(
            final BooleanSupplier deleting,
            final Runnable onChanged,
            final Runnable onSave,
            final Runnable onEscape,
            final Runnable onCancel,
            final Runnable onCancelDelete) {
        return new ChecklistTreeView.Notes.SavedNoteEditorCallbacks() {
            @Override
            public void changed() {
                if (acceptsCommands()) {
                    onChanged.run();
                }
            }

            @Override
            public void requestSave() {
                if (deleting.getAsBoolean() || isDisabled()) return;
                afterStableMount(() -> {
                    if (!deleting.getAsBoolean() && !isDisabled()) onSave.run();
                });
            }

            @Override
            public void requestEscape() {
                afterStableMount(() -> {
                    if (deleting.getAsBoolean()) onCancelDelete.run();
                    else onEscape.run();
                });
            }

            @Override
            public void requestCancel() {
                if (deleting.getAsBoolean()) return;
                afterStableMount(() -> {
                    if (!deleting.getAsBoolean()) onCancel.run();
                });
            }
        };
    }

    // A factory can retain callbacks even if it declined the slot.
    private boolean acceptsCommands() {
        return custom != null && isActive();
    }

    // Scene2D can send focus loss before mutating the parent/stage. A custom actor
    // command runs only after that event stack unwinds and only on the same mount.
    private void afterStableMount(final Runnable action) {
        if (!acceptsCommands() || com.badlogic.gdx.Gdx.app == null) return;
        final long origin = stageGeneration.getAsLong();
        com.badlogic.gdx.Gdx.app.postRunnable(() -> {
            if (origin == stageGeneration.getAsLong() && isActive()) action.run();
        });
    }

    private void attachCustom(
            final ChecklistTreeView.Notes.SavedNoteEditor editor,
            final Actor actor,
            final boolean installKeys,
            final BooleanSupplier canDelete,
            final BooleanSupplier deleting,
            final Runnable onSave,
            final Runnable onEscape,
            final Runnable onCancelDelete,
            final Runnable onRequestDelete,
            final BooleanSupplier controlDown) {
        this.custom = editor;
        this.mounted = actor;
        if (actor.getName() == null) {
            actor.setName("quest-note-edit");
        }
        if (!installKeys) {
            return;
        }
        // Use a regular (bubble) listener so a rich editor can handle Escape or Ctrl+S first,
        // while unhandled keys still fall through to the row's normal shortcuts.
        customKeyListener = new InputListener() {
            @Override
            public boolean keyDown(final InputEvent event, final int key) {
                if (event.isHandled() || !isActive()) {
                    return false;
                }
                if (key == Input.Keys.ESCAPE) {
                    if (deleting.getAsBoolean()) {
                        onCancelDelete.run();
                    } else {
                        onEscape.run();
                    }
                } else if (key == Input.Keys.F8 && canDelete.getAsBoolean()) {
                    if (!deleting.getAsBoolean()) {
                        onRequestDelete.run();
                    }
                } else if (controlDown.getAsBoolean()
                        && (key == Input.Keys.ENTER || key == Input.Keys.NUMPAD_ENTER || key == Input.Keys.S)) {
                    if (deleting.getAsBoolean() || isDisabled()) {
                        return false;
                    }
                    onSave.run();
                } else {
                    return false;
                }
                event.stop();
                return true;
            }
        };
        actor.addListener(customKeyListener);
    }

    private void attachBuiltIn(
            final String initialText,
            final Skin skin,
            final boolean installKeys,
            final BooleanSupplier canDelete,
            final BooleanSupplier deleting,
            final Runnable onChanged,
            final Runnable onSave,
            final Runnable onEscape,
            final Runnable onCancelDelete,
            final Runnable onRequestDelete,
            final BooleanSupplier controlDown) {
        builtIn = new NoteTextArea(initialText, skin);
        builtIn.setName("quest-note-edit");
        builtIn.setMaxLength(4096);
        mounted = builtIn.viewport();
        if (!installKeys) {
            return;
        }
        builtIn.addListener(new ChangeListener() {
            @Override
            public void changed(final ChangeEvent event, final Actor actor) {
                if (isActive()) {
                    onChanged.run();
                }
            }
        });
        builtIn.addCaptureListener(new InputListener() {
            @Override
            public boolean keyDown(final InputEvent event, final int key) {
                if (!isActive()) {
                    return false;
                }
                if (key == Input.Keys.ESCAPE) {
                    if (deleting.getAsBoolean()) {
                        onCancelDelete.run();
                    } else {
                        onEscape.run();
                    }
                } else if (key == Input.Keys.F8 && canDelete.getAsBoolean()) {
                    if (!deleting.getAsBoolean()) {
                        onRequestDelete.run();
                    }
                } else if ((key == Input.Keys.ENTER || key == Input.Keys.NUMPAD_ENTER)
                        && controlDown.getAsBoolean()) {
                    onSave.run();
                } else {
                    return false;
                }
                event.stop();
                return true;
            }

            @Override
            public boolean keyTyped(final InputEvent event, final char key) {
                if ((key != '\r' && key != '\n') || !controlDown.getAsBoolean()) {
                    return false;
                }
                event.stop();
                return true;
            }
        });
    }

    private boolean isActive() {
        return !ended && mounted != null && liveSession.getAsBoolean();
    }

    /// Actor mounted into the row's edit slot.
    Actor actor() {
        return mounted;
    }

    /// Exact current text without trimming or normalization.
    String text() {
        if (builtIn != null) {
            return builtIn.getText();
        }
        final String value = custom == null ? "" : custom.text();
        return value == null ? "" : value;
    }

    /// Current caret offset for session resume on Escape.
    int cursorPosition() {
        if (builtIn != null) {
            return builtIn.getCursorPosition();
        }
        return custom == null ? 0 : custom.cursorPosition();
    }

    /// Disables or re-enables editing during save, delete confirmation, or conflict recovery.
    void setDisabled(final boolean value) {
        disabled = value;
        if (builtIn != null) {
            builtIn.setDisabled(value);
        } else if (custom != null) {
            custom.setDisabled(value);
        }
    }

    /// Whether editing is currently disabled.
    boolean isDisabled() {
        if (builtIn != null) {
            return builtIn.isDisabled();
        }
        return disabled;
    }

    /// Focuses this editor without moving the caret (used when revealing a blocked edit).
    void focus(final Stage stage) {
        if (stage == null) {
            return;
        }
        if (builtIn != null) {
            stage.setKeyboardFocus(builtIn);
        } else if (custom != null) {
            custom.focus(stage);
        }
    }

    /// Focuses this editor when opening the edit form or returning from cancelled delete confirmation.
    void focusForForm(final Stage stage, final int cursor, final boolean useGivenCursor) {
        if (stage == null) {
            return;
        }
        if (builtIn != null) {
            stage.setKeyboardFocus(builtIn);
            builtIn.setCursorPosition(useGivenCursor ? cursor : builtIn.getText().length());
        } else if (custom != null) {
            custom.focus(stage);
        }
    }

    /// True if {@code focused} is this editor or a descendant inside a custom editor actor.
    boolean ownsFocus(final Actor focused) {
        if (focused == null) {
            return false;
        }
        if (builtIn != null) {
            return focused == builtIn;
        }
        return mounted != null && focused.isDescendantOf(mounted);
    }

    /// Detaches listeners and invokes the custom editor's {@code dispose()} at most once.
    void end() {
        if (ended) {
            return;
        }
        ended = true;
        if (mounted != null && customKeyListener != null) {
            mounted.removeListener(customKeyListener);
            customKeyListener = null;
        }
        if (custom != null) {
            custom.dispose();
        }
    }
}
