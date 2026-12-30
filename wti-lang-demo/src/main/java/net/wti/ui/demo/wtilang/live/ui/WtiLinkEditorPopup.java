package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentMode;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.LinkIntentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiLinkSuggestion;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

import java.util.Collections;
import java.util.List;

/// Stage-anchored non-stealing link editor popover covering all 4 embed variants,
/// document/heading type-ahead, external URLs, and reserved {@code wti:} action slots.
///
/// In {@link LinkIntentMode#AMBIENT} / {@link LinkIntentMode#INLINE_TARGET} it floats
/// passively below `[label]` without stealing keyboard focus. Engaging via `Tab`,
/// `Ctrl+Space`, or click focuses the filter field and enables `Up`/`Down`/`Enter`/`Esc`.
public final class WtiLinkEditorPopup extends Table {

    private static final float POPUP_WIDTH = 420f;
    private static final float POPUP_MAX_HEIGHT = 270f;

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final Runnable returnFocusToEditor;

    private final Label headerLabel;
    private final TextField filterField;
    private final Table listTable;
    private final ScrollPane listScroll;

    private List<WtiLinkSuggestion> items = Collections.emptyList();
    private int selectedIndex;
    private boolean updatingFilter;

    public WtiLinkEditorPopup(
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            Runnable returnFocusToEditor) {
        this.session = session;
        this.theme = theme;
        this.returnFocusToEditor = returnFocusToEditor;

        setVisible(false);
        if (theme.getPopupBg() != null) {
            setBackground(theme.getPopupBg());
        }
        pad(8f);
        top().left();

        this.headerLabel = new Label("", theme.getMutedStyle());
        this.headerLabel.setAlignment(Align.left);
        this.headerLabel.setWrap(true);

        this.filterField = new TextField("", theme.getFieldStyle());
        this.filterField.setMessageText("Filter docs, #heading, https://, wti:, or mode...");
        this.filterField.setTextFieldListener(new TextField.TextFieldListener() {
            @Override
            public void keyTyped(TextField textField, char c) {
                if (!updatingFilter && session.isPopoverEngaged()) {
                    session.updatePopoverQuery(textField.getText());
                }
            }
        });
        this.filterField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.DOWN) {
                    stepSelection(1);
                    return true;
                }
                if (keycode == Input.Keys.UP) {
                    stepSelection(-1);
                    return true;
                }
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    commitSelected();
                    return true;
                }
                if (keycode == Input.Keys.ESCAPE) {
                    session.dismissLinkPopover();
                    if (WtiLinkEditorPopup.this.returnFocusToEditor != null) {
                        WtiLinkEditorPopup.this.returnFocusToEditor.run();
                    }
                    return true;
                }
                return false;
            }
        });

        this.listTable = new Table();
        this.listTable.top().left();
        this.listScroll = new ScrollPane(listTable, theme.getScrollPaneStyle());
        this.listScroll.setScrollingDisabled(true, false);
        this.listScroll.setFadeScrollBars(false);

        add(headerLabel).growX().padBottom(4f).row();
        add(filterField).growX().padBottom(6f).row();
        add(listScroll).growX().maxHeight(POPUP_MAX_HEIGHT - 74f).top().left();
    }

    public boolean containsActor(com.badlogic.gdx.scenes.scene2d.Actor actor) {
        return actor != null && (actor == this || actor.isDescendantOf(this));
    }

    public void updateIntent(LinkIntentSnapshot intent, WtiFlowTextBlock.StageAnchor anchor) {
        if (intent == null || anchor == null) {
            setVisible(false);
            return;
        }
        final boolean engaged = intent.getMode() == LinkIntentMode.POPOVER_ENGAGED;
        this.items = intent.getSuggestions();
        if (intent.getMode() == LinkIntentMode.INLINE_TARGET) {
            selectedIndex = Math.max(0, Math.min(intent.getSelectedSuggestionIndex(), Math.max(0, items.size() - 1)));
        } else if (selectedIndex >= items.size()) {
            selectedIndex = Math.max(0, items.size() - 1);
        }

        if (intent.getMode() == LinkIntentMode.AMBIENT) {
            headerLabel.setText("[" + intent.getRawLabel() + "]  Type ->{ or prose · Tab / Ctrl+Space for menu");
        } else if (intent.getMode() == LinkIntentMode.INLINE_TARGET) {
            headerLabel.setText("[" + intent.getRawLabel() + "](target)  Up/Down select · Enter/Tab commit · ) close");
        } else {
            headerLabel.setText("Link Editor: [" + intent.getRawLabel() + "]  (Up/Down, Enter commit, Esc cancel)");
        }

        filterField.setVisible(engaged);
        if (engaged && !filterField.getText().equals(intent.getQueryText())) {
            updatingFilter = true;
            filterField.setText(intent.getQueryText());
            filterField.setCursorPosition(filterField.getText().length());
            updatingFilter = false;
        }

        rebuildRows();
        pack();
        setWidth(Math.min(POPUP_WIDTH, getStage() != null ? Math.max(220f, getStage().getWidth() - 24f) : POPUP_WIDTH));
        final float desiredH = Math.min(POPUP_MAX_HEIGHT, getPrefHeight());
        setHeight(desiredH);

        positionNear(anchor);
        setVisible(true);
        toFront();

        if (engaged) {
            final Stage stage = getStage();
            if (stage != null && stage.getKeyboardFocus() != filterField) {
                stage.setKeyboardFocus(filterField);
            }
        }
    }

    private void positionNear(WtiFlowTextBlock.StageAnchor anchor) {
        final Stage stage = getStage();
        final float stageW = stage != null ? stage.getWidth() : 1280f;
        final float stageH = stage != null ? stage.getHeight() : 820f;
        float x = Math.max(12f, Math.min(anchor.x, stageW - getWidth() - 12f));
        float y = anchor.y - getHeight() - 4f;
        // Flip above the caret line when close to the bottom edge.
        if (y < 12f) {
            y = Math.min(stageH - getHeight() - 12f, anchor.y + anchor.lineHeight + 6f);
        }
        setPosition(x, y);
    }

    private void stepSelection(int delta) {
        if (items.isEmpty()) {
            return;
        }
        selectedIndex = (selectedIndex + delta + items.size()) % items.size();
        rebuildRows();
    }

    private void commitSelected() {
        if (items.isEmpty()) {
            session.dismissLinkPopover();
        } else {
            final int idx = Math.max(0, Math.min(selectedIndex, items.size() - 1));
            session.applyLinkSuggestion(items.get(idx));
        }
        if (returnFocusToEditor != null) {
            returnFocusToEditor.run();
        }
    }

    private void rebuildRows() {
        listTable.clearChildren();
        if (items.isEmpty()) {
            listTable.add(new Label("No matching targets", theme.getMutedStyle())).left().pad(4f);
            return;
        }
        final int limit = Math.min(items.size(), 24);
        for (int i = 0; i < limit; i++) {
            final int index = i;
            final WtiLinkSuggestion s = items.get(i);
            final Table row = new Table();
            row.pad(4f, 6f, 4f, 6f);
            row.left();
            if (i == selectedIndex && theme.getPopupRowSelectedBg() != null) {
                row.setBackground(theme.getPopupRowSelectedBg());
            }
            final Label title = new Label(s.getDisplayTitle(), theme.getUiStyle());
            title.setEllipsis(true);
            final Label sub = new Label(s.getSubtitle(), theme.getMutedStyle());
            sub.setEllipsis(true);
            row.add(title).growX().left().row();
            if (!s.getSubtitle().isEmpty()) {
                row.add(sub).growX().left();
            }
            row.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    // A previous row's index may now identify a different query's choice.
                    if (index >= items.size() || items.get(index) != s) {
                        return;
                    }
                    selectedIndex = index;
                    commitSelected();
                }
            });
            listTable.add(row).growX().padBottom(2f).row();
        }
    }
}
