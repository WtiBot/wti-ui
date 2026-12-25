package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle;
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme;

/// Lightweight visual style adapter for the live structured editor surface.
///
/// Reuses drawables and fonts already owned by {@link WtiDemoShellTheme} so no extra
/// GPU textures are allocated.
public final class WtiLiveEditorTheme {

    private final BitmapFont bodyFont;
    private final BitmapFont chromeFont;
    private final LabelStyle uiStyle;
    private final LabelStyle mutedStyle;
    private final LabelStyle statusStyle;
    private final LabelStyle warningStyle;
    private final TextButtonStyle buttonStyle;
    private final TextButtonStyle activeChipStyle;
    private final TextButtonStyle inactiveChipStyle;
    private final TextFieldStyle fieldStyle;
    private final ScrollPaneStyle scrollPaneStyle;

    private final Drawable paperBg;
    private final Drawable sectionBodyBg;
    private final Drawable sectionHeaderBg;
    private final Drawable borderFocused;
    private final Drawable borderJustExited;
    private final Drawable borderMalformed;
    private final Drawable closeRule;
    private final Drawable popupBg;
    private final Drawable popupRowSelectedBg;
    private final Drawable caretDrawable;
    private final Drawable selectionDrawable;
    private final Drawable chipBg;
    private final Color textInk;
    private final Color linkInk;
    private final Color externalLinkInk;
    private final Color placeholderInk;

    public WtiLiveEditorTheme(WtiDemoShellTheme shellTheme) {
        this.bodyFont = shellTheme.getSource().font;
        this.chromeFont = shellTheme.getUi().font;
        this.scrollPaneStyle = shellTheme.getScrollPane();
        this.buttonStyle = shellTheme.getButton();
        this.fieldStyle = shellTheme.getEditorField();
        this.paperBg = shellTheme.getPaper();

        final TextureRegionDrawable base = findBaseWhite(shellTheme);
        this.sectionBodyBg = tintOrFallback(base, new Color(0.93f, 0.94f, 0.96f, 1f), shellTheme.getPaper());
        this.sectionHeaderBg = tintOrFallback(base, new Color(0.86f, 0.89f, 0.94f, 1f), shellTheme.getBar());
        this.borderFocused = tintOrFallback(base, new Color(0.18f, 0.45f, 0.82f, 1f), shellTheme.getDivider());
        this.borderJustExited = tintOrFallback(base, new Color(0.68f, 0.56f, 0.16f, 1f), shellTheme.getDivider());
        this.borderMalformed = tintOrFallback(base, new Color(0.76f, 0.24f, 0.24f, 1f), shellTheme.getDivider());
        this.closeRule = tintOrFallback(base, new Color(0.58f, 0.63f, 0.72f, 1f), shellTheme.getDivider());
        this.popupBg = tintOrFallback(base, new Color(0.12f, 0.15f, 0.20f, 0.98f), shellTheme.getBar());
        this.popupRowSelectedBg = tintOrFallback(base, new Color(0.20f, 0.42f, 0.72f, 1f), shellTheme.getDivider());
        this.caretDrawable = tintOrFallback(base, new Color(0.10f, 0.28f, 0.62f, 1f), shellTheme.getDivider());
        this.selectionDrawable = tintOrFallback(base, new Color(0.25f, 0.52f, 0.88f, 0.30f), shellTheme.getDivider());
        this.chipBg = tintOrFallback(base, new Color(0.82f, 0.88f, 0.96f, 1f), shellTheme.getBar());

        this.textInk = new Color(0.10f, 0.12f, 0.16f, 1f);
        this.linkInk = new Color(0.10f, 0.36f, 0.72f, 1f);
        this.externalLinkInk = new Color(0.08f, 0.48f, 0.36f, 1f);
        this.placeholderInk = new Color(0.45f, 0.50f, 0.58f, 1f);

        this.uiStyle = new LabelStyle(chromeFont, new Color(0.90f, 0.93f, 0.98f, 1f));
        this.mutedStyle = new LabelStyle(chromeFont, new Color(0.65f, 0.71f, 0.80f, 1f));
        this.statusStyle = shellTheme.getStatus();
        this.warningStyle = shellTheme.getWarning();

        this.activeChipStyle = new TextButtonStyle(shellTheme.getButton());
        this.activeChipStyle.font = chromeFont;
        this.activeChipStyle.fontColor = new Color(0.96f, 0.98f, 1.00f, 1f);
        this.activeChipStyle.up = tintOrFallback(base, new Color(0.18f, 0.45f, 0.82f, 1f), shellTheme.getButton().up);
        this.activeChipStyle.over = this.activeChipStyle.up;
        this.activeChipStyle.down = this.activeChipStyle.up;

        this.inactiveChipStyle = new TextButtonStyle(shellTheme.getButton());
        this.inactiveChipStyle.font = chromeFont;
        this.inactiveChipStyle.fontColor = new Color(0.20f, 0.25f, 0.33f, 1f);
        this.inactiveChipStyle.up = tintOrFallback(base, new Color(0.91f, 0.93f, 0.97f, 1f), shellTheme.getButton().up);
        this.inactiveChipStyle.over = tintOrFallback(base, new Color(0.84f, 0.89f, 0.96f, 1f), shellTheme.getButton().over);
        this.inactiveChipStyle.down = this.inactiveChipStyle.over;
    }

    private static TextureRegionDrawable findBaseWhite(WtiDemoShellTheme shellTheme) {
        if (shellTheme.getPaper() instanceof TextureRegionDrawable) {
            return (TextureRegionDrawable) shellTheme.getPaper();
        }
        if (shellTheme.getDivider() instanceof TextureRegionDrawable) {
            return (TextureRegionDrawable) shellTheme.getDivider();
        }
        return null;
    }

    private static Drawable tintOrFallback(TextureRegionDrawable base, Color color, Drawable fallback) {
        if (base != null) {
            return base.tint(color);
        }
        return fallback;
    }

    public BitmapFont getBodyFont() {
        return bodyFont;
    }

    public BitmapFont getChromeFont() {
        return chromeFont;
    }

    public LabelStyle getUiStyle() {
        return uiStyle;
    }

    public LabelStyle getMutedStyle() {
        return mutedStyle;
    }

    public LabelStyle getStatusStyle() {
        return statusStyle;
    }

    public LabelStyle getWarningStyle() {
        return warningStyle;
    }

    public TextButtonStyle getButtonStyle() {
        return buttonStyle;
    }

    public TextButtonStyle getActiveChipStyle() {
        return activeChipStyle;
    }

    public TextButtonStyle getInactiveChipStyle() {
        return inactiveChipStyle;
    }

    public TextFieldStyle getFieldStyle() {
        return fieldStyle;
    }

    public ScrollPaneStyle getScrollPaneStyle() {
        return scrollPaneStyle;
    }

    public Drawable getPaperBg() {
        return paperBg;
    }

    public Drawable getSectionBodyBg() {
        return sectionBodyBg;
    }

    public Drawable getSectionHeaderBg() {
        return sectionHeaderBg;
    }

    public Drawable getBorderFocused() {
        return borderFocused;
    }

    public Drawable getBorderJustExited() {
        return borderJustExited;
    }

    public Drawable getBorderMalformed() {
        return borderMalformed;
    }

    public Drawable getCloseRule() {
        return closeRule;
    }

    public Drawable getPopupBg() {
        return popupBg;
    }

    public Drawable getPopupRowSelectedBg() {
        return popupRowSelectedBg;
    }

    public Drawable getCaretDrawable() {
        return caretDrawable;
    }

    public Drawable getSelectionDrawable() {
        return selectionDrawable;
    }

    public Drawable getChipBg() {
        return chipBg;
    }

    public Color getTextInk() {
        return textInk;
    }

    public Color getLinkInk() {
        return linkInk;
    }

    public Color getExternalLinkInk() {
        return externalLinkInk;
    }

    public Color getPlaceholderInk() {
        return placeholderInk;
    }

    public LabelStyle makeDarkLabelStyle(Color color) {
        return new LabelStyle(chromeFont, color);
    }
}
