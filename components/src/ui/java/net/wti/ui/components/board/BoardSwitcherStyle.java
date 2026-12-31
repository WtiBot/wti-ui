package net.wti.ui.components.board;

import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Skin;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextTooltip;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/// Skin-owned visual and responsive layout policy for {@link BoardSwitcherView}.
///
/// Values are expressed in Scene2D logical units. No textures, colors, or fonts
/// are allocated by the switcher component itself.
public class BoardSwitcherStyle {

    public Button.ButtonStyle triggerButtonStyle;
    public Button.ButtonStyle itemButtonStyle;
    public Button.ButtonStyle currentItemButtonStyle;
    public Button.ButtonStyle unconfiguredItemButtonStyle;

    public Label.LabelStyle triggerLabelStyle;
    public Label.LabelStyle itemLabelStyle;
    public Label.LabelStyle subtitleLabelStyle;
    public Label.LabelStyle badgeLabelStyle;
    public Label.LabelStyle iconBadgeLabelStyle;

    public Drawable chooserBackground;
    public Drawable defaultIcon;
    public Drawable chevronClosedIcon;
    public Drawable chevronOpenIcon;

    public ScrollPane.ScrollPaneStyle scrollPaneStyle;
    public TextTooltip.TextTooltipStyle tooltipStyle;

    public String emptySelectionText = "Select board";
    public String emptyListText = "No boards available";
    public String currentMarkerText = "Current";
    public String unconfiguredActionText = "Set up";
    public String chevronClosedText = "v";
    public String chevronOpenText = "^";

    public float minTouchTargetHeight = 48f;
    public float minTriggerWidth = 48f;
    public float maxTriggerWidth = 280f;
    public float triggerIconSize = 20f;
    public float itemIconSize = 22f;
    public float triggerPadHorizontal = 10f;
    public float triggerPadVertical = 6f;
    public float itemPadHorizontal = 12f;
    public float itemPadVertical = 8f;
    public float iconTextGap = 8f;
    public float textBadgeGap = 10f;
    public float chooserPadding = 6f;
    public float itemSpacing = 4f;
    public float popupGap = 4f;
    public float viewportMargin = 8f;
    public float compactBreakpointWidth = 480f;
    public float minChooserWidth = 220f;
    public float maxChooserWidth = 360f;
    public float maxChooserHeight = 320f;

    /// Creates an empty style with default text and responsive spacing values.
    public BoardSwitcherStyle() {
    }

    /// Creates a defensive copy so callers can customize spacing without mutating shared styles.
    public BoardSwitcherStyle(final BoardSwitcherStyle other) {
        if (other == null) {
            throw new IllegalArgumentException("other must not be null");
        }
        this.triggerButtonStyle = copyButtonStyle(other.triggerButtonStyle);
        this.itemButtonStyle = copyButtonStyle(other.itemButtonStyle);
        this.currentItemButtonStyle = copyButtonStyle(other.currentItemButtonStyle);
        this.unconfiguredItemButtonStyle = copyButtonStyle(other.unconfiguredItemButtonStyle);

        this.triggerLabelStyle = other.triggerLabelStyle;
        this.itemLabelStyle = other.itemLabelStyle;
        this.subtitleLabelStyle = other.subtitleLabelStyle;
        this.badgeLabelStyle = other.badgeLabelStyle;
        this.iconBadgeLabelStyle = other.iconBadgeLabelStyle;

        this.chooserBackground = other.chooserBackground;
        this.defaultIcon = other.defaultIcon;
        this.chevronClosedIcon = other.chevronClosedIcon;
        this.chevronOpenIcon = other.chevronOpenIcon;

        this.scrollPaneStyle = other.scrollPaneStyle;
        this.tooltipStyle = other.tooltipStyle;

        this.emptySelectionText = other.emptySelectionText;
        this.emptyListText = other.emptyListText;
        this.currentMarkerText = other.currentMarkerText;
        this.unconfiguredActionText = other.unconfiguredActionText;
        this.chevronClosedText = other.chevronClosedText;
        this.chevronOpenText = other.chevronOpenText;

        this.minTouchTargetHeight = other.minTouchTargetHeight;
        this.minTriggerWidth = other.minTriggerWidth;
        this.maxTriggerWidth = other.maxTriggerWidth;
        this.triggerIconSize = other.triggerIconSize;
        this.itemIconSize = other.itemIconSize;
        this.triggerPadHorizontal = other.triggerPadHorizontal;
        this.triggerPadVertical = other.triggerPadVertical;
        this.itemPadHorizontal = other.itemPadHorizontal;
        this.itemPadVertical = other.itemPadVertical;
        this.iconTextGap = other.iconTextGap;
        this.textBadgeGap = other.textBadgeGap;
        this.chooserPadding = other.chooserPadding;
        this.itemSpacing = other.itemSpacing;
        this.popupGap = other.popupGap;
        this.viewportMargin = other.viewportMargin;
        this.compactBreakpointWidth = other.compactBreakpointWidth;
        this.minChooserWidth = other.minChooserWidth;
        this.maxChooserWidth = other.maxChooserWidth;
        this.maxChooserHeight = other.maxChooserHeight;
    }

    /// Derives a safe default style from the supplied {@link Skin} without mutating shared entries.
    public static BoardSwitcherStyle fromSkin(final Skin skin) {
        if (skin == null) {
            throw new IllegalArgumentException("skin must not be null");
        }
        final BoardSwitcherStyle style = new BoardSwitcherStyle();
        final Label.LabelStyle baseLabel = skin.get(Label.LabelStyle.class);
        final Button.ButtonStyle baseButton = resolveBaseButtonStyle(skin);

        // Copy into exact Button.ButtonStyle instances so keyboard focus scopes preserve them cleanly.
        style.triggerButtonStyle = new Button.ButtonStyle(baseButton);
        style.itemButtonStyle = new Button.ButtonStyle(baseButton);
        style.currentItemButtonStyle = new Button.ButtonStyle(baseButton);
        style.unconfiguredItemButtonStyle = new Button.ButtonStyle(baseButton);

        style.triggerLabelStyle = baseLabel;
        style.itemLabelStyle = baseLabel;
        style.subtitleLabelStyle = baseLabel;
        style.badgeLabelStyle = baseLabel;
        style.iconBadgeLabelStyle = baseLabel;

        final Window.WindowStyle windowStyle = skin.optional("default", Window.WindowStyle.class);
        if (windowStyle != null && windowStyle.background != null) {
            style.chooserBackground = windowStyle.background;
        } else {
            style.chooserBackground = baseButton.up;
        }

        final ScrollPane.ScrollPaneStyle scrollStyle =
                skin.optional("default", ScrollPane.ScrollPaneStyle.class);
        style.scrollPaneStyle = scrollStyle != null
                ? scrollStyle
                : new ScrollPane.ScrollPaneStyle();

        style.tooltipStyle = skin.optional("tooltip-default", TextTooltip.TextTooltipStyle.class);
        return style;
    }

    /// Resolves a base button style from {@link Skin}, falling back cleanly when absent.
    private static Button.ButtonStyle resolveBaseButtonStyle(final Skin skin) {
        final Button.ButtonStyle direct = skin.optional("default", Button.ButtonStyle.class);
        if (direct != null) {
            return direct;
        }
        final TextButton.TextButtonStyle textButton =
                skin.optional("default", TextButton.TextButtonStyle.class);
        if (textButton != null) {
            return new Button.ButtonStyle(textButton);
        }
        return new Button.ButtonStyle();
    }

    private static Button.ButtonStyle copyButtonStyle(final Button.ButtonStyle source) {
        if (source == null) {
            return null;
        }
        return new Button.ButtonStyle(source);
    }
}
