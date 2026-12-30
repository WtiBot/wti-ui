package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

/// Context-aware menu widget triggered by right-click, 500ms touch long-press, or
/// `Shift+F10` / `Menu`. Menu item composition lives in {@link WtiContextMenuBuilder}.
public final class WtiEditorContextMenu extends Table {

    private static final float MENU_WIDTH = 290f;

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final Runnable onSaveRequested;
    private final Runnable onFindRequested;
    private final Runnable onRenameActiveRequested;
    private Runnable onJumpToCitationSource;
    private Function<String, BooleanSupplier> pageNavigator;
    private final Runnable returnFocusToEditor;

    private List<WtiContextMenuBuilder.MenuItem> items = new ArrayList<WtiContextMenuBuilder.MenuItem>();
    private final List<Table> rowActors = new ArrayList<Table>();
    private int selectedIndex = -1;
    private boolean hostOwnsFocus;

    public WtiEditorContextMenu(
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            Runnable onSaveRequested,
            Runnable onFindRequested,
            Runnable onRenameActiveRequested,
            Runnable returnFocusToEditor) {
        this.session = session;
        this.theme = theme;
        this.onSaveRequested = onSaveRequested;
        this.onFindRequested = onFindRequested;
        this.onRenameActiveRequested = onRenameActiveRequested;
        this.returnFocusToEditor = returnFocusToEditor;

        setVisible(false);
        if (theme.getContextMenuBg() != null) {
            setBackground(theme.getContextMenuBg());
        }
        pad(4f);
        top().left();

        addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.DOWN) {
                    moveSelection(1);
                    return true;
                }
                if (keycode == Input.Keys.UP) {
                    moveSelection(-1);
                    return true;
                }
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    activateSelected();
                    return true;
                }
                if (keycode == Input.Keys.ESCAPE) {
                    hideMenu(true);
                    return true;
                }
                return false;
            }
        });
    }

    public boolean containsActor(Actor actor) {
        return actor != null && (actor == this || actor.isDescendantOf(this));
    }

    public void setOnJumpToCitationSource(Runnable onJumpToCitationSource) {
        this.onJumpToCitationSource = onJumpToCitationSource;
    }

    void setPageNavigator(Function<String, BooleanSupplier> pageNavigator) {
        this.pageNavigator = pageNavigator;
    }

    public void showAtStage(float stageX, float stageY) {
        final DocumentSnapshot snap = session.getSnapshot();
        if (snap == null) {
            return;
        }
        final BooleanSupplier openPage = pageNavigator == null ? null
                : pageNavigator.apply(session.getLinkTargetAtCaret());
        this.items = WtiContextMenuBuilder.build(session, snap, readClipboard(), openPage, new WtiContextMenuBuilder.Callbacks() {
            @Override
            public void onSave() {
                if (onSaveRequested != null) {
                    onSaveRequested.run();
                }
            }

            @Override
            public void onFind() {
                if (onFindRequested != null) {
                    onFindRequested.run();
                }
            }

            @Override
            public void onRenameActive() {
                if (onRenameActiveRequested != null) {
                    onRenameActiveRequested.run();
                }
            }

            @Override
            public void onJumpToCitation() {
                if (onJumpToCitationSource != null) {
                    onJumpToCitationSource.run();
                }
            }

            @Override
            public void writeClipboard(String text) {
                WtiEditorContextMenu.writeClipboard(text);
            }
        });
        rebuildRows();
        pack();
        setWidth(Math.max(MENU_WIDTH, Math.min(340f, getPrefWidth())));
        setHeight(getPrefHeight());

        final Stage stage = getStage();
        final float sw = stage != null ? stage.getWidth() : 1280f;
        final float sh = stage != null ? stage.getHeight() : 820f;
        final float x = Math.max(8f, Math.min(stageX, sw - getWidth() - 8f));
        float y = stageY - getHeight();
        if (y < 8f) {
            y = Math.min(sh - getHeight() - 8f, stageY + 4f);
        }
        setPosition(x, Math.max(8f, y));
        setVisible(true);
        toFront();
        if (stage != null) {
            stage.setKeyboardFocus(this);
        }
        selectedIndex = firstEnabledIndex();
        updateRowHighlights();
    }

    public void hideMenu(boolean restoreFocus) {
        if (!isVisible()) {
            return;
        }
        setVisible(false);
        if (restoreFocus && returnFocusToEditor != null) {
            returnFocusToEditor.run();
        }
    }

    private void rebuildRows() {
        clearChildren();
        rowActors.clear();
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            final WtiContextMenuBuilder.MenuItem item = items.get(i);
            if (item.separator) {
                final Table line = new Table();
                if (theme.getContextMenuDivider() != null) {
                    line.setBackground(theme.getContextMenuDivider());
                }
                add(line).growX().height(1f).padTop(3f).padBottom(3f).row();
                rowActors.add(null);
                continue;
            }
            final Table row = new Table();
            row.pad(4f, 10f, 4f, 10f);
            row.left();
            final Label name = new Label(item.label,
                    item.enabled ? theme.getDarkStatusStyle() : theme.getDarkMutedStyle());
            name.setAlignment(Align.left);
            row.add(name).growX().left().padRight(14f);
            if (!item.shortcut.isEmpty()) {
                final Label key = new Label(item.shortcut, theme.getDarkMutedStyle());
                key.setAlignment(Align.right);
                row.add(key).right();
            }
            if (item.enabled) {
                row.addListener(new ClickListener() {
                    @Override
                    public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                        selectedIndex = idx;
                        updateRowHighlights();
                    }

                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        selectedIndex = idx;
                        activateSelected();
                    }
                });
            }
            add(row).growX().row();
            rowActors.add(row);
        }
    }

    private void updateRowHighlights() {
        for (int i = 0; i < rowActors.size(); i++) {
            final Table row = rowActors.get(i);
            if (row == null) {
                continue;
            }
            row.setBackground(i == selectedIndex ? theme.getContextMenuHoverBg() : null);
        }
    }

    private void moveSelection(int delta) {
        if (items.isEmpty()) {
            return;
        }
        int next = selectedIndex;
        for (int step = 0; step < items.size(); step++) {
            next = (next + delta + items.size()) % items.size();
            final WtiContextMenuBuilder.MenuItem item = items.get(next);
            if (!item.separator && item.enabled) {
                selectedIndex = next;
                updateRowHighlights();
                return;
            }
        }
    }

    private int firstEnabledIndex() {
        for (int i = 0; i < items.size(); i++) {
            final WtiContextMenuBuilder.MenuItem item = items.get(i);
            if (!item.separator && item.enabled) {
                return i;
            }
        }
        return -1;
    }

    /// Called by the current action when its host takes responsibility for focus.
    void preserveHostFocus() {
        hostOwnsFocus = true;
    }

    private void activateSelected() {
        if (selectedIndex < 0 || selectedIndex >= items.size()) {
            hideMenu(true);
            return;
        }
        final WtiContextMenuBuilder.MenuItem item = items.get(selectedIndex);
        hideMenu(false);
        if (item.navigate != null && item.navigate.getAsBoolean()) {
            return; // Successful navigation already focused a different page.
        }
        // Scope the choice to this invocation, including nested actions and exceptions.
        final boolean previous = hostOwnsFocus;
        hostOwnsFocus = false;
        try {
            if (item.enabled && item.action != null) {
                item.action.run();
            }
            if (!hostOwnsFocus && returnFocusToEditor != null) {
                returnFocusToEditor.run();
            }
        } finally {
            final boolean hosted = hostOwnsFocus;
            hostOwnsFocus = previous;
            final Stage stage = getStage();
            if (hosted && !isVisible() && stage != null && stage.getKeyboardFocus() == this) {
                stage.setKeyboardFocus(null);
            }
        }
    }

    private static String readClipboard() {
        if (Gdx.app == null || Gdx.app.getClipboard() == null) {
            return "";
        }
        final String content = Gdx.app.getClipboard().getContents();
        return content == null ? "" : content;
    }

    private static void writeClipboard(String text) {
        if (text != null && !text.isEmpty() && Gdx.app != null && Gdx.app.getClipboard() != null) {
            Gdx.app.getClipboard().setContents(text);
        }
    }
}
