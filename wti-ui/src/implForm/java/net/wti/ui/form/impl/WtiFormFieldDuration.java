package net.wti.ui.form.impl;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Array;
import net.wti.ui.form.api.FieldType;
import net.wti.ui.gdx.theme.GdxTheme;
import xapi.fu.In1;
import xapi.fu.In1Out1;
import xapi.fu.Out1;

/// Edits a positive duration on the render thread. Amount and unit stay local until
/// Apply or Enter in the amount field. Escape and Cancel reload the host binding.
/// Attach pure validators for host limits. The setter receives accepted changes only.
public final class WtiFormFieldDuration<U> extends WtiFormField<FormDuration<U>> {
    private final TextField editor;
    private final SelectBox<U> units;
    private FormDuration<U> accepted;
    private boolean resetting;
    private boolean submitting;

    /// Choices use their display text. A null initial value starts empty with the first unit.
    public WtiFormFieldDuration(final GdxTheme theme, final Iterable<U> choices,
                                final Out1<FormDuration<U>> getter, final In1<FormDuration<U>> setter) {
        super(theme, FieldType.duration, getter, setter);
        final Array<U> items = new Array<>();
        for (final U choice : choices) {
            if (choice == null || items.contains(choice, false)) {
                throw new IllegalArgumentException("Expected distinct non-null duration units");
            }
            items.add(choice);
        }
        if (items.size == 0) {
            throw new IllegalArgumentException("Expected at least one duration unit");
        }
        editor = new TextField("", theme.getSkin());
        editor.setMessageText("Amount");
        editor.setProgrammaticChangeEvents(true);
        units = new SelectBox<>(theme.getSkin());
        units.setItems(items);
        add(editor).minWidth(0).growX();
        add(units).padLeft(6);
        row();
        errorMessage.setWrap(true);
        add(errorMessage).colspan(2).growX().left();
        row();
        add(action("Apply", this::commit)).growX();
        add(action("Cancel", this::cancel)).padLeft(6).growX();

        final ChangeListener inspectDraft = new ChangeListener() {
            @Override
            public void changed(final ChangeEvent event, final Actor actor) {
                if (!resetting) {
                    inspect(false);
                }
            }
        };
        editor.addListener(inspectDraft);
        units.addListener(inspectDraft);
        addCaptureListener(new InputListener() {
            @Override
            public boolean keyDown(final InputEvent event, final int key) {
                if (key == Keys.ESCAPE && units.getScrollPane().getStage() == null) {
                    cancel();
                } else if (event.getTarget() == editor && (key == Keys.ENTER || key == Keys.NUMPAD_ENTER)) {
                    commit();
                } else {
                    return false;
                }
                event.stop();
                return true;
            }

            @Override
            public boolean keyTyped(final InputEvent event, final char character) {
                if (event.getTarget() == editor && (character == '\r' || character == '\n')) {
                    event.stop();
                    return true;
                }
                return false;
            }
        });
        cancel();
    }

    private TextButton action(final String label, final Runnable run) {
        final TextButton button = new TextButton(label, theme.getSkin());
        button.addListener(new ChangeListener() {
            @Override
            public void changed(final ChangeEvent event, final Actor actor) {
                event.cancel();
                run.run();
            }
        });
        return button;
    }

    /// Amount editor for host focus and selection.
    public TextField getEditor() {
        return editor;
    }

    /// Unit selection changes the draft only.
    public SelectBox<U> getUnitSelector() {
        return units;
    }

    @Override
    public void addValidator(final In1Out1<FormDuration<U>, String> validator) {
        super.addValidator(validator);
        inspect(false);
    }

    /// Reload both controls from the current binding without submitting.
    public void cancel() {
        if (submitting) {
            return;
        }
        final FormDuration<U> value = getter.out1();
        if (value != null && !units.getItems().contains(value.unit, false)) {
            throw new IllegalArgumentException("Duration unit is not among the choices");
        }
        resetting = true;
        try {
            accepted = value;
            units.setSelected(value == null ? units.getItems().first() : value.unit);
            editor.setText(value == null ? "" : Integer.toString(value.amount));
        } finally {
            resetting = false;
        }
        inspect(false);
    }

    /// Recheck dynamic limits at submission. Rejected drafts remain editable.
    public boolean commit() {
        if (resetting || submitting) {
            return false;
        }
        final FormDuration<U> value = inspect(true);
        if (value == null) {
            return false;
        }
        if (!value.equals(accepted)) {
            submitting = true;
            try {
                setter.in(value);
                accepted = value;
            } finally {
                submitting = false;
            }
        }
        return true;
    }

    private FormDuration<U> inspect(final boolean required) {
        final String text = editor.getText();
        if (text.isEmpty()) {
            errorMessage.setText(required ? "Enter an amount" : "");
            return null;
        }
        final int amount;
        try {
            amount = Integer.parseInt(text);
        } catch (final NumberFormatException invalid) {
            errorMessage.setText("Enter a positive whole number up to 2147483647");
            return null;
        }
        if (amount <= 0 || text.charAt(0) == '+') {
            errorMessage.setText("Enter a positive whole number");
            return null;
        }
        final FormDuration<U> value = new FormDuration<>(amount, units.getSelected());
        return validate(value) ? value : null;
    }
}
