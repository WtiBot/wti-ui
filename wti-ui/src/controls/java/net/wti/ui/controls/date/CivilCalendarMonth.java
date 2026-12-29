package net.wti.ui.controls.date;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.WeekFields;
import java.util.Locale;

/// A six-row, locale-ordered grid of civil dates; cells outside the month are empty.
final class CivilCalendarMonth {
    static final int COLUMNS = 7;
    static final int ROWS = 6;

    private final YearMonth month;
    private final DayOfWeek firstWeekday;
    private final int leadingCells;

    CivilCalendarMonth(final YearMonth month, final Locale locale) {
        this.month = month;
        firstWeekday = WeekFields.of(locale).getFirstDayOfWeek();
        leadingCells = Math.floorMod(month.atDay(1).getDayOfWeek().getValue() - firstWeekday.getValue(), COLUMNS);
    }

    DayOfWeek weekday(final int column) {
        return firstWeekday.plus(column);
    }

    LocalDate dateAt(final int index) {
        final int day = index - leadingCells + 1;
        if (index < 0 || index >= ROWS * COLUMNS || !month.isValidDay(day)) {
            return null;
        }
        return month.atDay(day);
    }
}
