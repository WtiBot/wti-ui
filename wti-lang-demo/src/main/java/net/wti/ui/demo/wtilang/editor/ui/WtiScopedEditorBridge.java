package net.wti.ui.demo.wtilang.editor.ui;

import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocSource;
import net.wti.ui.demo.wtilang.editor.WtiDocumentStore;
import net.wti.ui.demo.wtilang.editor.WtiEditableRegion;
import net.wti.ui.demo.wtilang.editor.WtiRegionDraft;
import net.wti.ui.demo.wtilang.editor.WtiRegionLocator;
import net.wti.ui.demo.wtilang.editor.WtiRegionLookupResult;
import net.wti.ui.demo.wtilang.editor.WtiSaveOutcome;
import net.wti.ui.demo.wtilang.editor.WtiScopedEditController;
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme;

/// Cohesive bridge connecting {@link WtiScopedEditController} and {@link WtiScopedEditorPanel}
/// to a host split-pane shell without growing {@link net.wti.ui.demo.wtilang.shell.WtiDemoSplitShell}.
public final class WtiScopedEditorBridge implements WtiScopedEditorPanel.Listener {

    /// Host callbacks notified when edits save, reopen, or change status.
    public interface HostCallbacks {
        void onDocumentSaved(
                String documentId,
                String newSource,
                String newRevision,
                String editedAddress,
                String statusDetail);

        void onDocumentReopened(
                String documentId,
                String reopenedSource,
                String reopenedRevision,
                String statusDetail);

        void onEditorStateChanged(String statusDetail);
    }

    private static final HostCallbacks NO_OP_CALLBACKS = new HostCallbacks() {
        @Override
        public void onDocumentSaved(
                String documentId,
                String newSource,
                String newRevision,
                String editedAddress,
                String statusDetail) {
        }

        @Override
        public void onDocumentReopened(
                String documentId,
                String reopenedSource,
                String reopenedRevision,
                String statusDetail) {
        }

        @Override
        public void onEditorStateChanged(String statusDetail) {
        }
    };

    private final WtiScopedEditController controller;
    private final WtiScopedEditorPanel panel;
    private final HostCallbacks hostCallbacks;

    /// Creates a bridge owning both the headless controller and Scene2D editor panel.
    public WtiScopedEditorBridge(
            WtiDocSource docSource,
            WtiRegionLocator locator,
            WtiDocumentStore documentStore,
            WtiDemoShellTheme theme,
            HostCallbacks hostCallbacks) {
        this.controller = new WtiScopedEditController(docSource, locator, documentStore);
        this.hostCallbacks = hostCallbacks == null ? NO_OP_CALLBACKS : hostCallbacks;
        this.panel = new WtiScopedEditorPanel(theme, this);
    }

    public WtiScopedEditorPanel getPanel() {
        return panel;
    }

    public WtiScopedEditController getController() {
        return controller;
    }

    /// Loads a document revision into the controller and hides the editor panel cleanly.
    public void onDocumentLoaded(String documentId, String sourceText) {
        if (controller.isRegionOpen()) {
            controller.collapseActiveRegion(panel.getCaretPosition(), panel.getViewportScrollY());
        }
        panel.hidePanel();
        controller.loadDocument(documentId, sourceText);
        final String warning = controller.getLastReconcileWarning();
        if (warning != null && !warning.isEmpty()) {
            hostCallbacks.onEditorStateChanged(warning);
        }
    }

    /// Returns true when `address` resolves cleanly in the current document revision.
    public boolean canEditAddress(String address) {
        if (address == null) {
            return false;
        }
        final WtiRegionLookupResult regions = controller.getCurrentRegions();
        return regions != null && regions.isResolved() && regions.findByAddress(address) != null;
    }

    /// Opens or restores the scoped draft for `address`, displays the editor panel, and focuses it.
    public boolean openEmbed(String address) {
        if (controller.isRegionOpen()) {
            final WtiEditableRegion current = controller.getActiveRegion();
            if (current != null && !current.getAddress().equals(address)) {
                controller.collapseActiveRegion(panel.getCaretPosition(), panel.getViewportScrollY());
            }
        }
        final WtiRegionDraft draft = controller.openRegion(address);
        if (draft == null) {
            final String err = controller.getLastErrorMessage();
            hostCallbacks.onEditorStateChanged(
                    (err == null || err.isEmpty()) ? "Cannot edit embed: " + address : err);
            return false;
        }
        final WtiEditableRegion region = controller.getActiveRegion();
        panel.showRegion(
                region,
                draft.getDraftText(),
                draft.getCaretPosition(),
                draft.getScrollY(),
                draft.isDirty(),
                draft.getUndoStack().canUndo(),
                draft.getUndoStack().canRedo(),
                formatDraftError(draft));
        panel.focusEditor();
        hostCallbacks.onEditorStateChanged("Editing embed: " + region.getLabel() + " (" + region.getDocPath() + ")");
        return true;
    }

    /// Collapses the editor panel without discarding its draft or undo history if the user
    /// collapsed the currently edited inline embed.
    public void onInlineEmbedCollapsed(String address) {
        if (address == null || !controller.isRegionOpen()) {
            return;
        }
        final WtiEditableRegion active = controller.getActiveRegion();
        if (active == null || !address.equals(active.getAddress())) {
            return;
        }
        controller.collapseActiveRegion(panel.getCaretPosition(), panel.getViewportScrollY());
        panel.hidePanel();
        hostCallbacks.onEditorStateChanged("Draft preserved for collapsed embed: " + active.getLabel());
    }

    /// Automatically reopens the editor panel with restored draft, caret, scroll, undo history,
    /// and focus when an inline embed with an existing draft on the current revision reopens.
    public boolean onInlineEmbedReopened(String address) {
        if (address == null) {
            return false;
        }
        final String rev = controller.getCurrentRevision();
        if (rev == null || controller.getDraftStore().get(rev, address) == null) {
            return false;
        }
        return openEmbed(address);
    }

    /// Validates and saves the active draft against the exact revision displayed by the panel.
    public WtiSaveOutcome saveActive() {
        final WtiEditableRegion displayedRegion = panel.getActiveRegion();
        final WtiEditableRegion activeBefore = displayedRegion != null
                ? displayedRegion
                : controller.getActiveRegion();
        final String expectedRev = activeBefore == null ? null : activeBefore.getRevision();
        final String editedAddress = activeBefore == null ? null : activeBefore.getAddress();
        final WtiSaveOutcome outcome = controller.save(expectedRev);
        if (outcome.isSaved()) {
            final WtiRegionDraft draft = controller.getActiveDraft();
            final String reconcileWarning = controller.getLastReconcileWarning();
            if (draft != null) {
                panel.updateUndoRedoState(
                        draft.getUndoStack().canUndo(),
                        draft.getUndoStack().canRedo(),
                        draft.isDirty());
            }
            String status = "Saved " + (activeBefore == null ? "document" : activeBefore.getLabel())
                    + " (untouched bytes preserved)";
            if (reconcileWarning != null && !reconcileWarning.isEmpty()) {
                panel.showError(reconcileWarning);
                status = status + " | " + reconcileWarning;
            } else {
                panel.clearError();
            }
            hostCallbacks.onDocumentSaved(
                    controller.getCurrentDocumentId(),
                    outcome.getNewSource(),
                    outcome.getNewRevision(),
                    editedAddress,
                    status);
        } else if (outcome.getStatus() == WtiSaveOutcome.Status.NO_CHANGES) {
            panel.clearError();
            hostCallbacks.onEditorStateChanged("No unsaved changes in draft");
        } else {
            final String msg = outcome.getMessage() == null || outcome.getMessage().isEmpty()
                    ? "Save rejected: " + outcome.getStatus()
                    : outcome.getMessage();
            panel.showError(msg);
            hostCallbacks.onEditorStateChanged(msg);
        }
        return outcome;
    }

    /// Reloads the current document verbatim from the configured {@link WtiDocumentStore}.
    public boolean reopenFromStore() {
        final String docId = controller.getCurrentDocumentId();
        final String priorRevision = controller.getCurrentRevision();
        final WtiEditableRegion activeBefore = controller.getActiveRegion();
        final WtiRegionDraft draftBefore = controller.getActiveDraft();
        final boolean hadDirtyDraft = draftBefore != null && draftBefore.isDirty();
        final String previousAddress = activeBefore == null ? null : activeBefore.getAddress();
        if (!controller.reopenFromStore()) {
            final String err = controller.getLastErrorMessage();
            hostCallbacks.onEditorStateChanged(
                    (err == null || err.isEmpty()) ? "No saved version found to reopen" : err);
            return false;
        }
        final String reopenedSource = controller.getCurrentSource();
        final String reopenedRevision = controller.getCurrentRevision();
        final String warning = controller.getLastReconcileWarning();
        final WtiRegionLookupResult reopenedRegions = controller.getCurrentRegions();
        final WtiEditableRegion candidate = (reopenedRegions != null && reopenedRegions.isResolved() && previousAddress != null)
                ? reopenedRegions.findByAddress(previousAddress)
                : null;
        if (activeBefore != null && candidate != null && activeBefore.isSameTarget(candidate)) {
            final WtiRegionDraft restored = controller.openRegion(previousAddress);
            if (restored != null) {
                final WtiEditableRegion region = controller.getActiveRegion();
                panel.showRegion(
                        region,
                        restored.getDraftText(),
                        restored.getCaretPosition(),
                        restored.getScrollY(),
                        restored.isDirty(),
                        restored.getUndoStack().canUndo(),
                        restored.getUndoStack().canRedo(),
                        warning != null && !warning.isEmpty() ? warning : formatDraftError(restored));
                panel.focusEditor();
            } else {
                panel.hidePanel();
            }
        } else {
            panel.hidePanel();
        }
        final String status;
        if (warning != null && !warning.isEmpty()) {
            status = "Reopened saved document (" + warning + ")";
        } else if (reopenedRevision != null && reopenedRevision.equals(priorRevision) && hadDirtyDraft) {
            status = "Already at saved revision; unsaved draft kept";
        } else {
            status = "Reopened saved document verbatim";
        }
        hostCallbacks.onDocumentReopened(docId, reopenedSource, reopenedRevision, status);
        return true;
    }

    /// Collapses the active editor panel while preserving draft text, caret, scroll, and undo.
    public void closeEditor() {
        if (controller.isRegionOpen()) {
            final WtiEditableRegion active = controller.getActiveRegion();
            controller.collapseActiveRegion(panel.getCaretPosition(), panel.getViewportScrollY());
            panel.hidePanel();
            hostCallbacks.onEditorStateChanged(
                    "Editor closed (draft kept for " + (active == null ? "region" : active.getLabel()) + ")");
        } else {
            panel.hidePanel();
        }
    }

    /// Returns the currently rendered parse result held by the controller, if any.
    public WtiDocResult getCurrentResult() {
        return controller.getCurrentResult();
    }

    /// Returns the currently rendered {@link WtiDoc} held by the controller, if parsed cleanly.
    public WtiDoc getCurrentDocument() {
        final WtiDocResult res = controller.getCurrentResult();
        return res != null && res.isSuccess() ? res.getDoc() : null;
    }

    @Override
    public void onTextChanged(String text, int caretPosition, float scrollY) {
        if (!controller.isRegionOpen()) {
            return;
        }
        controller.updateDraft(text, caretPosition, scrollY);
        final WtiRegionDraft draft = controller.getActiveDraft();
        if (draft == null) {
            return;
        }
        panel.updateUndoRedoState(
                draft.getUndoStack().canUndo(),
                draft.getUndoStack().canRedo(),
                draft.isDirty());
        final String err = formatDraftError(draft);
        if (err.isEmpty()) {
            panel.clearError();
        } else {
            panel.showError(err);
        }
    }

    @Override
    public void onUndo() {
        if (!controller.isRegionOpen()) {
            return;
        }
        if (controller.undo()) {
            syncPanelFromDraft(controller.getActiveDraft());
        }
    }

    @Override
    public void onRedo() {
        if (!controller.isRegionOpen()) {
            return;
        }
        if (controller.redo()) {
            syncPanelFromDraft(controller.getActiveDraft());
        }
    }

    @Override
    public void onSave() {
        saveActive();
    }

    @Override
    public void onReopen() {
        reopenFromStore();
    }

    @Override
    public void onCloseEditor() {
        closeEditor();
    }

    private void syncPanelFromDraft(WtiRegionDraft draft) {
        if (draft == null) {
            return;
        }
        panel.setEditorContent(draft.getDraftText(), draft.getCaretPosition(), draft.getScrollY());
        panel.updateUndoRedoState(
                draft.getUndoStack().canUndo(),
                draft.getUndoStack().canRedo(),
                draft.isDirty());
        final String err = formatDraftError(draft);
        if (err.isEmpty()) {
            panel.clearError();
        } else {
            panel.showError(err);
        }
    }

    private static String formatDraftError(WtiRegionDraft draft) {
        if (draft == null) {
            return "";
        }
        final WtiDocFailure failure = draft.getLastFailure();
        if (failure != null) {
            final StringBuilder sb = new StringBuilder();
            sb.append("Syntax error");
            if (failure.getLine() > 0) {
                sb.append(" at line ").append(failure.getLine());
                if (failure.getColumn() > 0) {
                    sb.append(":").append(failure.getColumn());
                }
            }
            if (failure.getMessage() != null && !failure.getMessage().isEmpty()) {
                sb.append(" - ").append(failure.getMessage());
            }
            return sb.toString();
        }
        final String msg = draft.getLastErrorMessage();
        return msg == null ? "" : msg;
    }
}
