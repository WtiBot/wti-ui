package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme;

import java.util.ArrayList;
import java.util.List;

/// Shared multi-panel coordinator for apps rendering many live WTI panels at once.
///
/// Shares ONE {@link WtiLiveEditorTheme} (zero duplicate drawable allocations across 5..50+
/// panels) and installs ONE single stage capture listener that:
/// 1. Tracks the single active focused panel;
/// 2. Dismisses inactive panels' popups/context menus so at most one overlay is ever open;
/// 3. Drives {@link WtiStructuredDocumentView.ToolbarMode#ON_FOCUS_ONLY} chrome reveal;
/// 4. Routes app-level shortcuts (`Ctrl+S/Z/Y/F/H`) cleanly to the active panel.
public final class WtiEditorWorkspaceHost {

    public interface ActivePanelListener {
        void onActivePanelChanged(WtiStructuredDocumentView activeView);
    }

    private final WtiLiveEditorTheme sharedTheme;
    private final List<WtiStructuredDocumentView> views = new ArrayList<WtiStructuredDocumentView>();
    private final List<ActivePanelListener> listeners = new ArrayList<ActivePanelListener>();

    private Stage attachedStage;
    private WtiStructuredDocumentView activeView;

    private final InputListener stageCaptureListener = new InputListener() {
        @Override
        public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
            final Actor target = event.getTarget();
            final WtiStructuredDocumentView hitView = findOwningView(target);

            // Dismiss open context menus when clicking outside them.
            for (int i = 0; i < views.size(); i++) {
                final WtiStructuredDocumentView v = views.get(i);
                if (v.getContextMenu().isVisible() && !v.getContextMenu().containsActor(target)) {
                    v.getContextMenu().hideMenu(false);
                }
                if (v != hitView && v.getLinkPopup().isVisible() && !v.getLinkPopup().containsActor(target)) {
                    v.getLinkPopup().setVisible(false);
                }
                if (v != hitView && v.getCitationPopup().isVisible() && !v.getCitationPopup().containsActor(target)) {
                    v.getCitationPopup().setVisible(false);
                }
                if (v != hitView && v.getCitationResizerPopup().isVisible()
                        && !v.getCitationResizerPopup().containsActor(target)) {
                    v.getCitationResizerPopup().setVisible(false);
                }
            }
            if (hitView != null && hitView != activeView) {
                setActiveView(hitView);
            }
            return false;
        }
    };

    public WtiEditorWorkspaceHost(WtiDemoShellTheme shellTheme) {
        this.sharedTheme = new WtiLiveEditorTheme(shellTheme);
    }

    public WtiEditorWorkspaceHost(WtiLiveEditorTheme sharedTheme) {
        this.sharedTheme = sharedTheme;
    }

    public WtiLiveEditorTheme getSharedTheme() {
        return sharedTheme;
    }

    public WtiStructuredDocumentView getActiveView() {
        return activeView;
    }

    public List<WtiStructuredDocumentView> getViews() {
        return java.util.Collections.unmodifiableList(views);
    }

    public void addActivePanelListener(ActivePanelListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    public void removeActivePanelListener(ActivePanelListener listener) {
        listeners.remove(listener);
    }

    public void registerView(WtiStructuredDocumentView view, Stage stage) {
        if (view == null) {
            return;
        }
        if (!views.contains(view)) {
            views.add(view);
        }
        attachToStage(stage);
        if (activeView == null) {
            setActiveView(view);
        } else {
            view.setPanelActive(view == activeView);
        }
    }

    public void unregisterView(WtiStructuredDocumentView view) {
        if (view == null) {
            return;
        }
        views.remove(view);
        if (activeView == view) {
            activeView = null;
            if (!views.isEmpty()) {
                setActiveView(views.get(0));
            } else {
                notifyActiveChanged();
            }
        }
        if (views.isEmpty() && attachedStage != null) {
            attachedStage.removeCaptureListener(stageCaptureListener);
            attachedStage = null;
        }
    }

    public void setActiveView(WtiStructuredDocumentView next) {
        if (next == activeView) {
            return;
        }
        if (activeView != null) {
            activeView.getLinkPopup().setVisible(false);
            activeView.getCitationPopup().setVisible(false);
            activeView.getCitationResizerPopup().setVisible(false);
            activeView.getContextMenu().hideMenu(false);
            activeView.setPanelActive(false);
        }
        activeView = next;
        if (activeView != null) {
            activeView.setPanelActive(true);
        }
        notifyActiveChanged();
    }

    public boolean isEditingActor(Actor actor) {
        if (actor == null) {
            return false;
        }
        for (int i = 0; i < views.size(); i++) {
            if (views.get(i).isOwnEditingActor(actor)) {
                return true;
            }
        }
        return false;
    }

    public boolean saveActive() {
        if (activeView == null) {
            return false;
        }
        activeView.saveDocument();
        return true;
    }

    public boolean undoActive() {
        if (activeView == null) {
            return false;
        }
        activeView.undo();
        return true;
    }

    public boolean redoActive() {
        if (activeView == null) {
            return false;
        }
        activeView.redo();
        return true;
    }

    public boolean openFindInActive(boolean showReplace) {
        if (activeView == null) {
            return false;
        }
        activeView.openFindBar(showReplace);
        return true;
    }

    public void clearAll() {
        views.clear();
        activeView = null;
        if (attachedStage != null) {
            attachedStage.removeCaptureListener(stageCaptureListener);
            attachedStage = null;
        }
    }

    private void attachToStage(Stage stage) {
        if (stage == null || stage == attachedStage) {
            return;
        }
        if (attachedStage != null) {
            attachedStage.removeCaptureListener(stageCaptureListener);
        }
        attachedStage = stage;
        attachedStage.addCaptureListener(stageCaptureListener);
    }

    private WtiStructuredDocumentView findOwningView(Actor actor) {
        if (actor == null) {
            return null;
        }
        for (int i = 0; i < views.size(); i++) {
            final WtiStructuredDocumentView v = views.get(i);
            if (actor == v || actor.isDescendantOf(v)
                    || v.getLinkPopup().containsActor(actor)
                    || v.getCitationPopup().containsActor(actor)
                    || v.getCitationResizerPopup().containsActor(actor)
                    || v.getContextMenu().containsActor(actor)) {
                return v;
            }
        }
        return null;
    }

    private void notifyActiveChanged() {
        for (int i = 0; i < listeners.size(); i++) {
            listeners.get(i).onActivePanelChanged(activeView);
        }
    }
}
