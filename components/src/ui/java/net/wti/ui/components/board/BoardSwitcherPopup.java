package net.wti.ui.components.board;

import com.badlogic.gdx.Input.Buttons;
import com.badlogic.gdx.Input.Keys;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.IntSet;
import net.wti.ui.view.responsive.ResponsiveContentScrollPane;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Floating overlay popup owned by {@link BoardSwitcherView}.
///
/// Renders a click-away backdrop, a scrollable chooser list, and accessible
/// row buttons with stable actor names, touch-sized hit targets, and responsive
/// desktop/compact placement clamped within its overlay host bounds.
final class BoardSwitcherPopup {

    /// Callbacks from popup input back into {@link BoardSwitcherView}.
    interface Callbacks {
        void onItemActivated(String boardId);

        void onItemFocused(String boardId);

        void onDismissRequested(boolean restoreFocus);

        String onMoveHighlight(int delta);

        String onHighlightFirst();

        String onHighlightLast();
    }

    private final Skin skin;
    private final BoardSwitcherStyle style;
    private final Callbacks callbacks;

    private final Group overlay = new Group();
    private final Actor backdrop = new Actor();
    private final Table chooser = new Table();
    private final Table itemList = new Table();
    private final ResponsiveContentScrollPane scrollPane;
    private final Map<String, Button> itemButtons = new LinkedHashMap<String, Button>();
    private final Vector2 tmpMin = new Vector2();
    private final Vector2 tmpMax = new Vector2();

    private int renderGeneration;
    private boolean compactLayout;

    BoardSwitcherPopup(
            final Skin skin,
            final BoardSwitcherStyle style,
            final Callbacks callbacks
    ) {
        this.skin = skin;
        this.style = style;
        this.callbacks = callbacks;

        overlay.setName("board-switcher-overlay");
        overlay.setTouchable(Touchable.childrenOnly);

        backdrop.setName("board-switcher-backdrop");
        backdrop.setTouchable(Touchable.enabled);
        backdrop.addListener(new InputListener() {
            @Override
            public boolean touchDown(
                    final InputEvent event,
                    final float x,
                    final float y,
                    final int pointer,
                    final int button
            ) {
                event.stop();
                callbacks.onDismissRequested(true);
                return true;
            }
        });

        itemList.top().left();

        scrollPane = new ResponsiveContentScrollPane(itemList, style.scrollPaneStyle);
        scrollPane.setName(BoardSwitcherView.NAME_CHOOSER_SCROLL);
        scrollPane.setOverscroll(false, false);

        chooser.setName(BoardSwitcherView.NAME_CHOOSER);
        chooser.setTouchable(Touchable.enabled);
        chooser.setBackground(style.chooserBackground);
        final float pad = nonNegative(style.chooserPadding);
        chooser.pad(pad);
        chooser.top().left();
        chooser.add(scrollPane).grow().fill().minWidth(0f).minHeight(0f);
        chooser.addListener(new InputListener() {
            @Override
            public boolean keyDown(final InputEvent event, final int keycode) {
                return handleChooserKeyDown(event, keycode);
            }
        });

        overlay.addActor(backdrop);
        overlay.addActor(chooser);
    }

    Table getChooserTable() {
        return chooser;
    }

    Button getItemButton(final String boardId) {
        if (boardId == null) {
            return null;
        }
        return itemButtons.get(boardId);
    }

    boolean isCompactLayout() {
        return compactLayout;
    }

    boolean ownsActor(final Actor actor) {
        return actor != null && (actor == overlay || actor.isDescendantOf(overlay));
    }

    void attachTo(final Group overlayParent) {
        if (overlay.getParent() != overlayParent) {
            overlayParent.addActor(overlay);
        }
        overlay.toFront();
    }

    void detach() {
        renderGeneration++;
        overlay.remove();
        itemButtons.clear();
        itemList.clearChildren();
    }

    /// Rebuilds the chooser rows from the current snapshot.
    ///
    /// Increments {@code renderGeneration} so a pointer pressed on an earlier row
    /// cannot commit a different item after a live snapshot update.
    void rebuildItems(
            final BoardSwitchSnapshot snapshot,
            final BoardSwitchIconProvider iconProvider
    ) {
        renderGeneration++;
        itemList.clearChildren();
        itemButtons.clear();

        final List<BoardSwitchItem> items = snapshot.getItems();
        if (items.isEmpty()) {
            final Label.LabelStyle emptyStyle = style.subtitleLabelStyle != null
                    ? style.subtitleLabelStyle
                    : style.itemLabelStyle;
            final Label emptyLabel = new Label(nonNull(style.emptyListText), emptyStyle);
            emptyLabel.setName(BoardSwitcherView.NAME_EMPTY);
            emptyLabel.setWrap(true);
            emptyLabel.setAlignment(Align.center);
            itemList.add(emptyLabel)
                    .growX()
                    .fillX()
                    .minWidth(0f)
                    .minHeight(nonNegative(style.minTouchTargetHeight))
                    .pad(nonNegative(style.itemPadVertical), nonNegative(style.itemPadHorizontal),
                            nonNegative(style.itemPadVertical), nonNegative(style.itemPadHorizontal))
                    .row();
            itemList.invalidateHierarchy();
            return;
        }

        final String currentId = snapshot.getCurrentBoardId();
        final float spacing = nonNegative(style.itemSpacing);
        for (int i = 0; i < items.size(); i++) {
            final BoardSwitchItem item = items.get(i);
            final boolean isCurrent = item.isConfigured() && item.getId().equals(currentId);
            final Button rowButton = createItemButton(item, isCurrent, iconProvider);
            itemButtons.put(item.getId(), rowButton);
            itemList.add(rowButton)
                    .growX()
                    .fillX()
                    .minWidth(0f)
                    .padTop(i == 0 ? 0f : spacing)
                    .row();
        }
        itemList.invalidateHierarchy();
    }

    /// Focuses the item button matching {@code boardId} and reveals it inside the scroll pane.
    boolean focusItem(final Stage stage, final String boardId) {
        if (stage == null) {
            return false;
        }
        final Button button = getItemButton(boardId);
        if (button == null) {
            return stage.setKeyboardFocus(chooser);
        }
        final boolean focused = stage.setKeyboardFocus(button);
        revealButton(button);
        return focused;
    }

    /// Measures and places the chooser relative to {@code trigger} inside {@code overlayParent}.
    void positionRelativeTo(final Actor trigger, final Group overlayParent) {
        final Stage stage = trigger.getStage();
        float parentWidth = overlayParent.getWidth();
        float parentHeight = overlayParent.getHeight();
        if (stage != null && overlayParent == stage.getRoot()) {
            if (parentWidth <= 0f) {
                parentWidth = stage.getWidth();
            }
            if (parentHeight <= 0f) {
                parentHeight = stage.getHeight();
            }
        }
        parentWidth = nonNegative(parentWidth);
        parentHeight = nonNegative(parentHeight);

        overlay.setBounds(0f, 0f, parentWidth, parentHeight);
        backdrop.setBounds(0f, 0f, parentWidth, parentHeight);

        tmpMin.set(0f, 0f);
        tmpMax.set(trigger.getWidth(), trigger.getHeight());
        trigger.localToStageCoordinates(tmpMin);
        trigger.localToStageCoordinates(tmpMax);
        overlayParent.stageToLocalCoordinates(tmpMin);
        overlayParent.stageToLocalCoordinates(tmpMax);

        final float triggerLeft = Math.min(tmpMin.x, tmpMax.x);
        final float triggerRight = Math.max(tmpMin.x, tmpMax.x);
        final float triggerBottom = Math.min(tmpMin.y, tmpMax.y);
        final float triggerTop = Math.max(tmpMin.y, tmpMax.y);
        final float triggerWidth = Math.max(0f, triggerRight - triggerLeft);

        final float margin = nonNegative(style.viewportMargin);
        final float maxUsableWidth = Math.max(0f, parentWidth - margin * 2f);
        final float maxUsableHeight = Math.max(0f, parentHeight - margin * 2f);
        final float horizontalPadding = chooser.getPadLeft() + chooser.getPadRight();
        final float verticalPadding = chooser.getPadTop() + chooser.getPadBottom();

        compactLayout = parentWidth <= nonNegative(style.compactBreakpointWidth);
        final float chooserWidth;
        final float x;
        if (compactLayout) {
            chooserWidth = maxUsableWidth;
            x = margin;
        } else {
            itemList.invalidate();
            final float naturalWidth = itemList.getPrefWidth() + horizontalPadding;
            final float maxWidthCap = style.maxChooserWidth > 0f
                    ? Math.min(style.maxChooserWidth, maxUsableWidth)
                    : maxUsableWidth;
            final float minWidthCap = Math.min(nonNegative(style.minChooserWidth), maxWidthCap);
            final float targetWidth = Math.max(triggerWidth, Math.max(naturalWidth, minWidthCap));
            chooserWidth = clamp(targetWidth, minWidthCap, maxWidthCap);
            final float maxX = Math.max(margin, parentWidth - margin - chooserWidth);
            x = clamp(triggerLeft, margin, maxX);
        }

        // Assign width first so wrapped subtitle labels report accurate height.
        final float innerWidth = Math.max(0f, chooserWidth - horizontalPadding);
        itemList.setWidth(innerWidth);
        itemList.invalidateHierarchy();
        itemList.validate();

        final float naturalHeight = itemList.getPrefHeight() + verticalPadding;
        final float heightCap = style.maxChooserHeight > 0f
                ? Math.min(style.maxChooserHeight, maxUsableHeight)
                : maxUsableHeight;
        final float desiredHeight = Math.min(naturalHeight, heightCap);

        final float gap = nonNegative(style.popupGap);
        final float availableBelow = Math.max(0f, triggerBottom - margin - gap);
        final float availableAbove = Math.max(0f, parentHeight - triggerTop - margin - gap);
        final float minTouchHeight = nonNegative(style.minTouchTargetHeight);

        final float height;
        final float y;
        if (availableBelow >= desiredHeight
                || (availableBelow >= availableAbove && availableBelow >= minTouchHeight)) {
            height = Math.min(desiredHeight, availableBelow);
            y = triggerBottom - gap - height;
        } else if (availableAbove >= minTouchHeight || availableAbove > availableBelow) {
            height = Math.min(desiredHeight, availableAbove);
            y = triggerTop + gap;
        } else {
            height = Math.min(desiredHeight, maxUsableHeight);
            y = margin;
        }

        final float clampedHeight = Math.min(height, maxUsableHeight);
        final float maxY = Math.max(margin, parentHeight - margin - clampedHeight);
        final float clampedY = clamp(y, margin, maxY);

        chooser.setBounds(x, clampedY, chooserWidth, clampedHeight);
        chooser.validate();
        scrollPane.validate();
    }

    private Button createItemButton(
            final BoardSwitchItem item,
            final boolean isCurrent,
            final BoardSwitchIconProvider iconProvider
    ) {
        final Button.ButtonStyle rowStyle = resolveRowButtonStyle(item, isCurrent);
        final float minTouchHeight = nonNegative(style.minTouchTargetHeight);
        final Button button = new Button(rowStyle) {
            @Override
            public float getMinHeight() {
                return Math.max(super.getMinHeight(), minTouchHeight);
            }
        };
        button.setName(BoardSwitcherView.itemActorName(item.getId()));
        button.setProgrammaticChangeEvents(false);
        button.setChecked(isCurrent);
        button.addListener(new ChangeListener() {
            @Override
            public void changed(final ChangeEvent event, final Actor actor) {
                // Keep checked state strictly host-driven from the latest snapshot.
                event.cancel();
            }
        });

        button.left();
        button.pad(
                nonNegative(style.itemPadVertical),
                nonNegative(style.itemPadHorizontal),
                nonNegative(style.itemPadVertical),
                nonNegative(style.itemPadHorizontal)
        );

        final Actor icon = BoardSwitcherIconSlot.create(
                item,
                skin,
                style,
                iconProvider,
                BoardSwitcherView.NAME_ITEM_ICON_PREFIX + item.getId()
        );
        final float iconSize = nonNegative(style.itemIconSize);
        button.add(icon)
                .size(iconSize)
                .center()
                .padRight(nonNegative(style.iconTextGap));

        final Table textColumn = new Table();
        textColumn.setTouchable(Touchable.disabled);
        textColumn.left();
        final Label nameLabel = new Label(item.getName(), style.itemLabelStyle);
        nameLabel.setName(BoardSwitcherView.NAME_ITEM_NAME_PREFIX + item.getId());
        nameLabel.setAlignment(Align.left);
        nameLabel.setEllipsis(true);
        nameLabel.setTouchable(Touchable.disabled);
        textColumn.add(nameLabel).growX().fillX().minWidth(0f).left();

        if (item.getSubtitle() != null) {
            final Label.LabelStyle subtitleStyle = style.subtitleLabelStyle != null
                    ? style.subtitleLabelStyle
                    : style.itemLabelStyle;
            final Label subtitleLabel = new Label(item.getSubtitle(), subtitleStyle);
            subtitleLabel.setAlignment(Align.left);
            subtitleLabel.setWrap(true);
            subtitleLabel.setTouchable(Touchable.disabled);
            textColumn.row();
            textColumn.add(subtitleLabel).growX().fillX().minWidth(0f).left();
        }
        button.add(textColumn).growX().fillX().minWidth(0f).left();

        final String badgeText = resolveStatusText(item, isCurrent);
        if (badgeText != null) {
            final Label.LabelStyle badgeStyle = style.badgeLabelStyle != null
                    ? style.badgeLabelStyle
                    : style.itemLabelStyle;
            final Label badge = new Label(badgeText, badgeStyle);
            badge.setName(BoardSwitcherView.NAME_ITEM_STATUS_PREFIX + item.getId());
            badge.setAlignment(Align.right);
            badge.setWrap(false);
            badge.setTouchable(Touchable.disabled);
            button.add(badge).right().padLeft(nonNegative(style.textBadgeGap));
        }

        final int buttonGeneration = renderGeneration;
        button.addListener(new ClickListener(-1) {
            private int pressedGeneration = -1;

            @Override
            public boolean touchDown(
                    final InputEvent event,
                    final float x,
                    final float y,
                    final int pointer,
                    final int mouseButton
            ) {
                if (pointer == 0 && mouseButton != Buttons.LEFT) {
                    return false;
                }
                if (button.isDisabled() || button.getParent() == null) {
                    return false;
                }
                final boolean accepted = super.touchDown(event, x, y, pointer, mouseButton);
                if (accepted) {
                    pressedGeneration = buttonGeneration;
                }
                return accepted;
            }

            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                if (pressedGeneration != renderGeneration
                        || button.isDisabled()
                        || button.getParent() == null) {
                    return;
                }
                pressedGeneration = -1;
                callbacks.onItemActivated(item.getId());
            }
        });

        button.addListener(new StandaloneItemKeyListener(button, item.getId(), buttonGeneration));
        button.addListener(new FocusListener() {
            @Override
            public void keyboardFocusChanged(
                    final FocusEvent event,
                    final Actor actor,
                    final boolean focused
            ) {
                if (focused) {
                    callbacks.onItemFocused(item.getId());
                    revealButton(button);
                }
            }
        });

        return button;
    }

    private Button.ButtonStyle resolveRowButtonStyle(
            final BoardSwitchItem item,
            final boolean isCurrent
    ) {
        if (!item.isConfigured() && style.unconfiguredItemButtonStyle != null) {
            return style.unconfiguredItemButtonStyle;
        }
        if (isCurrent && style.currentItemButtonStyle != null) {
            return style.currentItemButtonStyle;
        }
        return style.itemButtonStyle;
    }

    private String resolveStatusText(final BoardSwitchItem item, final boolean isCurrent) {
        if (!item.isConfigured()) {
            if (item.getActionLabel() != null) {
                return item.getActionLabel();
            }
            return emptyToNull(style.unconfiguredActionText);
        }
        if (isCurrent) {
            return emptyToNull(style.currentMarkerText);
        }
        return null;
    }

    private boolean handleChooserKeyDown(final InputEvent event, final int keycode) {
        final Stage stage = event.getStage();
        if (keycode == Keys.ESCAPE) {
            event.stop();
            callbacks.onDismissRequested(true);
            return true;
        }
        final String targetId;
        if (keycode == Keys.DOWN) {
            targetId = callbacks.onMoveHighlight(1);
        } else if (keycode == Keys.UP) {
            targetId = callbacks.onMoveHighlight(-1);
        } else if (keycode == Keys.HOME) {
            targetId = callbacks.onHighlightFirst();
        } else if (keycode == Keys.END) {
            targetId = callbacks.onHighlightLast();
        } else {
            return false;
        }
        if (targetId != null) {
            focusItem(stage, targetId);
        }
        event.stop();
        return true;
    }

    private void revealButton(final Button button) {
        scrollPane.validate();
        final Actor content = scrollPane.getActor();
        if (content == null || !button.isDescendantOf(content)) {
            return;
        }
        final Vector2 position = button.localToAscendantCoordinates(content, new Vector2());
        scrollPane.scrollTo(position.x, position.y, button.getWidth(), button.getHeight());
        scrollPane.updateVisualScroll();
    }

    private static float clamp(final float value, final float min, final float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static float nonNegative(final float value) {
        return Math.max(0f, value);
    }

    private static String nonNull(final String value) {
        return value == null ? "" : value;
    }

    private static String emptyToNull(final String value) {
        if (value == null || value.trim().isEmpty()) {
            return null;
        }
        return value;
    }

    /// Standalone Enter/Space activation fallback when no Stage-level keyboard focus scope is installed.
    private final class StandaloneItemKeyListener extends InputListener {

        private final Button button;
        private final String boardId;
        private final int buttonGeneration;
        private final IntSet heldKeys = new IntSet(3);
        private int armedKey = -1;
        private int armedGeneration = -1;

        private StandaloneItemKeyListener(
                final Button button,
                final String boardId,
                final int buttonGeneration
        ) {
            this.button = button;
            this.boardId = boardId;
            this.buttonGeneration = buttonGeneration;
            button.addListener(new FocusListener() {
                @Override
                public void keyboardFocusChanged(
                        final FocusEvent event,
                        final Actor actor,
                        final boolean focused
                ) {
                    if (!focused) {
                        armedKey = -1;
                        armedGeneration = -1;
                    }
                }
            });
        }

        @Override
        public boolean keyDown(final InputEvent event, final int keycode) {
            if (!isActivationKey(keycode)) {
                return false;
            }
            if (button.isDisabled() || buttonGeneration != renderGeneration) {
                return false;
            }
            final boolean fresh = heldKeys.add(keycode);
            if (fresh && armedKey == -1) {
                armedKey = keycode;
                armedGeneration = buttonGeneration;
            }
            event.stop();
            return true;
        }

        @Override
        public boolean keyUp(final InputEvent event, final int keycode) {
            if (!isActivationKey(keycode)) {
                return false;
            }
            final boolean held = heldKeys.remove(keycode);
            if (armedKey != keycode) {
                return false;
            }
            final int expectedGeneration = armedGeneration;
            armedKey = -1;
            armedGeneration = -1;
            final Stage stage = event.getStage();
            if (held
                    && expectedGeneration == renderGeneration
                    && !button.isDisabled()
                    && button.getParent() != null
                    && stage != null
                    && stage.getKeyboardFocus() == button) {
                callbacks.onItemActivated(boardId);
            }
            event.stop();
            return true;
        }
    }

    static boolean isActivationKey(final int keycode) {
        return keycode == Keys.ENTER
                || keycode == Keys.NUMPAD_ENTER
                || keycode == Keys.SPACE;
    }
}
