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
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextTooltip;
import com.badlogic.gdx.scenes.scene2d.ui.TooltipManager;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.FocusListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.IntSet;
import com.badlogic.gdx.utils.Scaling;
import net.wti.ui.components.IsSkinnable;
import net.wti.ui.components.SizingTextTooltip;
import net.wti.ui.view.api.IsGdxView;

/// Generic reusable Scene2D board switcher component.
///
/// Displays the active board's icon and name inside an accessible trigger button.
/// One tap (or Enter/Space/Up/Down) opens a responsive chooser; activating a configured
/// entry emits {@link BoardSwitchListener#onBoardSelected(String)}, and activating an
/// unconfigured entry emits {@link BoardSwitchListener#onUnconfiguredAction(String)}.
///
/// This component is pure: it performs no IO, networking, or persistence, and never
/// mutates its active board optimistically. Mutate and interact with it on the libGDX
/// render thread when running in a real backend.
public class BoardSwitcherView extends Table implements IsGdxView, IsSkinnable {

    public static final String NAME_ROOT = "board-switcher";
    public static final String NAME_TRIGGER = "board-switcher-trigger";
    public static final String NAME_TRIGGER_ICON = "board-switcher-trigger-icon";
    public static final String NAME_TRIGGER_NAME = "board-switcher-trigger-name";
    public static final String NAME_TRIGGER_INDICATOR = "board-switcher-trigger-indicator";
    public static final String NAME_CHOOSER = "board-switcher-chooser";
    public static final String NAME_CHOOSER_SCROLL = "board-switcher-chooser-scroll";
    public static final String NAME_EMPTY = "board-switcher-empty";
    public static final String NAME_ITEM_PREFIX = "board-switcher-item-";
    public static final String NAME_ITEM_ICON_PREFIX = "board-switcher-item-icon-";
    public static final String NAME_ITEM_NAME_PREFIX = "board-switcher-item-name-";
    public static final String NAME_ITEM_STATUS_PREFIX = "board-switcher-item-status-";

    private final Skin skin;
    private final BoardSwitcherStyle style;
    private final BoardSwitchListener listener;
    private final BoardSwitchState state = new BoardSwitchState();
    private final Button triggerButton;
    private final BoardSwitcherPopup popup;

    private final Vector2 tmpTriggerOrigin = new Vector2();
    private BoardSwitchIconProvider iconProvider;
    private Group customOverlayParent;
    private Stage activeStage;
    private boolean stageListenersAttached;
    private boolean repositioning;
    private int triggerGeneration;
    private SizingTextTooltip triggerTooltip;

    private float lastStageWidth = -1f;
    private float lastStageHeight = -1f;
    private float lastTriggerStageX = Float.NaN;
    private float lastTriggerStageY = Float.NaN;
    private float lastTriggerWidth = -1f;
    private float lastTriggerHeight = -1f;

    private final InputListener stageKeyListener = new InputListener() {
        @Override
        public boolean keyDown(final InputEvent event, final int keycode) {
            if (keycode == Keys.ESCAPE && state.isChooserOpen()) {
                event.stop();
                closeChooserInternal(true);
                return true;
            }
            return false;
        }
    };

    private final FocusListener stageFocusListener = new FocusListener() {
        @Override
        public void keyboardFocusChanged(
                final FocusEvent event,
                final Actor actor,
                final boolean focused
        ) {
            if (!focused || !state.isChooserOpen() || actor == null) {
                return;
            }
            if (!popup.ownsActor(actor) && !isTriggerOrDescendant(actor)) {
                // Focus moved elsewhere (e.g., Tab traversal); dismiss without stealing focus back.
                closeChooserInternal(false);
            }
        }
    };

    /// Creates a switcher using default styling derived from {@code skin}.
    public BoardSwitcherView(final Skin skin, final BoardSwitchListener listener) {
        this(skin, null, null, listener);
    }

    /// Creates a switcher with explicit style, icon provider, and intent listener.
    public BoardSwitcherView(
            final Skin skin,
            final BoardSwitcherStyle style,
            final BoardSwitchIconProvider iconProvider,
            final BoardSwitchListener listener
    ) {
        if (skin == null) {
            throw new IllegalArgumentException("skin must not be null");
        }
        this.skin = skin;
        this.style = style != null ? new BoardSwitcherStyle(style) : BoardSwitcherStyle.fromSkin(skin);
        this.iconProvider = iconProvider != null ? iconProvider : BoardSwitchIconProvider.SKIN_DEFAULT;
        this.listener = listener != null ? listener : BoardSwitchListener.NONE;

        setName(NAME_ROOT);
        left();

        final float minWidth = nonNegative(this.style.minTriggerWidth);
        final float minHeight = nonNegative(this.style.minTouchTargetHeight);
        final float maxWidth = nonNegative(this.style.maxTriggerWidth);
        triggerButton = new Button(this.style.triggerButtonStyle) {
            @Override
            public float getMinWidth() {
                return Math.max(super.getMinWidth(), minWidth);
            }

            @Override
            public float getMinHeight() {
                return Math.max(super.getMinHeight(), minHeight);
            }

            @Override
            public float getPrefWidth() {
                final float pref = super.getPrefWidth();
                if (maxWidth > 0f) {
                    return Math.min(Math.max(pref, minWidth), maxWidth);
                }
                return Math.max(pref, minWidth);
            }
        };
        triggerButton.setName(NAME_TRIGGER);
        triggerButton.setProgrammaticChangeEvents(false);
        triggerButton.addListener(new ChangeListener() {
            @Override
            public void changed(final ChangeEvent event, final Actor actor) {
                event.cancel();
            }
        });
        triggerButton.addListener(new ClickListener(-1) {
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
                if (triggerButton.isDisabled()) {
                    return false;
                }
                final boolean accepted = super.touchDown(event, x, y, pointer, mouseButton);
                if (accepted) {
                    pressedGeneration = triggerGeneration;
                }
                return accepted;
            }

            @Override
            public void clicked(final InputEvent event, final float x, final float y) {
                if (pressedGeneration != triggerGeneration || triggerButton.isDisabled()) {
                    return;
                }
                pressedGeneration = -1;
                toggleChooser();
            }
        });
        triggerButton.addListener(new StandaloneTriggerKeyListener());

        popup = new BoardSwitcherPopup(skin, this.style, new BoardSwitcherPopup.Callbacks() {
            @Override
            public void onItemActivated(final String boardId) {
                handleItemActivated(boardId);
            }

            @Override
            public void onItemFocused(final String boardId) {
                state.setHighlightedBoardId(boardId);
            }

            @Override
            public void onDismissRequested(final boolean restoreFocus) {
                closeChooserInternal(restoreFocus);
            }

            @Override
            public String onMoveHighlight(final int delta) {
                return state.moveHighlight(delta);
            }

            @Override
            public String onHighlightFirst() {
                return state.highlightFirst();
            }

            @Override
            public String onHighlightLast() {
                return state.highlightLast();
            }
        });

        add(triggerButton).growX().fillX().minWidth(0f).left();
        refresh();
    }

    /// Returns the stable Scene2D actor name for a chooser item button.
    public static String itemActorName(final String boardId) {
        return NAME_ITEM_PREFIX + boardId;
    }

    /// Replaces the complete host-authoritative snapshot and rebuilds the view.
    public void setSnapshot(final BoardSwitchSnapshot snapshot) {
        state.setSnapshot(snapshot);
        refresh();
    }

    /// Replaces items and active board ID together as one atomic snapshot update.
    public void setItems(final Iterable<BoardSwitchItem> items, final String currentBoardId) {
        setSnapshot(BoardSwitchSnapshot.of(items, currentBoardId));
    }

    /// Replaces items while keeping the current active board ID.
    public void setItems(final Iterable<BoardSwitchItem> items) {
        setSnapshot(BoardSwitchSnapshot.of(items, state.getCurrentBoardId()));
    }

    /// Updates only the host-authoritative active board ID.
    public void setCurrentBoardId(final String boardId) {
        setSnapshot(BoardSwitchSnapshot.of(state.getItems(), boardId));
    }

    /// Returns the latest snapshot applied by the host.
    public BoardSwitchSnapshot getSnapshot() {
        return state.getSnapshot();
    }

    /// Returns the host-authoritative active board ID, or {@code null}.
    public String getCurrentBoardId() {
        return state.getCurrentBoardId();
    }

    /// Returns the active entry matching {@link #getCurrentBoardId()}, or {@code null}.
    public BoardSwitchItem getCurrentItem() {
        return state.getCurrentItem();
    }

    /// Disables or re-enables the switcher. Disabling closes an open chooser and cancels pending presses.
    public void setDisabled(final boolean disabled) {
        final boolean wasDisabled = state.isDisabled();
        final boolean closedChooser = state.setDisabled(disabled);
        if (wasDisabled != disabled) {
            triggerGeneration++;
        }
        triggerButton.setDisabled(disabled);
        if (closedChooser) {
            detachPopupAndListeners();
            refreshTrigger();
            listener.onChooserOpenChanged(false);
        } else {
            refreshTrigger();
        }
    }

    /// Returns {@code true} when the switcher is disabled.
    public boolean isDisabled() {
        return state.isDisabled();
    }

    /// Replaces the icon provider and rebuilds visible icons.
    public void setIconProvider(final BoardSwitchIconProvider iconProvider) {
        this.iconProvider = iconProvider != null ? iconProvider : BoardSwitchIconProvider.SKIN_DEFAULT;
        refresh();
    }

    /// Sets an explicit host container for the floating chooser overlay.
    ///
    /// Pass {@code null} to use the nearest modal {@link Window} ancestor or the {@link Stage} root.
    public void setOverlayParent(final Group overlayParent) {
        this.customOverlayParent = overlayParent;
        if (state.isChooserOpen()) {
            final Group resolved = resolveOverlayParent();
            if (resolved != null) {
                popup.attachTo(resolved);
                repositionChooser();
            }
        }
    }

    /// Opens the chooser overlay if enabled and attached to a {@link Stage}.
    public boolean openChooser() {
        final Stage stage = getStage();
        if (stage == null || state.isDisabled() || state.isChooserOpen()) {
            return false;
        }
        final Group overlayParent = resolveOverlayParent();
        if (overlayParent == null) {
            return false;
        }
        if (!state.openChooser()) {
            return false;
        }
        activeStage = stage;
        popup.rebuildItems(state.getSnapshot(), iconProvider);
        popup.attachTo(overlayParent);
        attachStageListeners(stage);
        refreshTrigger();
        repositionChooser();
        popup.focusItem(stage, state.getHighlightedBoardId());
        listener.onChooserOpenChanged(true);
        return true;
    }

    /// Closes the chooser overlay if open and restores keyboard focus to the trigger.
    public boolean closeChooser() {
        return closeChooserInternal(true);
    }

    /// Toggles the chooser open or closed.
    public boolean toggleChooser() {
        if (state.isChooserOpen()) {
            return closeChooserInternal(true);
        }
        return openChooser();
    }

    /// Returns {@code true} while the chooser overlay is open.
    public boolean isChooserOpen() {
        return state.isChooserOpen();
    }

    /// Returns {@code true} when the latest chooser layout used compact full-width mode.
    public boolean isCompactChooserLayout() {
        return popup.isCompactLayout();
    }

    /// Recomputes chooser position and dimensions against the current stage/overlay bounds.
    public void repositionChooser() {
        if (!state.isChooserOpen() || repositioning) {
            return;
        }
        final Group overlayParent = resolveOverlayParent();
        if (overlayParent == null) {
            return;
        }
        repositioning = true;
        try {
            validate();
            popup.positionRelativeTo(triggerButton, overlayParent);
            recordLayoutSnapshot();
        } finally {
            repositioning = false;
        }
    }

    /// Returns the accessible trigger button actor.
    public Button getTriggerButton() {
        return triggerButton;
    }

    /// Returns the floating chooser container table.
    public Table getChooserTable() {
        return popup.getChooserTable();
    }

    /// Returns the button actor for the given board ID while the chooser is open, or {@code null}.
    public Button getItemButton(final String boardId) {
        return popup.getItemButton(boardId);
    }

    /// Returns a readable, non-color description of the trigger for accessibility and inspection.
    public String getAccessibleTriggerDescription() {
        final BoardSwitchItem current = state.getCurrentItem();
        final String name = current != null ? current.getName() : nonNull(style.emptySelectionText);
        final String openState = state.isChooserOpen() ? "expanded" : "collapsed";
        return "Board: " + name + " (" + openState + ")";
    }

    /// Returns a readable, non-color description of an item entry, or {@code null} if absent.
    public String getAccessibleItemDescription(final String boardId) {
        final BoardSwitchItem item = state.getSnapshot().findById(boardId);
        if (item == null) {
            return null;
        }
        if (!item.isConfigured()) {
            final String action = item.getActionLabel() != null
                    ? item.getActionLabel()
                    : nonNull(style.unconfiguredActionText);
            return action.isEmpty() ? item.getName() : item.getName() + " (" + action + ")";
        }
        if (item.getId().equals(state.getCurrentBoardId())) {
            final String marker = nonNull(style.currentMarkerText);
            return marker.isEmpty() ? item.getName() : item.getName() + " (" + marker + ")";
        }
        return item.getName();
    }

    @Override
    public Actor asActor() {
        return this;
    }

    @Override
    public Skin getSkin() {
        return skin;
    }

    /// Rebuilds the trigger and, if open, the chooser list from the latest state.
    @Override
    public void refresh() {
        triggerButton.setDisabled(state.isDisabled());
        refreshTrigger();
        if (state.isChooserOpen()) {
            final Stage stage = getStage();
            popup.rebuildItems(state.getSnapshot(), iconProvider);
            repositionChooser();
            popup.focusItem(stage, state.getHighlightedBoardId());
        }
        invalidateHierarchy();
    }

    /// Closes the chooser, removes Stage listeners, and detaches overlay actors.
    @Override
    public void dispose() {
        final boolean wasOpen = state.closeChooser();
        detachPopupAndListeners();
        if (wasOpen) {
            listener.onChooserOpenChanged(false);
        }
    }

    @Override
    protected void setStage(final Stage stage) {
        if (state.isChooserOpen() && stage != activeStage) {
            closeChooserInternal(false);
        }
        super.setStage(stage);
    }

    @Override
    public void act(final float delta) {
        super.act(delta);
        if (state.isChooserOpen() && layoutChanged()) {
            repositionChooser();
        }
    }

    @Override
    public void layout() {
        super.layout();
        if (state.isChooserOpen() && layoutChanged()) {
            repositionChooser();
        }
    }

    private void handleItemActivated(final String boardId) {
        final BoardSwitchActivation activation = state.activateItem(boardId);
        if (!activation.shouldCloseChooser()) {
            return;
        }
        // Close, clean listeners, and restore focus before invoking host callbacks so
        // re-entrant snapshot updates or dialogs observe a clean closed switcher.
        detachPopupAndListeners();
        refreshTrigger();
        restoreFocusToTrigger();
        listener.onChooserOpenChanged(false);

        if (activation.getKind() == BoardSwitchActivation.Kind.SELECT_BOARD) {
            listener.onBoardSelected(activation.getBoardId());
        } else if (activation.getKind() == BoardSwitchActivation.Kind.UNCONFIGURED_ACTION) {
            listener.onUnconfiguredAction(activation.getBoardId());
        }
    }

    private boolean closeChooserInternal(final boolean restoreFocus) {
        if (!state.closeChooser()) {
            return false;
        }
        detachPopupAndListeners();
        refreshTrigger();
        if (restoreFocus) {
            restoreFocusToTrigger();
        }
        listener.onChooserOpenChanged(false);
        return true;
    }

    private void refreshTrigger() {
        triggerButton.clearChildren();
        triggerButton.left();
        triggerButton.pad(
                nonNegative(style.triggerPadVertical),
                nonNegative(style.triggerPadHorizontal),
                nonNegative(style.triggerPadVertical),
                nonNegative(style.triggerPadHorizontal)
        );

        final BoardSwitchItem current = state.getCurrentItem();
        final Actor icon = BoardSwitcherIconSlot.create(
                current,
                skin,
                style,
                iconProvider,
                NAME_TRIGGER_ICON
        );
        final float iconSize = nonNegative(style.triggerIconSize);
        triggerButton.add(icon)
                .size(iconSize)
                .center()
                .padRight(nonNegative(style.iconTextGap));

        final String displayName = current != null
                ? current.getName()
                : nonNull(style.emptySelectionText);
        final Label nameLabel = new Label(displayName, style.triggerLabelStyle);
        nameLabel.setName(NAME_TRIGGER_NAME);
        nameLabel.setAlignment(Align.left);
        nameLabel.setEllipsis(true);
        nameLabel.setTouchable(Touchable.disabled);
        triggerButton.add(nameLabel).growX().fillX().minWidth(0f).left();

        final Actor indicator = createTriggerIndicator();
        triggerButton.add(indicator).right().padLeft(nonNegative(style.iconTextGap));
        triggerButton.invalidateHierarchy();

        updateTriggerTooltip(displayName);
    }

    private Actor createTriggerIndicator() {
        final boolean open = state.isChooserOpen();
        final Drawable drawable = open ? style.chevronOpenIcon : style.chevronClosedIcon;
        final Actor indicator;
        if (drawable != null) {
            indicator = new Image(drawable, Scaling.fit);
        } else {
            final String text = open
                    ? nonNull(style.chevronOpenText)
                    : nonNull(style.chevronClosedText);
            final Label.LabelStyle labelStyle = style.badgeLabelStyle != null
                    ? style.badgeLabelStyle
                    : style.triggerLabelStyle;
            final Label label = new Label(text, labelStyle);
            label.setAlignment(Align.center);
            label.setWrap(false);
            indicator = label;
        }
        indicator.setName(NAME_TRIGGER_INDICATOR);
        indicator.setTouchable(Touchable.disabled);
        return indicator;
    }

    private void updateTriggerTooltip(final String text) {
        if (triggerTooltip != null) {
            triggerButton.removeListener(triggerTooltip);
            triggerTooltip = null;
        }
        if (text == null || text.trim().isEmpty()) {
            return;
        }
        final TextTooltip.TextTooltipStyle tooltipStyle = style.tooltipStyle != null
                ? style.tooltipStyle
                : skin.optional("tooltip-default", TextTooltip.TextTooltipStyle.class);
        if (tooltipStyle == null) {
            return;
        }
        triggerTooltip = new SizingTextTooltip(text, TooltipManager.getInstance(), tooltipStyle);
        triggerButton.addListener(triggerTooltip);
    }

    private Group resolveOverlayParent() {
        final Stage stage = getStage();
        if (stage == null) {
            return null;
        }
        if (customOverlayParent != null && customOverlayParent.getStage() == stage) {
            return customOverlayParent;
        }
        for (Group parent = getParent(); parent != null; parent = parent.getParent()) {
            if (parent instanceof Window && ((Window) parent).isModal()) {
                return parent;
            }
        }
        return stage.getRoot();
    }

    private void attachStageListeners(final Stage stage) {
        if (stageListenersAttached) {
            return;
        }
        stage.getRoot().addCaptureListener(stageKeyListener);
        stage.getRoot().addCaptureListener(stageFocusListener);
        stageListenersAttached = true;
    }

    private void detachPopupAndListeners() {
        if (stageListenersAttached && activeStage != null) {
            activeStage.getRoot().removeCaptureListener(stageKeyListener);
            activeStage.getRoot().removeCaptureListener(stageFocusListener);
        }
        stageListenersAttached = false;
        activeStage = null;
        popup.detach();
        clearLayoutSnapshot();
    }

    private void restoreFocusToTrigger() {
        final Stage stage = getStage();
        if (stage != null && triggerButton.getStage() == stage) {
            stage.setKeyboardFocus(triggerButton);
        }
    }

    private boolean isTriggerOrDescendant(final Actor actor) {
        return actor == triggerButton || actor.isDescendantOf(triggerButton);
    }

    private boolean layoutChanged() {
        final Stage stage = getStage();
        if (stage == null) {
            return false;
        }
        tmpTriggerOrigin.set(0f, 0f);
        triggerButton.localToStageCoordinates(tmpTriggerOrigin);
        return stage.getWidth() != lastStageWidth
                || stage.getHeight() != lastStageHeight
                || tmpTriggerOrigin.x != lastTriggerStageX
                || tmpTriggerOrigin.y != lastTriggerStageY
                || triggerButton.getWidth() != lastTriggerWidth
                || triggerButton.getHeight() != lastTriggerHeight;
    }

    private void recordLayoutSnapshot() {
        final Stage stage = getStage();
        if (stage == null) {
            clearLayoutSnapshot();
            return;
        }
        tmpTriggerOrigin.set(0f, 0f);
        triggerButton.localToStageCoordinates(tmpTriggerOrigin);
        lastStageWidth = stage.getWidth();
        lastStageHeight = stage.getHeight();
        lastTriggerStageX = tmpTriggerOrigin.x;
        lastTriggerStageY = tmpTriggerOrigin.y;
        lastTriggerWidth = triggerButton.getWidth();
        lastTriggerHeight = triggerButton.getHeight();
    }

    private void clearLayoutSnapshot() {
        lastStageWidth = -1f;
        lastStageHeight = -1f;
        lastTriggerStageX = Float.NaN;
        lastTriggerStageY = Float.NaN;
        lastTriggerWidth = -1f;
        lastTriggerHeight = -1f;
    }

    private static float nonNegative(final float value) {
        return Math.max(0f, value);
    }

    private static String nonNull(final String value) {
        return value == null ? "" : value;
    }

    /// Standalone keyboard activation fallback for the trigger button when no focus scope is installed.
    private final class StandaloneTriggerKeyListener extends InputListener {

        private final IntSet heldKeys = new IntSet(3);
        private int armedKey = -1;
        private int armedGeneration = -1;

        private StandaloneTriggerKeyListener() {
            triggerButton.addListener(new FocusListener() {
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
            if (triggerButton.isDisabled()) {
                return false;
            }
            if ((keycode == Keys.DOWN || keycode == Keys.UP) && !state.isChooserOpen()) {
                openChooser();
                event.stop();
                return true;
            }
            if (!BoardSwitcherPopup.isActivationKey(keycode)) {
                return false;
            }
            final boolean fresh = heldKeys.add(keycode);
            if (fresh && armedKey == -1) {
                armedKey = keycode;
                armedGeneration = triggerGeneration;
            }
            event.stop();
            return true;
        }

        @Override
        public boolean keyUp(final InputEvent event, final int keycode) {
            if (!BoardSwitcherPopup.isActivationKey(keycode)) {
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
                    && expectedGeneration == triggerGeneration
                    && !triggerButton.isDisabled()
                    && stage != null
                    && stage.getKeyboardFocus() == triggerButton) {
                toggleChooser();
            }
            event.stop();
            return true;
        }
    }
}
