package net.wti.ui.demo.wtilang.live.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/// Single document-level undo/redo stack for the live structured editor.
///
/// Coalesces contiguous plain typing runs within one editing scope into a single step,
/// while structural morphs (`{` open, `}`/`{` exit, variant change, link commit, paste,
/// empty unwind) always establish their own atomic boundary.
public final class WtiLiveUndoStack {

    public enum EditKind {
        TYPING_RUN,
        DELETE_RUN,
        STRUCTURAL
    }

    public static final class UndoFrame {

        private final String source;
        private final int caretOffset;
        private final int selectionAnchor;
        private final List<Long> embedIdsInSourceOrder;
        private final List<Long> openEmbedIds;
        private final List<Long> focusStackIds;
        private final long justExitedEmbedId;
        private final WtiEditorBlockTree.JustExitedSide justExitedSide;
        private final EditKind editKind;
        private final long scopeEmbedId;

        public UndoFrame(
                String source,
                int caretOffset,
                int selectionAnchor,
                List<Long> openEmbedIds,
                List<Long> focusStackIds,
                long justExitedEmbedId,
                WtiEditorBlockTree.JustExitedSide justExitedSide,
                EditKind editKind,
                long scopeEmbedId) {
            this(source, caretOffset, selectionAnchor, openEmbedIds, focusStackIds, justExitedEmbedId,
                    justExitedSide, editKind, scopeEmbedId, Collections.<Long>emptyList());
        }

        UndoFrame(
                String source,
                int caretOffset,
                int selectionAnchor,
                List<Long> openEmbedIds,
                List<Long> focusStackIds,
                long justExitedEmbedId,
                WtiEditorBlockTree.JustExitedSide justExitedSide,
                EditKind editKind,
                long scopeEmbedId,
                Collection<Long> embedIdsInSourceOrder) {
            this.source = source == null ? "" : source;
            this.caretOffset = caretOffset;
            this.selectionAnchor = selectionAnchor;
            this.embedIdsInSourceOrder = Collections.unmodifiableList(new ArrayList<Long>(embedIdsInSourceOrder));
            this.openEmbedIds = openEmbedIds == null
                    ? Collections.<Long>emptyList()
                    : Collections.unmodifiableList(new ArrayList<Long>(openEmbedIds));
            this.focusStackIds = focusStackIds == null
                    ? Collections.<Long>emptyList()
                    : Collections.unmodifiableList(new ArrayList<Long>(focusStackIds));
            this.justExitedEmbedId = justExitedEmbedId;
            this.justExitedSide = justExitedSide;
            this.editKind = editKind == null ? EditKind.STRUCTURAL : editKind;
            this.scopeEmbedId = scopeEmbedId;
        }

        public String getSource() {
            return source;
        }

        public int getCaretOffset() {
            return caretOffset;
        }

        public int getSelectionAnchor() {
            return selectionAnchor;
        }

        List<Long> getEmbedIdsInSourceOrder() {
            return embedIdsInSourceOrder;
        }

        public List<Long> getOpenEmbedIds() {
            return openEmbedIds;
        }

        public List<Long> getFocusStackIds() {
            return focusStackIds;
        }

        public long getJustExitedEmbedId() {
            return justExitedEmbedId;
        }

        public WtiEditorBlockTree.JustExitedSide getJustExitedSide() {
            return justExitedSide;
        }

        public EditKind getEditKind() {
            return editKind;
        }

        public long getScopeEmbedId() {
            return scopeEmbedId;
        }
    }

    private static final int MAX_DEPTH = 200;

    private final Deque<UndoFrame> undoDeque = new ArrayDeque<UndoFrame>();
    private final Deque<UndoFrame> redoDeque = new ArrayDeque<UndoFrame>();
    private int savedUndoDepth = 0;
    private EditKind lastCoalesceKind;
    private long lastCoalesceScope = Long.MIN_VALUE;

    public void clear() {
        undoDeque.clear();
        redoDeque.clear();
        savedUndoDepth = 0;
        breakCoalescing();
    }

    /// Marks the current undo stack depth as the last saved state (without clearing history!).
    public void markSavePoint() {
        savedUndoDepth = undoDeque.size();
        breakCoalescing();
    }

    public int getUndoDepth() {
        return undoDeque.size();
    }

    public boolean isAtSavePoint() {
        return savedUndoDepth >= 0 && undoDeque.size() == savedUndoDepth;
    }

    public boolean isBehindSavePoint() {
        return savedUndoDepth >= 0 && undoDeque.size() < savedUndoDepth;
    }

    public void breakCoalescing() {
        lastCoalesceKind = null;
        lastCoalesceScope = Long.MIN_VALUE;
    }

    /// Records `beforeFrame` before applying an edit of kind `editKind` inside `scopeEmbedId`.
    public void recordBeforeEdit(UndoFrame beforeFrame, EditKind editKind, long scopeEmbedId) {
        if (savedUndoDepth > undoDeque.size()) {
            // New edit forks away from a redo branch that contained the previous save point.
            savedUndoDepth = -1;
        }
        redoDeque.clear();
        final boolean coalescible = editKind != EditKind.STRUCTURAL
                && editKind == lastCoalesceKind
                && scopeEmbedId == lastCoalesceScope
                && !undoDeque.isEmpty();
        if (!coalescible) {
            undoDeque.push(beforeFrame);
            while (undoDeque.size() > MAX_DEPTH) {
                undoDeque.removeLast();
                if (savedUndoDepth > 0) {
                    savedUndoDepth--;
                } else if (savedUndoDepth == 0) {
                    savedUndoDepth = -1;
                }
            }
        }
        if (editKind == EditKind.STRUCTURAL) {
            breakCoalescing();
        } else {
            lastCoalesceKind = editKind;
            lastCoalesceScope = scopeEmbedId;
        }
    }

    public boolean canUndo() {
        return !undoDeque.isEmpty();
    }

    public boolean canRedo() {
        return !redoDeque.isEmpty();
    }

    public UndoFrame undo(UndoFrame currentFrame) {
        if (undoDeque.isEmpty()) {
            return null;
        }
        breakCoalescing();
        redoDeque.push(currentFrame);
        return undoDeque.pop();
    }

    public UndoFrame redo(UndoFrame currentFrame) {
        if (redoDeque.isEmpty()) {
            return null;
        }
        breakCoalescing();
        undoDeque.push(currentFrame);
        return redoDeque.pop();
    }
}
