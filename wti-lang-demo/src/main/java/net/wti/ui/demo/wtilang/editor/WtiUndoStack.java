package net.wti.ui.demo.wtilang.editor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/// Bounded immutable undo/redo history of text and caret snapshots for one scoped embed draft.
///
/// Identical consecutive snapshots (same text and caret position) are ignored so cursor or
/// focus refreshes never pollute the undo stack, and recording a new edit clears any redo tail.
public final class WtiUndoStack {

    /// Default maximum number of undo steps retained in memory.
    public static final int DEFAULT_MAX_DEPTH = 200;

    /// Immutable snapshot of draft text and caret offset at one point in edit history.
    public static final class Snapshot {

        private final String text;
        private final int caretPosition;

        /// Creates a snapshot with normalized non-null text and non-negative caret position.
        ///
        /// @param text          draft text; null is normalized to empty string
        /// @param caretPosition UTF-16 caret offset; negative values clamp to zero
        public Snapshot(String text, int caretPosition) {
            this.text = text == null ? "" : text;
            this.caretPosition = caretPosition < 0 ? 0 : caretPosition;
        }

        public String getText() {
            return text;
        }

        public int getCaretPosition() {
            return caretPosition;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof Snapshot)) {
                return false;
            }
            final Snapshot other = (Snapshot) o;
            return caretPosition == other.caretPosition && text.equals(other.text);
        }

        @Override
        public int hashCode() {
            return Objects.hash(text, Integer.valueOf(caretPosition));
        }

        @Override
        public String toString() {
            return "Snapshot{length=" + text.length() + ", caretPosition=" + caretPosition + "}";
        }
    }

    private final int maxDepth;
    private final List<Snapshot> snapshots;
    private int currentIndex;

    /// Creates an undo stack seeded with the initial draft text and default max depth (200).
    ///
    /// @param initialText          initial body text
    /// @param initialCaretPosition initial caret offset
    public WtiUndoStack(String initialText, int initialCaretPosition) {
        this(initialText, initialCaretPosition, DEFAULT_MAX_DEPTH);
    }

    /// Creates an undo stack seeded with the initial draft text and an explicit max undo depth.
    ///
    /// @param initialText          initial body text
    /// @param initialCaretPosition initial caret offset
    /// @param maxDepth             maximum number of undo transitions retained (`>= 1`)
    public WtiUndoStack(String initialText, int initialCaretPosition, int maxDepth) {
        if (maxDepth < 1) {
            throw new IllegalArgumentException("maxDepth must be >= 1, got " + maxDepth);
        }
        this.maxDepth = maxDepth;
        this.snapshots = new ArrayList<Snapshot>();
        this.snapshots.add(new Snapshot(initialText, initialCaretPosition));
        this.currentIndex = 0;
    }

    /// Returns the active snapshot at the current history position.
    public Snapshot current() {
        return snapshots.get(currentIndex);
    }

    /// Returns the configured maximum undo depth.
    public int getMaxDepth() {
        return maxDepth;
    }

    /// Returns the number of undo steps currently available.
    public int getUndoCount() {
        return currentIndex;
    }

    /// Returns the number of redo steps currently available.
    public int getRedoCount() {
        return snapshots.size() - 1 - currentIndex;
    }

    /// Returns true when at least one prior snapshot can be restored via {@link #undo()}.
    public boolean canUndo() {
        return currentIndex > 0;
    }

    /// Returns true when at least one undone snapshot can be reapplied via {@link #redo()}.
    public boolean canRedo() {
        return currentIndex < snapshots.size() - 1;
    }

    /// Records a new snapshot, clearing any redo tail and enforcing the bounded max depth.
    ///
    /// Identical no-op snapshots (same text and caret position as {@link #current()}) are
    /// ignored and return `false`.
    ///
    /// @param text          new draft text
    /// @param caretPosition new caret offset
    /// @return true if a new snapshot was recorded; false if ignored as an identical no-op
    public boolean record(String text, int caretPosition) {
        final Snapshot next = new Snapshot(text, caretPosition);
        if (next.equals(current())) {
            return false;
        }
        // Discard any redo tail before branching a new edit line.
        while (snapshots.size() - 1 > currentIndex) {
            snapshots.remove(snapshots.size() - 1);
        }
        snapshots.add(next);
        currentIndex = snapshots.size() - 1;
        // Retain at most maxDepth undo transitions (maxDepth + 1 snapshots including baseline).
        while (snapshots.size() > maxDepth + 1) {
            snapshots.remove(0);
            currentIndex--;
        }
        return true;
    }

    /// Moves one step backward in history and returns the restored snapshot, or `null` if
    /// {@link #canUndo()} is false.
    public Snapshot undo() {
        if (!canUndo()) {
            return null;
        }
        currentIndex--;
        return snapshots.get(currentIndex);
    }

    /// Moves one step forward in history and returns the reapplied snapshot, or `null` if
    /// {@link #canRedo()} is false.
    public Snapshot redo() {
        if (!canRedo()) {
            return null;
        }
        currentIndex++;
        return snapshots.get(currentIndex);
    }
}
