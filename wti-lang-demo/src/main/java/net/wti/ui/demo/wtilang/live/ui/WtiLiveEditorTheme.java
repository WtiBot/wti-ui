package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton.TextButtonStyle;
import com.badlogic.gdx.scenes.scene2d.ui.TextField.TextFieldStyle;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import net.wti.ui.demo.wtilang.shell.WtiDemoShellTheme;

/// Visual style adapter for the live structured editor surface.
///
/// Properly tints BOTH {@link TextureRegionDrawable} AND {@link SpriteDrawable} (which
/// LibGDX returns from {@code TextureRegionDrawable.tint(Color)} in {@link WtiDemoShellTheme})
/// so light-paper surfaces, section headers, radio chips, status bars, and syntax pills
/// always render with paired high-contrast ink — zero extra GPU textures allocated.
public final class WtiLiveEditorTheme {

    private final boolean dark;
    private final BitmapFont bodyFont;
    private final BitmapFont chromeFont;
    private final LabelStyle uiStyle;
    private final LabelStyle mutedStyle;
    private final LabelStyle darkStatusStyle;
    private final LabelStyle darkMutedStyle;
    private final LabelStyle darkWarningStyle;
    private final LabelStyle savedBadgeStyle;
    private final LabelStyle unsavedBadgeStyle;
    private final LabelStyle readOnlyBadgeStyle;
    private final TextButtonStyle buttonStyle;
    private final TextButtonStyle lightToolbarButtonStyle;
    private final TextButtonStyle breadcrumbButtonStyle;
    private final TextButtonStyle activeChipStyle;
    private final TextButtonStyle inactiveChipStyle;
    private final TextButtonStyle closeChipStyle;
    private final TextFieldStyle fieldStyle;
    private final ScrollPaneStyle scrollPaneStyle;

    private final Drawable paperBg;
    private final Drawable toolbarBg;
    private final Drawable breadcrumbBg;
    private final Drawable contextMenuBg;
    private final Drawable contextMenuHoverBg;
    private final Drawable contextMenuDivider;
    private final Drawable sectionBodyBg;
    private final Drawable sectionHeaderBg;
    private final Drawable focusedCardHeaderBg;
    private final Drawable borderFocused;
    private final Drawable borderJustExited;
    private final Drawable borderMalformed;
    private final Drawable closeRule;
    private final Drawable popupBg;
    private final Drawable popupRowSelectedBg;
    private final Drawable caretDrawable;
    private final Drawable selectionDrawable;
    private final Drawable chipBg;
    private final Drawable codePillBg;
    private final Drawable citationQuoteBg;
    private final Drawable linkUnderlineDrawable;
    private final Drawable diagnosticUnderlineDrawable;
    private final Drawable pinIssueUnderlineDrawable;
    private final Drawable caretBeaconDrawable;

    private final Color textInk;
    private final Color linkInk;
    private final Color externalLinkInk;
    private final Color codeInk;
    private final Color referenceInk;
    private final Color citationQuoteInk;
    private final Color headingInk;
    private final Color formatMarkInk;
    private final Color placeholderInk;

    private final TextButtonStyle citationWordActiveStyle;
    private final TextButtonStyle citationWordMutedStyle;

    public WtiLiveEditorTheme(WtiDemoShellTheme shellTheme) {
        this.dark = shellTheme.isDark();
        this.bodyFont = shellTheme.getSource().font;
        this.chromeFont = shellTheme.getUi().font;
        this.scrollPaneStyle = shellTheme.getScrollPane();
        this.buttonStyle = shellTheme.getButton();
        this.fieldStyle = shellTheme.getEditorField();
        this.paperBg = shellTheme.getPaper();

        final Drawable base = findTintableBase(shellTheme);

        // Paired surface variants use the same geometry and existing texture.
        this.toolbarBg = tintOrFallback(base, color(0x222E40FF, 0.92f, 0.93f, 0.95f, 1f), shellTheme.getPaper());
        this.breadcrumbBg = tintOrFallback(base, color(0x263349FF, 0.90f, 0.92f, 0.96f, 1f), shellTheme.getPaper());
        this.contextMenuBg = tintOrFallback(base, color(0x202A3BFF, 0.99f, 0.99f, 1.00f, 0.99f), shellTheme.getPaper());
        this.contextMenuHoverBg = tintOrFallback(base, color(0x304662FF, 0.84f, 0.90f, 0.98f, 1f), shellTheme.getPaper());
        this.contextMenuDivider = tintOrFallback(base, color(0x566C86FF, 0.82f, 0.85f, 0.90f, 1f), shellTheme.getDivider());
        this.sectionBodyBg = tintOrFallback(base, color(0x1D293BFF, 0.95f, 0.96f, 0.98f, 1f), shellTheme.getPaper());
        this.sectionHeaderBg = tintOrFallback(base, color(0x293A52FF, 0.87f, 0.90f, 0.95f, 1f), shellTheme.getPaper());
        this.focusedCardHeaderBg = tintOrFallback(base, color(0x2C4564FF, 0.80f, 0.87f, 0.97f, 1f), shellTheme.getPaper());
        this.borderFocused = tintOrFallback(base, color(0x70ADFFFF, 0.16f, 0.44f, 0.84f, 1f), shellTheme.getDivider());
        this.borderJustExited = tintOrFallback(base, color(0xE4BD62FF, 0.76f, 0.58f, 0.12f, 1f), shellTheme.getDivider());
        this.borderMalformed = tintOrFallback(base, color(0xFD858BFF, 0.78f, 0.24f, 0.24f, 1f), shellTheme.getDivider());
        this.closeRule = tintOrFallback(base, color(0x778DA8FF, 0.64f, 0.69f, 0.77f, 1f), shellTheme.getDivider());
        this.popupBg = tintOrFallback(base, color(0x202A3BF9, 0.12f, 0.15f, 0.21f, 0.98f), shellTheme.getBar());
        this.popupRowSelectedBg = tintOrFallback(base, color(0x32547AFF, 0.20f, 0.44f, 0.76f, 1f), shellTheme.getDivider());
        this.caretDrawable = tintOrFallback(base, color(0xB6D9FFFF, 0.10f, 0.30f, 0.68f, 1f), shellTheme.getDivider());
        this.selectionDrawable = tintOrFallback(base, color(0x609FE675, 0.22f, 0.50f, 0.88f, 0.28f), shellTheme.getDivider());
        this.chipBg = tintOrFallback(base, color(0x223D5CFF, 0.84f, 0.89f, 0.96f, 1f), shellTheme.getPaper());
        this.codePillBg = tintOrFallback(base, color(0x33414FFF, 0.88f, 0.90f, 0.93f, 1f), shellTheme.getPaper());
        this.citationQuoteBg = tintOrFallback(base, color(0x392D4EFF, 0.92f, 0.90f, 0.98f, 1f), shellTheme.getPaper());
        this.linkUnderlineDrawable = tintOrFallback(base, color(0x91C3FFF2, 0.14f, 0.40f, 0.78f, 0.80f), shellTheme.getDivider());
        this.diagnosticUnderlineDrawable = tintOrFallback(base, color(0xFF8389E6, 0.82f, 0.20f, 0.20f, 0.90f), shellTheme.getDivider());
        this.pinIssueUnderlineDrawable = tintOrFallback(base, color(0xFFCE7EEC, 0.84f, 0.48f, 0.08f, 0.92f), shellTheme.getDivider());
        this.caretBeaconDrawable = tintOrFallback(base, color(0x83BBFF58, 0.22f, 0.56f, 0.96f, 0.28f), shellTheme.getDivider());

        this.textInk = color(0xE1E9F5FF, 0.11f, 0.13f, 0.18f, 1f);
        this.linkInk = color(0x9ACBFFFF, 0.09f, 0.35f, 0.72f, 1f);
        this.externalLinkInk = color(0x8BDEC1FF, 0.07f, 0.47f, 0.34f, 1f);
        this.codeInk = color(0xFFD7ABFF, 0.22f, 0.24f, 0.30f, 1f);
        this.referenceInk = color(0xD4B8FFFF, 0.36f, 0.24f, 0.64f, 1f);
        this.citationQuoteInk = color(0xF0DAFFFF, 0.24f, 0.17f, 0.44f, 1f);
        this.headingInk = color(0xF5F8FFFF, 0.08f, 0.20f, 0.42f, 1f);
        this.formatMarkInk = color(0x9BB1CAFF, 0.50f, 0.55f, 0.63f, 1f);
        this.placeholderInk = color(0x9DB1CAFF, 0.46f, 0.51f, 0.59f, 1f);

        this.citationWordActiveStyle = new TextButtonStyle();
        this.citationWordActiveStyle.font = chromeFont;
        this.citationWordActiveStyle.fontColor = new Color(0.99f, 0.99f, 1.00f, 1f);
        this.citationWordActiveStyle.up = tintOrFallback(base, new Color(0.33f, 0.26f, 0.74f, 1f), shellTheme.getDivider());
        this.citationWordActiveStyle.over = tintOrFallback(base, new Color(0.40f, 0.32f, 0.84f, 1f), shellTheme.getDivider());
        this.citationWordActiveStyle.down = this.citationWordActiveStyle.over;

        this.citationWordMutedStyle = new TextButtonStyle();
        this.citationWordMutedStyle.font = chromeFont;
        this.citationWordMutedStyle.fontColor = new Color(0.72f, 0.76f, 0.84f, 1f);
        this.citationWordMutedStyle.up = tintOrFallback(base, new Color(0.18f, 0.22f, 0.30f, 1f), shellTheme.getBar());
        this.citationWordMutedStyle.over = tintOrFallback(base, new Color(0.26f, 0.31f, 0.42f, 1f), shellTheme.getDivider());
        this.citationWordMutedStyle.down = this.citationWordMutedStyle.over;

        // Light ink for dark popover rows.
        this.uiStyle = new LabelStyle(chromeFont, new Color(0.92f, 0.95f, 0.99f, 1f));
        this.mutedStyle = new LabelStyle(chromeFont, color(0xD2DDEDFF, 0.68f, 0.74f, 0.83f, 1f));

        // Chrome ink follows the editor surfaces, not the already-dark popover rows.
        this.darkStatusStyle = new LabelStyle(chromeFont, color(0xDCE8F9FF, 0.16f, 0.22f, 0.32f, 1f));
        this.darkMutedStyle = new LabelStyle(chromeFont, color(0xA8BDDAFF, 0.36f, 0.42f, 0.52f, 1f));
        final Drawable warnBg = tintOrFallback(base, color(0x4D3523FF, 0.99f, 0.91f, 0.78f, 1f), shellTheme.getPaper());
        this.darkWarningStyle = new LabelStyle(chromeFont, color(0xFFE1A6FF, 0.56f, 0.24f, 0.08f, 1f));
        this.darkWarningStyle.background = warnBg;

        this.savedBadgeStyle = new LabelStyle(chromeFont, color(0xBBF1CDFF, 0.11f, 0.42f, 0.22f, 1f));
        this.savedBadgeStyle.background = tintOrFallback(base, color(0x214635FF, 0.84f, 0.95f, 0.87f, 1f), shellTheme.getPaper());
        this.unsavedBadgeStyle = new LabelStyle(chromeFont, color(0xFFE1A6FF, 0.54f, 0.30f, 0.06f, 1f));
        this.unsavedBadgeStyle.background = tintOrFallback(base, color(0x57401FFF, 0.99f, 0.90f, 0.74f, 1f), shellTheme.getPaper());
        this.readOnlyBadgeStyle = new LabelStyle(chromeFont, color(0xD0E3FBFF, 0.20f, 0.29f, 0.46f, 1f));
        this.readOnlyBadgeStyle.background = tintOrFallback(base, color(0x314360FF, 0.85f, 0.89f, 0.96f, 1f), shellTheme.getPaper());

        this.breadcrumbButtonStyle = new TextButtonStyle();
        this.breadcrumbButtonStyle.font = chromeFont;
        this.breadcrumbButtonStyle.fontColor = color(0xA6D1FFFF, 0.12f, 0.32f, 0.62f, 1f);
        this.breadcrumbButtonStyle.overFontColor = color(0xE3F0FFFF, 0.06f, 0.20f, 0.46f, 1f);
        this.breadcrumbButtonStyle.up = tintOrFallback(base, color(0x263349FF, 0.90f, 0.92f, 0.96f, 1f), shellTheme.getPaper());
        this.breadcrumbButtonStyle.over = tintOrFallback(base, color(0x345273FF, 0.82f, 0.87f, 0.95f, 1f), shellTheme.getPaper());
        this.breadcrumbButtonStyle.down = this.breadcrumbButtonStyle.over;

        this.lightToolbarButtonStyle = new TextButtonStyle();
        this.lightToolbarButtonStyle.font = chromeFont;
        this.lightToolbarButtonStyle.fontColor = color(0xE5EEFAFF, 0.15f, 0.20f, 0.29f, 1f);
        this.lightToolbarButtonStyle.disabledFontColor = color(0xA8BCD1FF, 0.56f, 0.60f, 0.66f, 1f);
        this.lightToolbarButtonStyle.up = tintOrFallback(base, color(0x2D3E55FF, 0.86f, 0.88f, 0.92f, 1f), shellTheme.getPaper());
        this.lightToolbarButtonStyle.over = tintOrFallback(base, color(0x395474FF, 0.79f, 0.84f, 0.91f, 1f), shellTheme.getPaper());
        this.lightToolbarButtonStyle.down = tintOrFallback(base, color(0x304867FF, 0.72f, 0.79f, 0.89f, 1f), shellTheme.getPaper());

        this.activeChipStyle = new TextButtonStyle();
        this.activeChipStyle.font = chromeFont;
        this.activeChipStyle.fontColor = new Color(0.98f, 0.99f, 1.00f, 1f);
        this.activeChipStyle.up = tintOrFallback(base, color(0x315C8BFF, 0.16f, 0.44f, 0.84f, 1f), shellTheme.getDivider());
        this.activeChipStyle.over = this.activeChipStyle.up;
        this.activeChipStyle.down = this.activeChipStyle.up;

        this.inactiveChipStyle = new TextButtonStyle();
        this.inactiveChipStyle.font = chromeFont;
        this.inactiveChipStyle.fontColor = color(0xDCE8F9FF, 0.20f, 0.26f, 0.36f, 1f);
        this.inactiveChipStyle.up = tintOrFallback(base, color(0x233248FF, 0.93f, 0.95f, 0.98f, 1f), shellTheme.getPaper());
        this.inactiveChipStyle.over = tintOrFallback(base, color(0x365274FF, 0.82f, 0.87f, 0.95f, 1f), shellTheme.getPaper());
        this.inactiveChipStyle.down = this.inactiveChipStyle.over;

        this.closeChipStyle = new TextButtonStyle();
        this.closeChipStyle.font = chromeFont;
        this.closeChipStyle.fontColor = color(0xF5DDE2FF, 0.32f, 0.20f, 0.22f, 1f);
        this.closeChipStyle.up = tintOrFallback(base, color(0x3F3140FF, 0.92f, 0.90f, 0.92f, 1f), shellTheme.getPaper());
        this.closeChipStyle.over = tintOrFallback(base, color(0x623D4BFF, 0.92f, 0.78f, 0.78f, 1f), shellTheme.getPaper());
        this.closeChipStyle.down = this.closeChipStyle.over;
    }

    private Color color(int darkRgba, float r, float g, float b, float a) {
        return dark ? new Color(darkRgba) : new Color(r, g, b, a);
    }

    private static Drawable findTintableBase(WtiDemoShellTheme shellTheme) {
        final Drawable[] candidates = new Drawable[]{
                shellTheme.getPaper(),
                shellTheme.getDivider(),
                shellTheme.getBar(),
                shellTheme.getPanel()
        };
        for (int i = 0; i < candidates.length; i++) {
            if (candidates[i] instanceof TextureRegionDrawable
                    || candidates[i] instanceof SpriteDrawable) {
                return candidates[i];
            }
        }
        return null;
    }

    private static Drawable tintOrFallback(Drawable base, Color color, Drawable fallback) {
        if (base instanceof TextureRegionDrawable) {
            return ((TextureRegionDrawable) base).tint(color);
        }
        if (base instanceof SpriteDrawable) {
            return ((SpriteDrawable) base).tint(color);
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

    public LabelStyle getDarkStatusStyle() {
        return darkStatusStyle;
    }

    public LabelStyle getDarkMutedStyle() {
        return darkMutedStyle;
    }

    public LabelStyle getDarkWarningStyle() {
        return darkWarningStyle;
    }

    public LabelStyle getSavedBadgeStyle() {
        return savedBadgeStyle;
    }

    public LabelStyle getUnsavedBadgeStyle() {
        return unsavedBadgeStyle;
    }

    public LabelStyle getReadOnlyBadgeStyle() {
        return readOnlyBadgeStyle;
    }

    public TextButtonStyle getBreadcrumbButtonStyle() {
        return breadcrumbButtonStyle;
    }

    public TextButtonStyle getButtonStyle() {
        return buttonStyle;
    }

    public TextButtonStyle getLightToolbarButtonStyle() {
        return lightToolbarButtonStyle;
    }

    public TextButtonStyle getActiveChipStyle() {
        return activeChipStyle;
    }

    public TextButtonStyle getInactiveChipStyle() {
        return inactiveChipStyle;
    }

    public TextButtonStyle getCloseChipStyle() {
        return closeChipStyle;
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

    public Drawable getToolbarBg() {
        return toolbarBg;
    }

    public Drawable getBreadcrumbBg() {
        return breadcrumbBg;
    }

    public Drawable getContextMenuBg() {
        return contextMenuBg;
    }

    public Drawable getContextMenuHoverBg() {
        return contextMenuHoverBg;
    }

    public Drawable getContextMenuDivider() {
        return contextMenuDivider;
    }

    public Drawable getSectionBodyBg() {
        return sectionBodyBg;
    }

    public Drawable getSectionHeaderBg() {
        return sectionHeaderBg;
    }

    public Drawable getFocusedCardHeaderBg() {
        return focusedCardHeaderBg;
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

    public Drawable getCodePillBg() {
        return codePillBg;
    }

    public Drawable getCitationQuoteBg() {
        return citationQuoteBg;
    }

    public Drawable getLinkUnderlineDrawable() {
        return linkUnderlineDrawable;
    }

    public Drawable getDiagnosticUnderlineDrawable() {
        return diagnosticUnderlineDrawable;
    }

    public Drawable getPinIssueUnderlineDrawable() {
        return pinIssueUnderlineDrawable;
    }

    public Drawable getCaretBeaconDrawable() {
        return caretBeaconDrawable;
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

    public Color getCodeInk() {
        return codeInk;
    }

    public Color getReferenceInk() {
        return referenceInk;
    }

    public Color getCitationQuoteInk() {
        return citationQuoteInk;
    }

    public TextButtonStyle getCitationWordActiveStyle() {
        return citationWordActiveStyle;
    }

    public TextButtonStyle getCitationWordMutedStyle() {
        return citationWordMutedStyle;
    }

    public Color getHeadingInk() {
        return headingInk;
    }

    public Color getFormatMarkInk() {
        return formatMarkInk;
    }

    public Color getPlaceholderInk() {
        return placeholderInk;
    }

    LabelStyle makeSectionTitleStyle() {
        return makeDarkLabelStyle(color(0xE4EEFFFF, 0.14f, 0.22f, 0.36f, 1f));
    }

    LabelStyle makeSectionHintStyle() {
        return makeDarkLabelStyle(color(0xA8BDDAFF, 0.36f, 0.42f, 0.52f, 1f));
    }

    LabelStyle makeCloseRuleLabelStyle() {
        return makeDarkLabelStyle(color(0xC7D9EDFF, 0.35f, 0.40f, 0.48f, 1f));
    }

    public LabelStyle makeDarkLabelStyle(Color color) {
        return new LabelStyle(chromeFont, color);
    }
}
