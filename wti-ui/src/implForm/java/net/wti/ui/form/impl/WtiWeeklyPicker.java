package net.wti.ui.form.impl;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import net.wti.ui.gdx.theme.GdxTheme;

import java.util.Collections;
import java.util.Objects;

/// One render-thread draft per stable host rule. Install KeyboardFocusScope for Tab and button keys.
/// The host validates Monday and zone against its canonical rule before accepting all five values.
public final class WtiWeeklyPicker extends Table {
    public interface Submit {
        /// Return null to accept the exact draft or a message to keep editing.
        String apply(int intervalWeeks, int weekdayMask, FormDate anchorMonday, int minuteOfDay, String zoneId);
    }

    private final Submit submit;
    private final WtiFormFieldDuration<String> weeks;
    private final WtiFormFieldTemporal<FormDate> monday;
    private final WtiFormFieldTemporal<Integer> time;
    private final TextButton[] days = new TextButton[7];
    private final TextField zone;
    private final Label error;
    private FormDuration<String> interval, acceptedInterval;
    private FormDate date, acceptedDate;
    private int minute, acceptedMinute, acceptedMask;
    private String acceptedZone;
    private boolean submitting;

    public WtiWeeklyPicker(final GdxTheme theme, final int intervalWeeks, final int weekdayMask,
                           final FormDate anchorMonday, final int minuteOfDay, final String zoneId,
                           final Submit submit) {
        this(theme, intervalWeeks, weekdayMask, anchorMonday, minuteOfDay, zoneId, submit, true);
    }

    public WtiWeeklyPicker(final GdxTheme theme, final int intervalWeeks, final int weekdayMask,
                           final FormDate anchorMonday, final int minuteOfDay, final String zoneId,
                           final Submit submit, final boolean showActions) {
        super(theme.getSkin());
        this.submit = Objects.requireNonNull(submit);
        if (weekdayMask < 1 || weekdayMask > 127) {
            throw new IllegalArgumentException("Expected at least one ISO weekday");
        }
        acceptedInterval = new FormDuration<>(intervalWeeks, "weeks");
        acceptedDate = Objects.requireNonNull(anchorMonday);
        acceptedMinute = minuteOfDay;
        acceptedMask = weekdayMask;
        acceptedZone = Objects.requireNonNull(zoneId);
        weeks = new WtiFormFieldDuration<>(theme, Collections.singletonList("weeks"),
                () -> acceptedInterval, value -> interval = value);
        monday = WtiFormFieldTemporal.date(theme, "yyyy-MM-dd", () -> acceptedDate, value -> date = value);
        time = WtiFormFieldTemporal.time(theme, () -> acceptedMinute, value -> minute = value);
        field("Every (weeks)", weeks, weeks.getEditor());
        field("Anchor Monday", monday, monday.getEditor());
        final String[] names = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        final Table toggles = new Table();
        for (int i = 0; i < days.length; i++) {
            days[i] = new TextButton(names[i], getSkin());
            days[i].setProgrammaticChangeEvents(false);
            toggles.add(days[i]).uniformX().growX();
        }
        add(toggles).colspan(2).growX().row();
        field("Local time", time, time.getEditor());
        zone = new TextField("", getSkin());
        add("Time zone").left();
        add(zone).minWidth(0).growX().row();
        error = new Label("", getSkin());
        error.setWrap(true);
        add(error).colspan(2).growX().row();
        if (showActions) {
            add(action("Apply", this::commit)).growX();
            add(action("Cancel", this::cancel)).growX();
            addCaptureListener(new InputListener() {
                @Override
                public boolean keyDown(final InputEvent event, final int key) {
                    if (key == Keys.ESCAPE) {
                        cancel();
                    } else if (event.getTarget() instanceof TextField && (key == Keys.ENTER || key == Keys.NUMPAD_ENTER)) {
                        commit();
                    } else {
                        return false;
                    }
                    event.stop();
                    return true;
                }

                @Override
                public boolean keyTyped(final InputEvent event, final char character) {
                    if (character != '\r' && character != '\n') {
                        return false;
                    }
                    event.stop();
                    return true;
                }
            });
        }
        cancel();
    }

    // Keep each typed field's validation and listeners, with one action row for the whole draft.
    private void field(final String label, final WtiFormField<?> field, final TextField editor) {
        field.clearChildren();
        field.add(editor).minWidth(0).growX().row();
        field.add(field.getErrorMessage()).growX().left();
        add(label).left();
        add(field).minWidth(0).growX().row();
    }

    private TextButton action(final String label, final Runnable run) {
        final TextButton button = new TextButton(label, getSkin());
        button.addListener(new ChangeListener() {
            @Override
            public void changed(final ChangeEvent event, final Actor actor) {
                event.cancel();
                run.run();
            }
        });
        return button;
    }

    public TextField getIntervalEditor() { return weeks.getEditor(); }
    public TextField getMondayEditor() { return monday.getEditor(); }
    public TextField getTimeEditor() { return time.getEditor(); }
    public TextField getZoneEditor() { return zone; }
    public Label getErrorMessage() { return error; }

    /** Disable every interactive field while the host is saving or no longer owns its selection. */
    public void setFieldsDisabled(final boolean disabled) {
        for (final TextField field : new TextField[]{getIntervalEditor(), getMondayEditor(), getTimeEditor(), zone}) {
            field.setDisabled(disabled);
        }
        for (final TextButton day : days) {
            day.setDisabled(disabled);
        }
    }


    public void cancel() {
        if (submitting) {
            return;
        }
        interval = acceptedInterval;
        date = acceptedDate;
        minute = acceptedMinute;
        weeks.cancel();
        monday.cancel();
        time.cancel();
        zone.setText(acceptedZone);
        for (int i = 0; i < days.length; i++) {
            days[i].setChecked((acceptedMask & (1 << i)) != 0);
        }
        error.setText("");
    }

    public boolean commit() {
        if (submitting) {
            return false;
        }
        error.setText("");
        if (!weeks.commit() || !monday.commit() || !time.commit()) {
            return false;
        }
        int mask = 0;
        for (int i = 0; i < days.length; i++) {
            if (days[i].isChecked()) {
                mask |= 1 << i;
            }
        }
        final String zoneId = zone.getText();
        if (mask == 0 || zoneId.trim().isEmpty()) {
            error.setText(mask == 0 ? "Select a weekday" : "Enter a time zone");
            return false;
        }
        if (interval.equals(acceptedInterval) && date.equals(acceptedDate) && minute == acceptedMinute
                && mask == acceptedMask && zoneId.equals(acceptedZone)) {
            return true;
        }
        submitting = true;
        try {
            final String reason = submit.apply(interval.amount, mask, date, minute, zoneId);
            if (reason != null) {
                error.setText(reason.isEmpty() ? "Schedule rejected" : reason);
                return false;
            }
            acceptedInterval = interval;
            acceptedDate = date;
            acceptedMinute = minute;
            acceptedMask = mask;
            acceptedZone = zoneId;
            return true;
        } finally {
            submitting = false;
        }
    }
}
