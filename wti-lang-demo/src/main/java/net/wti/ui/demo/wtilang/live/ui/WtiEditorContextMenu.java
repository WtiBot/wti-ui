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
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

import java.util.ArrayList;
import java.util.List;

/// Context-aware menu for the live structured editor triggered by right-click,
/// 500ms touch long-press, or `Shift+F10` / `Menu` key.
///
/// Full keyboard navigation (`Up`/`Down`/`Enter`/`Esc`), clamped to stage bounds,
/// and built dynamically from current selection, link, section, and clipboard state.
public final class WtiEditorContextMenu extends Table {

    private static final float MENU_WIDTH = 290f;

    private static final class MenuItem {
        final String label;
        final String shortcut;
        final boolean enabled;
        final boolean separator;
        final Runnable action;

        private MenuItem(String label, String shortcut, boolean enabled, boolean separator, Runnable action) {
            this.label = label;
            this.shortcut = shortcut;
            this.enabled = enabled;
            this.separator = separator;
            this.action = action;
        }

        static MenuItem sep() {
            return new MenuItem("", "", false, true, null);
        }

        static MenuItem action(String label, String shortcut, boolean enabled, Runnable action) {
            return new MenuItem(label, shortcut, enabled, false, action);
        }
    }

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final Runnable onSaveRequested;
    private final Runnable onFindRequested;
    private final Runnable onRenameActiveRequested;
    private Runnable onJumpToCitationSource;
    private final Runnable returnFocusToEditor;

    private final List<MenuItem> items = new ArrayList<MenuItem>();
    private final List<Table> rowActors = new ArrayList<Table>();
    private int selectedIndex = -1;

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

    public void showAtStage(float stageX, float stageY) {
        final DocumentSnapshot snap = session.getSnapshot();
        if (snap == null) {
            return;
        }
        buildMenuItems(snap);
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

    private void buildMenuItems(DocumentSnapshot snap) {
        items.clear();
        final boolean hasSel = snap.hasSelection();
        final String clip = readClipboard();
        final boolean hasClip = clip != null && !clip.isEmpty();
        final boolean insideSection = snap.getActiveEmbedId() > 0;
        final boolean clipHasBraces = hasClip && (clip.indexOf('{') >= 0 || clip.indexOf('}') >= 0);

        // 0. Citation controls when caret is on an @mention / citation
        if (session.getCitationAtCaret() != null) {
            items.add(MenuItem.action("Resize Citation Chunk\u2026", "Ctrl+Space", true, new Runnable() {
                @Override
                public void run() {
                    session.engageCitationAtCaret();
                }
            }));
            items.add(MenuItem.action("Jump to Cited Source \u2197", "", onJumpToCitationSource != null, new Runnable() {
                @Override
                public void run() {
                    if (onJumpToCitationSource != null) {
                        onJumpToCitationSource.run();
                    }
                }
            }));
            items.add(MenuItem.sep());
        }

        // 1. Clipboard & selection group
        items.add(MenuItem.action("Cut", "Ctrl+X", hasSel, new Runnable() {
            @Override
            public void run() {
                final String cut = session.cutSelection();
                writeClipboard(cut);
            }
        }));
        items.add(MenuItem.action("Copy", "Ctrl+C", hasSel, new Runnable() {
            @Override
            public void run() {
                writeClipboard(session.getSelectedText());
            }
        }));
        items.add(MenuItem.action("Paste", "Ctrl+V", hasClip && !snap.isReadOnly(), new Runnable() {
            @Override
            public void run() {
                session.paste(clip);
            }
        }));
        if (hasSel && hasClip && WtiLiveEditorSession.isSingleUrl(clip.trim()) && !snap.isReadOnly()) {
            items.add(MenuItem.action("Paste raw URL text", "", true, new Runnable() {
                @Override
                public void run() {
                    session.pasteRaw(clip);
                }
            }));
        }
        if (insideSection && clipHasBraces && !snap.isReadOnly()) {
            items.add(MenuItem.action("Paste (escape braces)", "", true, new Runnable() {
                @Override
                public void run() {
                    session.pasteEscapingBraces(clip);
                }
            }));
        }
        items.add(MenuItem.action("Select Word", "2x Click", !snap.getSource().isEmpty(), new Runnable() {
            @Override
            public void run() {
                session.selectWordAt(snap.getCaretOffset());
            }
        }));
        items.add(MenuItem.action("Select Line", "3x Click", !snap.getSource().isEmpty(), new Runnable() {
            @Override
            public void run() {
                session.selectLineAt(snap.getCaretOffset());
            }
        }));
        items.add(MenuItem.action("Select All", "Ctrl+A", !snap.getSource().isEmpty(), new Runnable() {
            @Override
            public void run() {
                session.selectAll();
            }
        }));

        items.add(MenuItem.sep());

        // 2. Context-aware authoring actions
        if (hasSel) {
            items.add(MenuItem.action("Wrap as [Link]", "Ctrl+K", true, new Runnable() {
                @Override
                public void run() {
                    session.wrapSelectionAsLink();
                }
            }));
            items.add(MenuItem.action("Extract to [Section]->{}", "", true, new Runnable() {
                @Override
                public void run() {
                    session.extractSelectionToSection(WtiEmbedVariant.SEPARATE_LARGE, "section");
                }
            }));
            items.add(MenuItem.action("Extract to (Inline Note)<-{}", "", true, new Runnable() {
                @Override
                public void run() {
                    session.extractSelectionToSection(WtiEmbedVariant.INLINE_SMALL, "note");
                }
            }));
            items.add(MenuItem.action("Extract & Rename", "Ctrl+Shift+E", !snap.isReadOnly(), new Runnable() {
                @Override
                public void run() {
                    session.extractSelectionToSection(WtiEmbedVariant.INLINE_SMALL, "note");
                }
            }));
            items.add(MenuItem.action("Bold (*...*)", "Ctrl+B", !snap.isReadOnly(), new Runnable() {
                @Override
                public void run() {
                    session.wrapSelection("*", "*");
                }
            }));
            items.add(MenuItem.action("Italic (_..._)", "Ctrl+I", !snap.isReadOnly(), new Runnable() {
                @Override
                public void run() {
                    session.wrapSelection("_", "_");
                }
            }));
            items.add(MenuItem.action("Underline (__...__)", "Ctrl+U", !snap.isReadOnly(), new Runnable() {
                @Override
                public void run() {
                    session.wrapSelection("__", "__");
                }
            }));
            items.add(MenuItem.action("Inline Code (`...`)", "Ctrl+Shift+C", true, new Runnable() {
                @Override
                public void run() {
                    session.wrapSelection("`", "`");
                }
            }));
        } else {
            if (session.hasLinkAtCaret()) {
                items.add(MenuItem.action("Edit Link / Convert...", "Ctrl+Space", true, new Runnable() {
                    @Override
                    public void run() {
                        session.engageLinkPopover(false);
                    }
                }));
            }
            items.add(MenuItem.action("Insert [Section]->{}", "", true, new Runnable() {
                @Override
                public void run() {
                    session.insertSectionAtCaret(WtiEmbedVariant.SEPARATE_LARGE, "section");
                }
            }));
            items.add(MenuItem.action("Insert (Inline Note)<-{}", "", true, new Runnable() {
                @Override
                public void run() {
                    session.insertSectionAtCaret(WtiEmbedVariant.INLINE_SMALL, "note");
                }
            }));
        }

        // 3. Active section controls
        if (insideSection) {
            final long activeId = snap.getActiveEmbedId();
            items.add(MenuItem.sep());
            items.add(MenuItem.action("Rename Section", "F2", onRenameActiveRequested != null, new Runnable() {
                @Override
                public void run() {
                    if (onRenameActiveRequested != null) {
                        onRenameActiveRequested.run();
                    }
                }
            }));
            items.add(MenuItem.action("Mode: [page]  ->", "Alt+1", true, new Runnable() {
                @Override
                public void run() {
                    session.changeEmbedVariant(activeId, WtiEmbedVariant.SEPARATE_LARGE);
                }
            }));
            items.add(MenuItem.action("Mode: [peek]  <-", "Alt+2", true, new Runnable() {
                @Override
                public void run() {
                    session.changeEmbedVariant(activeId, WtiEmbedVariant.SEPARATE_SMALL);
                }
            }));
            items.add(MenuItem.action("Mode: (below) ->", "Alt+3", true, new Runnable() {
                @Override
                public void run() {
                    session.changeEmbedVariant(activeId, WtiEmbedVariant.INLINE_LARGE);
                }
            }));
            items.add(MenuItem.action("Mode: (note)  <-", "Alt+4", true, new Runnable() {
                @Override
                public void run() {
                    session.changeEmbedVariant(activeId, WtiEmbedVariant.INLINE_SMALL);
                }
            }));
            items.add(MenuItem.action("Exit Bottom", "}", true, new Runnable() {
                @Override
                public void run() {
                    session.escape();
                }
            }));
            items.add(MenuItem.action("Collapse Section", "", true, new Runnable() {
                @Override
                public void run() {
                    session.collapseEmbed(activeId);
                }
            }));
        }

        // 4. Document actions
        items.add(MenuItem.sep());
        items.add(MenuItem.action("Find...", "Ctrl+F", onFindRequested != null, new Runnable() {
            @Override
            public void run() {
                if (onFindRequested != null) {
                    onFindRequested.run();
                }
            }
        }));
        items.add(MenuItem.action(
                snap.isReadOnly() ? "Unlock Card (Edit)" : "Lock Card (Read-only)",
                "Ctrl+Shift+R",
                true,
                new Runnable() {
                    @Override
                    public void run() {
                        session.toggleReadOnly();
                    }
                }));
        items.add(MenuItem.action("Undo", "Ctrl+Z", snap.canUndo(), new Runnable() {
            @Override
            public void run() {
                session.undo();
            }
        }));
        items.add(MenuItem.action("Redo", "Ctrl+Y", snap.canRedo(), new Runnable() {
            @Override
            public void run() {
                session.redo();
            }
        }));
        items.add(MenuItem.action("Save", "Ctrl+S", true, new Runnable() {
            @Override
            public void run() {
                if (onSaveRequested != null) {
                    onSaveRequested.run();
                }
            }
        }));
        if (snap.isDirty()) {
            items.add(MenuItem.action("Revert to Saved", "", true, new Runnable() {
                @Override
                public void run() {
                    session.revertToSaved();
                }
            }));
        }
    }

    private void rebuildRows() {
        clearChildren();
        rowActors.clear();
        for (int i = 0; i < items.size(); i++) {
            final int idx = i;
            final MenuItem item = items.get(i);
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
            final Label.LabelStyle style = item.enabled ? theme.getDarkStatusStyle() : theme.getDarkMutedStyle();
            final Label name = new Label(item.label, style);
            name.setAlignment(Align.left);
            row.add(name).growX().left().padRight(14f);
            if (!item.shortcut.isEmpty()) {
                final Label sc = new Label(item.shortcut, theme.getDarkMutedStyle());
                sc.setAlignment(Align.right);
                row.add(sc).right();
            }
            if (item.enabled) {
                row.addListener(new InputListener() {
                    @Override
                    public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                        if (pointer == -1) {
                            selectedIndex = idx;
                            updateRowHighlights();
                        }
                    }
                });
                row.addListener(new ClickListener() {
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
        for (int step = 0; step < items.size(); step++) {
            selectedIndex = (selectedIndex + delta + items.size()) % items.size();
            final MenuItem item = items.get(selectedIndex);
            if (!item.separator && item.enabled) {
                updateRowHighlights();
                return;
            }
        }
    }

    private int firstEnabledIndex() {
        for (int i = 0; i < items.size(); i++) {
            if (!items.get(i).separator && items.get(i).enabled) {
                return i;
            }
        }
        return -1;
    }

    private void activateSelected() {
        if (selectedIndex < 0 || selectedIndex >= items.size()) {
            hideMenu(true);
            return;
        }
        final MenuItem item = items.get(selectedIndex);
        hideMenu(false);
        if (item.enabled && item.action != null) {
            item.action.run();
        }
        if (returnFocusToEditor != null && !session.isPopoverEngaged()) {
            returnFocusToEditor.run();
        }
    }

    private static String readClipboard() {
        if (Gdx.app == null || Gdx.app.getClipboard() == null) {
            return "";
        }
        final String s = Gdx.app.getClipboard().getContents();
        return s == null ? "" : s;
    }

    private static void writeClipboard(String text) {
        if (text != null && !text.isEmpty() && Gdx.app != null && Gdx.app.getClipboard() != null) {
            Gdx.app.getClipboard().setContents(text);
        }
    }
}
