package net.wti.ui.controls.date;

import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Consumer;

/// Render-thread modal for choosing a civil date. The host supplies its initial date and
/// inclusive limits (null means unbounded). Navigation edits a draft, not the host; only
/// confirmation calls onPick, once, after Dialog restores the previous Stage focus.
public final class WtiDatePicker extends Dialog {
    private final Locale locale;
    private final LocalDate initialDate;
    private final LocalDate minimum;
    private final LocalDate maximum;
    private final Consumer<LocalDate> onPick;
    private final DateTimeFormatter monthFormat;
    private final DateTimeFormatter dateFormat;
    private final Label monthTitle;
    private final Label draftLabel;
    private final TextButton previous;
    private final TextButton next;
    private final Label[] tiles = new Label[CivilCalendarMonth.COLUMNS * CivilCalendarMonth.ROWS];
    private final Label.LabelStyle dayStyle;
    private final Label.LabelStyle selectedStyle;
    private final Label.LabelStyle unavailableStyle;
    private LocalDate draft;
    private CivilCalendarMonth grid;
    private boolean finished;
    private Runnable dismissal = () -> {};

    public WtiDatePicker(final Skin skin, final String title, final Locale locale, final LocalDate initialDate,
                         final LocalDate minimumDate, final LocalDate maximumDate, final Consumer<LocalDate> onPick) {
        super(Objects.requireNonNull(title, "title"), Objects.requireNonNull(skin, "skin"));
        this.locale = Objects.requireNonNull(locale, "locale");
        minimum = minimumDate == null ? LocalDate.MIN : minimumDate;
        maximum = maximumDate == null ? LocalDate.MAX : maximumDate;
        if (minimum.isAfter(maximum)) {
            throw new IllegalArgumentException("Minimum date must not be after maximum date");
        }
        this.initialDate = clamp(Objects.requireNonNull(initialDate, "initialDate"));
        this.onPick = Objects.requireNonNull(onPick, "onPick");
        monthFormat = DateTimeFormatter.ofPattern("LLLL uuuu", locale);
        dateFormat = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale);
        setMovable(false);

        final Label.LabelStyle base = skin.get(Label.LabelStyle.class);
        final TextButton.TextButtonStyle buttonStyle = skin.get(TextButton.TextButtonStyle.class);
        final Label.LabelStyle activeFallback = new Label.LabelStyle(base);
        activeFallback.background = buttonStyle.up;
        final Label.LabelStyle selectedFallback = new Label.LabelStyle(activeFallback);
        if (buttonStyle.checked != null) {
            selectedFallback.background = buttonStyle.checked;
            if (buttonStyle.checkedFontColor != null) {
                selectedFallback.fontColor = buttonStyle.checkedFontColor;
            }
        }
        final Label.LabelStyle unavailableFallback = new Label.LabelStyle(activeFallback);
        if (buttonStyle.disabled != null) {
            unavailableFallback.background = buttonStyle.disabled;
            if (buttonStyle.disabledFontColor != null) {
                unavailableFallback.fontColor = buttonStyle.disabledFontColor;
            }
        }

        dayStyle = style(skin, "recurrence-cell-active", activeFallback);
        selectedStyle = style(skin, "recurrence-cell-selected", selectedFallback);
        unavailableStyle = style(skin, "recurrence-cell", unavailableFallback);

        previous = action(skin, "Prev", "calendar-previous", () -> moveMonth(-1));
        next = action(skin, "Next", "calendar-next", () -> moveMonth(1));
        monthTitle = new Label("", skin);
        monthTitle.setName("calendar-month");
        monthTitle.setAlignment(Align.center);
        final Table header = new Table();
        header.add(previous).minHeight(32);
        header.add(monthTitle).growX().pad(0, 4, 0, 4);
        header.add(next).minHeight(32);
        getContentTable().add(header).growX().row();

        draft = this.initialDate;
        grid = new CivilCalendarMonth(YearMonth.from(draft), locale);
        getContentTable().add(buildDayGrid(skin)).growX().row();
        draftLabel = new Label("", skin);
        draftLabel.setName("calendar-draft");
        getContentTable().add(draftLabel).left().row();
        getContentTable().add(new Label("[ ] selected   ( ) unavailable", skin)).left().row();

        getButtonTable().add(action(skin, "Cancel", "calendar-cancel", () -> finish(false))).minHeight(32);
        getButtonTable().add(action(skin, "Choose date", "calendar-confirm", () -> finish(true))).minHeight(32);
        addListener(new InputListener() {
            @Override
            public boolean keyDown(final InputEvent event, final int key) {
                if (!handleKey(event, key)) {
                    return false;
                }
                event.stop();
                return true;
            }
        });
        refresh();
    }

    @Override
    public WtiDatePicker show(final Stage stage) {
        return show(stage, null);
    }

    @Override
    public WtiDatePicker show(final Stage stage, final Action action) {
        Objects.requireNonNull(stage, "stage");
        if (getStage() != null) {
            throw new IllegalStateException("Date picker is already shown");
        }
        finished = false;
        draft = initialDate;
        refresh();
        // Dialog can leave a reused actor partially or fully transparent after a fade.
        getColor().a = 1f;
        super.show(stage, action);
        setPosition(Math.max(0, Math.round((stage.getWidth() - getWidth()) / 2)),
                Math.max(0, Math.round((stage.getHeight() - getHeight()) / 2)));
        return this;
    }

    /// Called once per dismissal after Scene2D restores focus, independently of onPick.
    public WtiDatePicker onDismiss(final Runnable listener) {
        dismissal = Objects.requireNonNull(listener, "listener");
        return this;
    }

    @Override
    public void hide(final Action action) {
        if (finished || getStage() == null) {
            return;
        }
        finished = true;
        super.hide(action);
        dismissal.run();
    }

    private static Label.LabelStyle style(final Skin skin, final String name, final Label.LabelStyle fallback) {
        return skin.has(name, Label.LabelStyle.class) ? skin.get(name, Label.LabelStyle.class) : fallback;
    }

    private Table buildDayGrid(final Skin skin) {
        final Table days = new Table();
        final float cellWidth = Math.max(30, Math.max(new Label("[31]", selectedStyle).getPrefWidth(),
                new Label("(31)", unavailableStyle).getPrefWidth()));
        days.setName("calendar-days");
        for (int column = 0; column < CivilCalendarMonth.COLUMNS; column++) {
            days.add(new Label(grid.weekday(column).getDisplayName(TextStyle.SHORT_STANDALONE, locale), skin))
                    .uniformX().growX().pad(2);
        }
        days.row();
        for (int i = 0; i < tiles.length; i++) {
            final int index = i;
            final Label tile = new Label("", dayStyle);
            tile.setAlignment(Align.center);
            tile.addListener(new ClickListener() {
                private LocalDate pressedDate;

                @Override
                public boolean touchDown(final InputEvent event, final float x, final float y,
                                         final int pointer, final int button) {
                    final LocalDate date = grid.dateAt(index);
                    if (!allowed(date) || !super.touchDown(event, x, y, pointer, button)) {
                        return false;
                    }
                    pressedDate = date;
                    return true;
                }

                @Override
                public void clicked(final InputEvent event, final float x, final float y) {
                    // A month change between pointer-down and release must not choose a new tile.
                    final LocalDate date = grid.dateAt(index);
                    if (allowed(date) && date.equals(pressedDate)) {
                        focus(date);
                    }
                }
            });
            tiles[i] = tile;
            days.add(tile).uniformX().uniformY().minWidth(30).minHeight(32).growX().pad(1);
            if ((i + 1) % CivilCalendarMonth.COLUMNS == 0) {
                days.row();
            }
        }
        return days;
    }

    private static TextButton action(final Skin skin, final String title, final String name, final Runnable run) {
        final TextButton button = new TextButton(title, skin);
        button.setName(name);
        button.addListener(new ChangeListener() {
            @Override
            public void changed(final ChangeEvent event, final Actor actor) {
                // Action buttons are momentary, not toggles. This also serves KeyboardFocusScope.
                event.cancel();
                if (!button.isDisabled()) {
                    run.run();
                }
            }
        });
        return button;
    }

    private boolean handleKey(final InputEvent event, final int key) {
        switch (key) {
            case Keys.LEFT: moveDays(-1); return true;
            case Keys.RIGHT: moveDays(1); return true;
            case Keys.UP: moveDays(-CivilCalendarMonth.COLUMNS); return true;
            case Keys.DOWN: moveDays(CivilCalendarMonth.COLUMNS); return true;
            case Keys.PAGE_UP: moveMonth(-1); return true;
            case Keys.PAGE_DOWN: moveMonth(1); return true;
            case Keys.ESCAPE: finish(false); return true;
            case Keys.ENTER:
            case Keys.NUMPAD_ENTER:
                // If tabbed to a button, the stage's installed focus scope owns activation.
                if (event.getTarget() instanceof TextButton) {
                    return false;
                }
                finish(true);
                return true;
            default: return false;
        }
    }

    private void moveDays(final int days) {
        final long remaining = days < 0
                ? ChronoUnit.DAYS.between(minimum, draft) : ChronoUnit.DAYS.between(draft, maximum);
        final long distance = Math.min(Math.abs(days), remaining);
        focus(draft.plusDays(days < 0 ? -distance : distance));
    }

    private void moveMonth(final int direction) {
        final YearMonth month = YearMonth.from(draft);
        if (direction < 0 ? previous.isDisabled() : next.isDisabled()) {
            return;
        }
        final YearMonth target = month.plusMonths(direction);
        focus(clamp(target.atDay(Math.min(draft.getDayOfMonth(), target.lengthOfMonth()))));
    }

    private void focus(final LocalDate date) {
        if (getStage() != null && !finished) {
            draft = date;
            refresh();
            getStage().setKeyboardFocus(this);
        }
    }

    private boolean allowed(final LocalDate date) {
        return date != null && !date.isBefore(minimum) && !date.isAfter(maximum);
    }

    private LocalDate clamp(final LocalDate date) {
        if (date.isBefore(minimum)) {
            return minimum;
        }
        if (date.isAfter(maximum)) {
            return maximum;
        }
        return date;
    }

    private void refresh() {
        final YearMonth month = YearMonth.from(draft);
        grid = new CivilCalendarMonth(month, locale);
        monthTitle.setText(month.format(monthFormat));
        draftLabel.setText("Selected: " + draft.format(dateFormat));
        previous.setDisabled(month.equals(YearMonth.from(minimum)));
        next.setDisabled(month.equals(YearMonth.from(maximum)));
        for (int i = 0; i < tiles.length; i++) {
            final Label tile = tiles[i];
            final LocalDate date = grid.dateAt(i);
            final boolean selectable = allowed(date);
            final boolean selected = draft.equals(date);
            final String day = date == null ? "" : Integer.toString(date.getDayOfMonth());
            tile.setName(date == null ? "calendar-blank-" + i : "calendar-day-" + date);
            final Label.LabelStyle style = selected ? selectedStyle : selectable ? dayStyle : unavailableStyle;
            if (tile.getStyle() != style) {
                tile.setStyle(style);
            }
            tile.setVisible(date != null);
            tile.setText(date == null ? "" : selected ? "[" + day + "]" : selectable ? day : "(" + day + ")");
            tile.setTouchable(selectable ? Touchable.enabled : Touchable.disabled);
        }
    }

    private void finish(final boolean confirm) {
        if (finished || getStage() == null) {
            return;
        }
        final LocalDate chosen = draft;
        // Restore focus before allowing the host to update its field or replace the form.
        hide(null);
        if (confirm) {
            onPick.accept(chosen);
        }
    }
}
