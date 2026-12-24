package net.wti.ui.form.impl;

import java.util.Objects;

/// A positive whole amount in a caller-defined unit, without conversion to clock time.
/// Use immutable units with stable equality and display text, for example an enum.
public final class FormDuration<U> {
    public final int amount;
    public final U unit;

    /// Creates a duration with an explicit unit.
    public FormDuration(final int amount, final U unit) {
        if (amount <= 0) {
            throw new IllegalArgumentException("Expected a positive duration");
        }
        this.amount = amount;
        this.unit = Objects.requireNonNull(unit, "unit");
    }

    @Override
    public boolean equals(final Object other) {
        if (!(other instanceof FormDuration<?>)) {
            return false;
        }
        final FormDuration<?> duration = (FormDuration<?>) other;
        return amount == duration.amount && unit.equals(duration.unit);
    }

    @Override
    public int hashCode() {
        return 31 * amount + unit.hashCode();
    }
}
