package net.wti.ui.demo.wtilang.editor.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.editor.WtiEditableRegion;
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme;

/// Reusable Scene2D panel for scoped inline/separate WTI-lang embed body editing.
///
/// Renders a compact header bar with active region label, {@link net.wti.ui.components.wti.doc.WtiDocPath},
/// dirty indicator (`*` / `Saved`), action buttons (`Undo`, `Redo`, `Save`, `Reopen`, `Close`),
/// a zero-height collapsible warning/error banner, and a bounded {@link ScopedWtiTextArea}
/// viewport. Decoupled from controller and document-store internals via {@link Listener}.
public final class WtiScopedEditorPanel extends Table {

    /// Host callback interface for edits, history navigation, save/reopen, and panel closing.
    public interface Listener {

        /// Invoked after user edits inside the text area (suppressed during programmatic updates).
        void onTextChanged(String text, int caretPosition, float scrollY);

        /// Invoked when the user triggers Undo via button or `Ctrl+Z`.
        void onUndo();

        /// Invoked when the user triggers Redo via button, `Ctrl+Shift+Z`, or `Ctrl+Y`.
        void onRedo();

        /// Invoked when the user triggers Save via button or `Ctrl+S`.
        void onSave();

        /// Invoked when the user clicks Reopen to reset the active draft from the current source.
        void onReopen();

        /// Invoked when the user clicks Close or presses `Esc`.
        void onCloseEditor();
    }

    private static final Listener NO_OP_LISTENER = new Listener() {
        @Override
        public void onTextChanged(String text, int caretPosition, float scrollY) {
        }

        @Override
        public void onUndo() {
        }

        @Override
        public void onRedo() {
        }

        @Override
        public void onSave() {
        }

        @Override
        public void onReopen() {
        }

        @Override
        public void onCloseEditor() {
        }
    };

    private final WtiDemoShellTheme theme;
    private final Listener listener;
    private final Label headerLabel;
    private final TextButton undoButton;
    private final TextButton redoButton;
    private final TextButton saveButton;
    private final TextButton reopenButton;
    private final TextButton closeButton;
    private final Table errorSlot;
    private final Table errorBanner;
    private final Label errorLabel;
    private final ScopedWtiTextArea textArea;

    private WtiEditableRegion activeRegion;
    private boolean panelOpen;
    private boolean dirty;
    private boolean errorVisible;
    private boolean suppressTextChangeEvents;
    private String headerText = "";
    private String errorText = "";

    /// Constructs an initially hidden and zero-height collapsed scoped editor panel.
    public WtiScopedEditorPanel(WtiDemoShellTheme theme, Listener listener) {
        if (theme == null) {
            throw new IllegalArgumentException("theme must not be null");
        }
        this.theme = theme;
        this.listener = listener == null ? NO_OP_LISTENER : listener;

        this.headerLabel = new Label("", theme.getUi());
        this.headerLabel.setEllipsis(true);
        this.headerLabel.setAlignment(Align.left);

        this.undoButton = createActionButton("Undo", new Runnable() {
            @Override
            public void run() {
                WtiScopedEditorPanel.this.listener.onUndo();
            }
        });
        this.redoButton = createActionButton("Redo", new Runnable() {
            @Override
            public void run() {
                WtiScopedEditorPanel.this.listener.onRedo();
            }
        });
        this.saveButton = createActionButton("Save", new Runnable() {
            @Override
            public void run() {
                WtiScopedEditorPanel.this.listener.onSave();
            }
        });
        this.reopenButton = createActionButton("Reopen", new Runnable() {
            @Override
            public void run() {
                WtiScopedEditorPanel.this.listener.onReopen();
            }
        });
        this.closeButton = createActionButton("Close", new Runnable() {
            @Override
            public void run() {
                WtiScopedEditorPanel.this.listener.onCloseEditor();
            }
        });

        this.undoButton.setDisabled(true);
        this.redoButton.setDisabled(true);

        this.errorLabel = new Label("", labelStyleWithoutBackground(theme.getWarning()));
        this.errorLabel.setWrap(true);
        this.errorLabel.setAlignment(Align.topLeft);

        this.errorBanner = new Table();
        if (theme.getWarning().background != null) {
            this.errorBanner.setBackground(theme.getWarning().background);
        }
        this.errorBanner.add(errorLabel).growX().minWidth(0f).top().left().pad(6f, 10f, 6f, 10f);
        this.errorBanner.setVisible(false);

        this.errorSlot = new Table();
        this.errorSlot.top().left();

        this.textArea = new ScopedWtiTextArea(theme.getEditorField(), theme.getScrollPane());
        this.textArea.setShortcutListener(new ScopedWtiTextArea.ShortcutListener() {
            @Override
            public void onUndo() {
                WtiScopedEditorPanel.this.listener.onUndo();
            }

            @Override
            public void onRedo() {
                WtiScopedEditorPanel.this.listener.onRedo();
            }

            @Override
            public void onSave() {
                WtiScopedEditorPanel.this.listener.onSave();
            }

            @Override
            public void onEscape() {
                WtiScopedEditorPanel.this.listener.onCloseEditor();
            }
        });
        this.textArea.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (suppressTextChangeEvents || !panelOpen) {
                    return;
                }
                WtiScopedEditorPanel.this.listener.onTextChanged(
                        textArea.getText(),
                        getCaretPosition(),
                        getViewportScrollY());
            }
        });

        buildLayout();
        setVisible(false);
        setTouchable(Touchable.disabled);
    }

    private TextButton createActionButton(String label, final Runnable action) {
        final TextButton button = new TextButton(label, theme.getButton());
        button.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                // Separate ClickListeners still fire when disabled; guard explicitly.
                if (!button.isDisabled()) {
                    action.run();
                }
            }
        });
        return button;
    }

    private void buildLayout() {
        if (theme.getPanel() != null) {
            setBackground(theme.getPanel());
        }
        top().left();

        final Table headerBar = new Table();
        if (theme.getBar() != null) {
            headerBar.setBackground(theme.getBar());
        }
        headerBar.pad(6f, 10f, 6f, 10f);
        headerBar.add(headerLabel).growX().minWidth(0f).left().padRight(8f);
        headerBar.add(undoButton).height(28f).padRight(4f);
        headerBar.add(redoButton).height(28f).padRight(4f);
        headerBar.add(saveButton).height(28f).padRight(4f);
        headerBar.add(reopenButton).height(28f).padRight(4f);
        headerBar.add(closeButton).height(28f);

        add(buildDivider()).height(1f).growX().row();
        add(headerBar).growX().minWidth(0f).row();
        add(buildDivider()).height(1f).growX().row();
        add(errorSlot).growX().minWidth(0f).row();
        add(textArea.getViewport()).growX().minWidth(0f).pad(6f, 10f, 8f, 10f);
    }

    private Table buildDivider() {
        final Table line = new Table();
        if (theme.getDivider() != null) {
            line.setBackground(theme.getDivider());
        }
        line.setHeight(1f);
        return line;
    }

    /// Opens the editor panel for `region` and populates text, caret, scroll offset, history
    /// button states, and optional error banner without firing a spurious `onTextChanged` event.
    public void showRegion(
            WtiEditableRegion region,
            String text,
            int caret,
            float scrollY,
            boolean dirty,
            boolean canUndo,
            boolean canRedo,
            String errorMessage) {
        if (region == null) {
            throw new IllegalArgumentException("region must not be null");
        }
        this.activeRegion = region;
        this.panelOpen = true;
        setVisible(true);
        setTouchable(Touchable.enabled);

        updateUndoRedoState(canUndo, canRedo, dirty);
        if (errorMessage != null && !errorMessage.trim().isEmpty()) {
            showError(errorMessage);
        } else {
            clearError();
        }

        setEditorContent(text, caret, scrollY);
        invalidateHierarchy();
    }

    /// Collapses and hides the editor panel and clears keyboard/scroll focus owned by it.
    ///
    /// Preserves the underlying {@link ScopedWtiTextArea} text so drafts are not silently lost.
    public void hidePanel() {
        final Stage stage = getStage();
        if (stage != null) {
            final Actor keyboardFocus = stage.getKeyboardFocus();
            if (keyboardFocus != null && (keyboardFocus == textArea || keyboardFocus.isDescendantOf(this))) {
                stage.setKeyboardFocus(null);
            }
            final Actor scrollFocus = stage.getScrollFocus();
            if (scrollFocus != null
                    && (scrollFocus == textArea.getViewport() || scrollFocus.isDescendantOf(this))) {
                final ScrollPane parentPane = getParent() == null
                        ? null
                        : getParent().firstAscendant(ScrollPane.class);
                stage.setScrollFocus(parentPane);
            }
        }
        this.panelOpen = false;
        this.activeRegion = null;
        this.dirty = false;
        this.undoButton.setDisabled(true);
        this.redoButton.setDisabled(true);
        clearError();
        this.headerText = "";
        this.headerLabel.setText("");
        setVisible(false);
        setTouchable(Touchable.disabled);
        invalidateHierarchy();
    }

    /// @return true when the scoped editor panel is currently open and visible
    public boolean isPanelOpen() {
        return panelOpen;
    }

    /// Requests Stage keyboard focus for the {@link ScopedWtiTextArea} when attached to a Stage.
    public void focusEditor() {
        final Stage stage = getStage();
        if (stage != null) {
            stage.setKeyboardFocus(textArea);
        }
    }

    /// Updates Undo/Redo button disabled flags and the header dirty marker (`*` / `Saved`).
    public void updateUndoRedoState(boolean canUndo, boolean canRedo, boolean dirty) {
        this.dirty = dirty;
        this.undoButton.setDisabled(!canUndo);
        this.redoButton.setDisabled(!canRedo);
        refreshHeaderText();
    }

    /// Programmatically updates text, caret, and scroll offset (for undo, redo, or reopen)
    /// without firing {@link Listener#onTextChanged(String, int, float)}.
    public void setEditorContent(String text, int caret, float scrollY) {
        final String safeText = text == null ? "" : text;
        suppressTextChangeEvents = true;
        try {
            // Settle banner/header layout before computing viewport maxY when already sized.
            if (getWidth() > 0f && getHeight() > 0f) {
                validate();
            }
            textArea.restoreContent(safeText, caret, scrollY);
            if (getWidth() > 0f && getHeight() > 0f) {
                validate();
                if (needsLayout()) {
                    validate();
                }
            }
        } finally {
            suppressTextChangeEvents = false;
        }
    }

    /// Displays a parse/structural/stale error banner above the text editor.
    ///
    /// A null or blank message clears and collapses the banner instead.
    public void showError(String message) {
        if (message == null || message.trim().isEmpty()) {
            clearError();
            return;
        }
        this.errorText = message;
        this.errorVisible = true;
        this.errorLabel.setText(message);
        this.errorBanner.setVisible(true);
        this.errorSlot.clearChildren();
        this.errorSlot.add(errorBanner).growX().minWidth(0f);
        this.errorSlot.invalidateHierarchy();
    }

    /// Clears and collapses the warning/error banner back to zero height.
    public void clearError() {
        this.errorText = "";
        this.errorVisible = false;
        this.errorLabel.setText("");
        this.errorBanner.setVisible(false);
        this.errorSlot.clearChildren();
        this.errorSlot.invalidateHierarchy();
    }

    @Override
    public float getPrefHeight() {
        if (!panelOpen) {
            return 0f;
        }
        return super.getPrefHeight();
    }

    @Override
    public float getMinHeight() {
        if (!panelOpen) {
            return 0f;
        }
        return super.getMinHeight();
    }

    private void refreshHeaderText() {
        if (activeRegion == null) {
            this.headerText = "";
            this.headerLabel.setText("");
            return;
        }
        final String labelPart = activeRegion.getLabel().isEmpty()
                ? "(unnamed)"
                : activeRegion.getLabel();
        final String dirtyMarker = dirty ? "*" : "Saved";
        this.headerText = labelPart + "  [" + activeRegion.getDocPath() + "]  " + dirtyMarker;
        this.headerLabel.setText(this.headerText);
    }

    /// Builds a warning-banner label style reusing font/color without duplicating the banner background.
    private static LabelStyle labelStyleWithoutBackground(LabelStyle base) {
        return new LabelStyle(base.font, base.fontColor);
    }

    public ScopedWtiTextArea getTextArea() {
        return textArea;
    }

    public String getErrorText() {
        return errorText;
    }

    public boolean isErrorVisible() {
        return errorVisible;
    }

    public int getCaretPosition() {
        return textArea.getCursorPosition();
    }

    public float getViewportScrollY() {
        return textArea.getViewport().getScrollY();
    }

    public String getHeaderText() {
        return headerText;
    }

    public boolean isDirty() {
        return dirty;
    }

    public TextButton getUndoButton() {
        return undoButton;
    }

    public TextButton getRedoButton() {
        return redoButton;
    }

    public TextButton getSaveButton() {
        return saveButton;
    }

    public TextButton getReopenButton() {
        return reopenButton;
    }

    public TextButton getCloseButton() {
        return closeButton;
    }

    public WtiEditableRegion getActiveRegion() {
        return activeRegion;
    }
}
