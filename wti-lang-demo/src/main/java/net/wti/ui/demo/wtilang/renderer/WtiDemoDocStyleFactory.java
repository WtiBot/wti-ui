package net.wti.ui.demo.wtilang.renderer;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import net.wti.ui.components.wti.view.WtiDocStyle;

/// Creates the high-contrast {@link WtiDocStyle} palette used by the standalone WTI-lang demo
/// on a light paper background.
///
/// The supplied {@code baseText} style is never mutated; each semantic role receives its own
/// {@link LabelStyle} copy so themes and callers remain isolated.
public final class WtiDemoDocStyleFactory {

    private static final Color TEXT_CHARCOAL = new Color(0.13f, 0.14f, 0.16f, 1f);
    private static final Color BOLD_BLACK = new Color(0.02f, 0.02f, 0.03f, 1f);
    private static final Color ITALIC_SLATE_PURPLE = new Color(0.32f, 0.21f, 0.44f, 1f);
    private static final Color BOLD_ITALIC_PLUM = new Color(0.24f, 0.10f, 0.35f, 1f);
    private static final Color CODE_WARM_BROWN = new Color(0.47f, 0.28f, 0.19f, 1f);
    private static final Color LINK_BLUE = new Color(0.07f, 0.36f, 0.72f, 1f);
    private static final Color TRIGGER_BLUE = new Color(0.07f, 0.36f, 0.72f, 1f);
    private static final Color TRIGGER_OPEN_DARK_BLUE = new Color(0.04f, 0.24f, 0.50f, 1f);
    private static final Color MARKER_GRAY = new Color(0.46f, 0.48f, 0.52f, 1f);

    private WtiDemoDocStyleFactory() {
    }

    /// Builds a high-contrast light-paper {@link WtiDocStyle} derived from the supplied base
    /// label style and rule drawable, using {@code baseText.font} for all roles and zero extra
    /// word spacing.
    ///
    /// @param baseText base font/style source; must not be null (never mutated)
    /// @param rule     drawable for underlines and close rules; may be null to omit lines
    /// @return a freshly configured {@link WtiDocStyle}
    public static WtiDocStyle create(LabelStyle baseText, Drawable rule) {
        return create(baseText, null, rule, 0f);
    }

    /// Builds the shared light-paper {@link WtiDocStyle} used by both the desktop shell and
    /// renderer specs so layout metrics stay aligned.
    ///
    /// @param baseText      base font/style source for prose; must not be null (never mutated)
    /// @param secondaryFont font for code and marker roles, or null to reuse {@code baseText.font}
    /// @param rule          drawable for underlines and close rules; may be null to omit lines
    /// @param wordSpacing   extra gap between words in pixels
    /// @return a freshly configured {@link WtiDocStyle}
    public static WtiDocStyle create(
            LabelStyle baseText,
            BitmapFont secondaryFont,
            Drawable rule,
            float wordSpacing) {
        return create(baseText, secondaryFont, rule, wordSpacing, false);
    }

    /// Uses the same renderer metrics on either palette.
    public static WtiDocStyle create(
            LabelStyle baseText, BitmapFont secondaryFont, Drawable rule, float wordSpacing, boolean dark) {
        if (baseText == null) {
            throw new IllegalArgumentException("baseText must not be null");
        }
        final BitmapFont codeAndMarkerFont = secondaryFont == null ? baseText.font : secondaryFont;
        final WtiDocStyle style = new WtiDocStyle();
        style.text = tinted(baseText, ink(dark, 0xE3EAF5FF, TEXT_CHARCOAL));
        style.bold = tinted(baseText, ink(dark, 0xF8FAFFFF, BOLD_BLACK));
        style.italic = tinted(baseText, ink(dark, 0xDCC8F5FF, ITALIC_SLATE_PURPLE));
        style.boldItalic = tinted(baseText, ink(dark, 0xE5B7EAFF, BOLD_ITALIC_PLUM));
        style.code = tintedWithFont(codeAndMarkerFont, ink(dark, 0xF1C7A0FF, CODE_WARM_BROWN));
        style.link = tinted(baseText, ink(dark, 0x8FC3FFFF, LINK_BLUE));
        style.trigger = tinted(baseText, ink(dark, 0x8FC3FFFF, TRIGGER_BLUE));
        style.triggerOpen = tinted(baseText, ink(dark, 0xB8D7FFFF, TRIGGER_OPEN_DARK_BLUE));
        style.marker = tintedWithFont(codeAndMarkerFont, ink(dark, 0x9BAEC5FF, MARKER_GRAY));
        style.rule = rule;
        style.indent = 18f;
        style.rowGap = 3f;
        style.sectionGap = 11f;
        style.ruleHeight = 20f;
        style.ruleHitSlop = 12f;
        style.biggerScale = 1.25f;
        style.smallerScale = 0.85f;
        style.wordSpacing = wordSpacing;
        style.lineThickness = 1f;
        return style;
    }

    private static Color ink(boolean dark, int darkRgba, Color light) {
        return dark ? new Color(darkRgba) : light;
    }

    private static LabelStyle tinted(LabelStyle base, Color color) {
        final LabelStyle copy = new LabelStyle(base);
        copy.fontColor = new Color(color);
        return copy;
    }

    private static LabelStyle tintedWithFont(BitmapFont font, Color color) {
        return new LabelStyle(font, new Color(color));
    }
}
