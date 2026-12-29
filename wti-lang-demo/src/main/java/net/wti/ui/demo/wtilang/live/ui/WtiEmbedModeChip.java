package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextTooltip;
import com.badlogic.gdx.scenes.scene2d.ui.TooltipManager;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant;

/// Compact native header mode chip for {@link WtiSectionEditorBox}.
///
/// Renders each embed mode using its literal delimiter/arrow token ({@code []->}, {@code []<-},
/// {@code ()->}, {@code ()<-}) paired with a small native paragraph-line pictogram and a short
/// plain-language hover tooltip. Square brackets are double-struck at full ink weight while
/// parentheses use a single lighter pass so {@code []} reads heavier than {@code ()} with zero
/// extra GPU textures allocated.
final class WtiEmbedModeChip extends TextButton {

    private static final float PICTOGRAM_WIDTH = 18f;
    private static final float PICTOGRAM_HEIGHT = 14f;
    private static final float TOKEN_PICTOGRAM_GAP = 4f;
    private static final float HEAVY_BRACKET_INNER_GAP = 2f;
    private static final float HEAVY_BRACKET_ARROW_GAP = 2f;
    private static final float PAREN_ARROW_GAP = 1f;
    private static final float ARROW_ALPHA = 0.92f;
    private static final float ACTIVE_PAREN_ALPHA = 0.76f;
    private static final float INACTIVE_PAREN_ALPHA = 0.68f;

    private final WtiEmbedVariant variant;
    private final WtiLiveEditorTheme theme;
    private final Drawable solidDrawable;
    private final String hoverText;
    private final ModeTokenLabel tokenView;
    private final ModePictogramWidget pictogramView;
    private boolean selected;

    /// Builds a mode chip reusing the editor header chip theme and shared tooltip manager.
    WtiEmbedModeChip(
            WtiEmbedVariant variant,
            WtiLiveEditorTheme theme,
            TooltipManager tooltipManager) {
        super(tokenFor(variant), theme.getInactiveChipStyle());
        this.variant = variant;
        this.theme = theme;
        this.solidDrawable = createSolidDrawable(theme);
        this.hoverText = hoverTextFor(variant);

        final TextButtonStyle inactive = theme.getInactiveChipStyle();
        final Label.LabelStyle tokenStyle = new Label.LabelStyle(inactive.font, inactive.fontColor);
        this.tokenView = new ModeTokenLabel(tokenFor(variant), tokenStyle);
        this.tokenView.setTouchable(Touchable.disabled);

        this.pictogramView = new ModePictogramWidget();
        this.pictogramView.setTouchable(Touchable.disabled);

        clearChildren();
        pad(1f, 5f, 1f, 5f);
        add(tokenView).center().padRight(TOKEN_PICTOGRAM_GAP);
        add(pictogramView).size(PICTOGRAM_WIDTH, PICTOGRAM_HEIGHT).center();

        if (tooltipManager != null) {
            addListener(createHoverTooltip(hoverText, theme, tooltipManager));
        }
        setSize(getPrefWidth(), getPrefHeight());
    }

    /// Creates a snappy tooltip manager shared across one section header's four mode chips.
    static TooltipManager createTooltipManager() {
        final TooltipManager manager = new TooltipManager();
        manager.initialTime = 0.35f;
        manager.subsequentTime = 0.08f;
        manager.resetTime = 1.0f;
        manager.offsetX = 0f;
        manager.offsetY = 16f;
        manager.edgeDistance = 6f;
        manager.animations = false;
        return manager;
    }

    /// Safely dismisses active tooltips when a section header leaves the stage.
    static void hideTooltips(TooltipManager manager) {
        if (manager != null && Gdx.app != null) {
            manager.hideAll();
        }
    }

    /// Formats the literal delimiter-plus-arrow syntax token shown on the chip.
    static String tokenFor(WtiEmbedVariant variant) {
        return variant.getOpenDelim() + variant.getCloseDelim() + variant.getArrow();
    }

    /// Returns short plain-language hover text describing how the mode opens or inserts content.
    static String hoverTextFor(WtiEmbedVariant variant) {
        switch (variant) {
            case SEPARATE_LARGE:
                return "[]-> New page";
            case SEPARATE_SMALL:
                return "[]<- Popup over paragraph";
            case INLINE_LARGE:
                return "()-> Insertion between paragraphs";
            case INLINE_SMALL:
            default:
                return "()<- Small insertion after a link in a paragraph";
        }
    }

    WtiEmbedVariant getVariant() {
        return variant;
    }

    String getHoverText() {
        return hoverText;
    }

    boolean isSelected() {
        return selected;
    }

    /// Applies the active or inactive header chip style and keeps checked state aligned.
    void setSelected(boolean selected) {
        final TextButtonStyle targetStyle = selected ? theme.getActiveChipStyle() : theme.getInactiveChipStyle();
        if (this.selected != selected || getStyle() != targetStyle) {
            this.selected = selected;
            setStyle(targetStyle);
        }
        syncCheckedState();
    }

    /// Restores Button's checked flag to match the authoritative session selection after clicks.
    void syncCheckedState() {
        if (isChecked() != selected) {
            setProgrammaticChangeEvents(false);
            setChecked(selected);
            setProgrammaticChangeEvents(true);
        }
    }

    @Override
    public void setStyle(ButtonStyle style) {
        super.setStyle(style);
        if (theme != null) {
            this.selected = style == theme.getActiveChipStyle();
        }
        if (theme != null && tokenView != null && style instanceof TextButtonStyle) {
            final TextButtonStyle textStyle = (TextButtonStyle) style;
            final Label.LabelStyle tokenStyle = tokenView.getStyle();
            tokenStyle.font = textStyle.font;
            tokenStyle.fontColor = textStyle.fontColor;
            tokenView.setStyle(tokenStyle);
        }
    }

    private Color resolveInkColor() {
        final Label baseLabel = getLabel();
        if (baseLabel != null && baseLabel.getStyle() != null && baseLabel.getStyle().fontColor != null) {
            return baseLabel.getStyle().fontColor;
        }
        final ButtonStyle current = getStyle();
        if (current instanceof TextButtonStyle && ((TextButtonStyle) current).fontColor != null) {
            return ((TextButtonStyle) current).fontColor;
        }
        return Color.WHITE;
    }

    private static TextTooltip createHoverTooltip(
            String text,
            WtiLiveEditorTheme theme,
            TooltipManager tooltipManager) {
        final Label.LabelStyle tipLabelStyle = theme.getUiStyle() != null
                ? new Label.LabelStyle(theme.getUiStyle())
                : new Label.LabelStyle(theme.getChromeFont(), Color.WHITE);
        final TextTooltip.TextTooltipStyle tipStyle =
                new TextTooltip.TextTooltipStyle(tipLabelStyle, theme.getPopupBg());
        final TextTooltip tooltip = new TextTooltip(text, tooltipManager, tipStyle) {
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (Gdx.app == null) {
                    return;
                }
                super.enter(event, x, y, pointer, fromActor);
            }

            @Override
            public void exit(InputEvent event, float x, float y, int pointer, Actor toActor) {
                if (Gdx.app == null) {
                    return;
                }
                super.exit(event, x, y, pointer, toActor);
            }

            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                if (Gdx.app != null) {
                    hide();
                }
                return false;
            }
        };
        tooltip.getContainer().pad(3f, 7f, 3f, 7f);
        return tooltip;
    }

    /// Reuses the theme's existing 1x1 white texture via tint(Color.WHITE) with zero GPU allocation.
    private static Drawable createSolidDrawable(WtiLiveEditorTheme theme) {
        final Drawable[] candidates = new Drawable[]{
                theme.getCaretDrawable(),
                theme.getCloseRule(),
                theme.getPaperBg(),
                theme.getActiveChipStyle() != null ? theme.getActiveChipStyle().up : null
        };
        for (int i = 0; i < candidates.length; i++) {
            final Drawable candidate = candidates[i];
            if (candidate instanceof TextureRegionDrawable
                    && ((TextureRegionDrawable) candidate).getRegion() != null) {
                return ((TextureRegionDrawable) candidate).tint(Color.WHITE);
            }
            if (candidate instanceof SpriteDrawable
                    && ((SpriteDrawable) candidate).getSprite() != null) {
                return ((SpriteDrawable) candidate).tint(Color.WHITE);
            }
        }
        return theme.getCloseRule() != null ? theme.getCloseRule() : theme.getCaretDrawable();
    }

    /// Custom label rendering the literal syntax token so square brackets read heavier than parens.
    private final class ModeTokenLabel extends Label {

        // Left intentionally uninitialized because Label's super constructor invokes getPrefWidth().
        private GlyphLayout measureLayout;

        ModeTokenLabel(CharSequence text, LabelStyle style) {
            super(text, style);
        }

        private GlyphLayout layoutScratch() {
            if (measureLayout == null) {
                measureLayout = new GlyphLayout();
            }
            return measureLayout;
        }

        private float measureWidth(BitmapFont font, CharSequence text) {
            if (font == null || font.getData() == null || text == null || text.length() == 0) {
                return 0f;
            }
            final GlyphLayout layout = layoutScratch();
            layout.setText(font, text);
            return layout.width;
        }

        private float measureTokenWidth(BitmapFont font, CharSequence raw) {
            if (font == null || font.getData() == null || raw == null || raw.length() == 0) {
                return 0f;
            }
            final String text = raw.toString();
            if (text.length() == 4 && text.charAt(0) == '[' && text.charAt(1) == ']') {
                final float openStep = Math.round(measureWidth(font, "[") + HEAVY_BRACKET_INNER_GAP);
                final float closeStep = Math.round(measureWidth(font, "]") + HEAVY_BRACKET_ARROW_GAP);
                return openStep + closeStep + measureWidth(font, text.substring(2));
            }
            if (text.length() == 4 && text.charAt(0) == '(' && text.charAt(1) == ')') {
                final float parenStep = Math.round(measureWidth(font, "()") + PAREN_ARROW_GAP);
                return parenStep + measureWidth(font, text.substring(2));
            }
            return measureWidth(font, text);
        }

        @Override
        public float getPrefWidth() {
            final LabelStyle style = getStyle();
            if (style == null || style.font == null || style.font.getData() == null) {
                return super.getPrefWidth();
            }
            return measureTokenWidth(style.font, getText());
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            final LabelStyle style = getStyle();
            if (style == null || style.font == null || style.font.getData() == null) {
                return;
            }
            final BitmapFont font = style.font;
            final Color ink = resolveInkColor();
            final Color fontColor = font.getColor();
            final float prevR = fontColor.r;
            final float prevG = fontColor.g;
            final float prevB = fontColor.b;
            final float prevA = fontColor.a;

            final float alpha = ink.a * getColor().a * parentAlpha;
            final CharSequence raw = getText();
            final String text = raw == null ? "" : raw.toString();
            final float totalWidth = measureTokenWidth(font, text);
            final float startX = Math.round(getX() + (getWidth() - totalWidth) * 0.5f);
            final float capHeight = font.getCapHeight();
            final float drawY = font.isFlipped()
                    ? Math.round(getY() + (getHeight() - capHeight) * 0.5f)
                    : Math.round(getY() + (getHeight() + capHeight) * 0.5f);

            if (text.length() == 4 && text.charAt(0) == '[' && text.charAt(1) == ']') {
                final String open = "[";
                final String close = "]";
                final String arrow = text.substring(2);
                final float openStep = Math.round(measureWidth(font, open) + HEAVY_BRACKET_INNER_GAP);
                final float closeStep = Math.round(measureWidth(font, close) + HEAVY_BRACKET_ARROW_GAP);

                // Double-strike square brackets at +1px so [] reads heavier than single-pass ().
                font.setColor(ink.r, ink.g, ink.b, alpha);
                font.draw(batch, open, startX, drawY);
                font.draw(batch, open, startX + 1f, drawY);

                final float closeX = startX + openStep;
                font.draw(batch, close, closeX, drawY);
                font.draw(batch, close, closeX + 1f, drawY);

                final float arrowX = closeX + closeStep;
                font.setColor(ink.r, ink.g, ink.b, alpha * ARROW_ALPHA);
                font.draw(batch, arrow, arrowX, drawY);
            } else if (text.length() == 4 && text.charAt(0) == '(' && text.charAt(1) == ')') {
                final String parens = "()";
                final String arrow = text.substring(2);
                final float parenStep = Math.round(measureWidth(font, parens) + PAREN_ARROW_GAP);

                // Single-strike slightly softened ink keeps parentheses visually lighter than [].
                final float parenAlpha = alpha * (selected ? ACTIVE_PAREN_ALPHA : INACTIVE_PAREN_ALPHA);
                font.setColor(ink.r, ink.g, ink.b, parenAlpha);
                font.draw(batch, parens, startX, drawY);

                final float arrowX = startX + parenStep;
                font.setColor(ink.r, ink.g, ink.b, alpha * ARROW_ALPHA);
                font.draw(batch, arrow, arrowX, drawY);
            } else {
                font.setColor(ink.r, ink.g, ink.b, alpha);
                font.draw(batch, text, startX, drawY);
            }

            font.setColor(prevR, prevG, prevB, prevA);
        }
    }

    /// Pixel-aligned 18x14 native paragraph-line pictogram illustrating each mode's layout.
    private final class ModePictogramWidget extends Widget {

        @Override
        public float getPrefWidth() {
            return PICTOGRAM_WIDTH;
        }

        @Override
        public float getPrefHeight() {
            return PICTOGRAM_HEIGHT;
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            if (solidDrawable == null) {
                return;
            }
            final Color prev = batch.getColor();
            final float prevR = prev.r;
            final float prevG = prev.g;
            final float prevB = prev.b;
            final float prevA = prev.a;

            final float alpha = getColor().a * parentAlpha;
            final Color ink = resolveInkColor();
            final Color accent = selected || theme.getLinkInk() == null ? ink : theme.getLinkInk();
            final float ox = Math.round(getX() + (getWidth() - PICTOGRAM_WIDTH) * 0.5f);
            final float oy = Math.round(getY() + (getHeight() - PICTOGRAM_HEIGHT) * 0.5f);

            switch (variant) {
                case SEPARATE_LARGE:
                    drawNewPagePictogram(batch, ox, oy, ink, accent, alpha);
                    break;
                case SEPARATE_SMALL:
                    drawPopupOverParagraphPictogram(batch, ox, oy, ink, accent, alpha);
                    break;
                case INLINE_LARGE:
                    drawBetweenParagraphsPictogram(batch, ox, oy, ink, accent, alpha);
                    break;
                case INLINE_SMALL:
                default:
                    drawInlineAfterLinkPictogram(batch, ox, oy, ink, accent, alpha);
                    break;
            }

            batch.setColor(prevR, prevG, prevB, prevA);
        }

        /// []-> New page: dim stub lines on the left stepping to a crisp standalone framed page.
        private void drawNewPagePictogram(
                Batch batch,
                float ox,
                float oy,
                Color ink,
                Color accent,
                float alpha) {
            final float stubAlpha = (selected ? 0.36f : 0.30f) * alpha;
            drawRect(batch, ox, oy + 10f, 3f, 1f, ink.r, ink.g, ink.b, stubAlpha);
            drawRect(batch, ox, oy + 7f, 3f, 1f, ink.r, ink.g, ink.b, stubAlpha);
            drawRect(batch, ox, oy + 4f, 2f, 1f, ink.r, ink.g, ink.b, stubAlpha);

            drawCardSurface(batch, ox + 6f, oy + 1f, 11f, 12f, ink, alpha);
            drawFrame(batch, ox + 5f, oy, 13f, 14f, accent.r, accent.g, accent.b, alpha);

            // Page heading bar and three compact body lines inside the new page.
            drawRect(batch, ox + 7f, oy + 10f, 6f, 2f, accent.r, accent.g, accent.b, alpha);
            final float bodyAlpha = (selected ? 0.90f : 0.82f) * alpha;
            drawRect(batch, ox + 7f, oy + 7f, 9f, 1f, ink.r, ink.g, ink.b, bodyAlpha);
            drawRect(batch, ox + 7f, oy + 5f, 9f, 1f, ink.r, ink.g, ink.b, bodyAlpha);
            drawRect(batch, ox + 7f, oy + 3f, 6f, 1f, ink.r, ink.g, ink.b, bodyAlpha);
        }

        /// []<- Popup over paragraph: floating bordered card masking lines of the underlying paragraph.
        private void drawPopupOverParagraphPictogram(
                Batch batch,
                float ox,
                float oy,
                Color ink,
                Color accent,
                float alpha) {
            final float paraAlpha = (selected ? 0.50f : 0.42f) * alpha;
            drawRect(batch, ox, oy + 12f, 18f, 1f, ink.r, ink.g, ink.b, paraAlpha);
            drawRect(batch, ox, oy + 9f, 18f, 1f, ink.r, ink.g, ink.b, paraAlpha);
            drawRect(batch, ox, oy + 6f, 18f, 1f, ink.r, ink.g, ink.b, paraAlpha);
            drawRect(batch, ox, oy + 3f, 18f, 1f, ink.r, ink.g, ink.b, paraAlpha);
            drawRect(batch, ox, oy, 13f, 1f, ink.r, ink.g, ink.b, paraAlpha);

            // L-shaped drop shadow outside the card so the popup floats cleanly over the paragraph.
            final float shadowAlpha = (selected ? 0.34f : 0.24f) * alpha;
            drawRect(batch, ox + 5f, oy + 1f, 13f, 1f, 0f, 0f, 0f, shadowAlpha);
            drawRect(batch, ox + 17f, oy + 2f, 1f, 8f, 0f, 0f, 0f, shadowAlpha);
            drawCardSurface(batch, ox + 5f, oy + 3f, 11f, 7f, ink, alpha);
            drawFrame(batch, ox + 4f, oy + 2f, 13f, 9f, accent.r, accent.g, accent.b, alpha);

            final float innerAlpha = (selected ? 0.92f : 0.85f) * alpha;
            drawRect(batch, ox + 6f, oy + 7f, 9f, 1f, ink.r, ink.g, ink.b, innerAlpha);
            drawRect(batch, ox + 6f, oy + 5f, 6f, 1f, ink.r, ink.g, ink.b, innerAlpha);
        }

        /// ()-> Insertion between paragraphs: indented accented block sitting between two paragraphs.
        private void drawBetweenParagraphsPictogram(
                Batch batch,
                float ox,
                float oy,
                Color ink,
                Color accent,
                float alpha) {
            final float paraAlpha = (selected ? 0.50f : 0.42f) * alpha;
            drawRect(batch, ox, oy + 13f, 18f, 1f, ink.r, ink.g, ink.b, paraAlpha);
            drawRect(batch, ox, oy + 11f, 13f, 1f, ink.r, ink.g, ink.b, paraAlpha);

            // Indented insertion block with soft band fill, left accent rail, and inserted lines.
            final float bandAlpha = (selected ? 0.24f : 0.18f) * alpha;
            drawRect(batch, ox + 4f, oy + 4f, 14f, 6f, accent.r, accent.g, accent.b, bandAlpha);
            drawRect(batch, ox + 2f, oy + 4f, 2f, 6f, accent.r, accent.g, accent.b, alpha);
            drawRect(batch, ox + 6f, oy + 8f, 10f, 1f, accent.r, accent.g, accent.b, alpha);
            drawRect(batch, ox + 6f, oy + 5f, 7f, 1f, accent.r, accent.g, accent.b, alpha);

            drawRect(batch, ox, oy + 2f, 18f, 1f, ink.r, ink.g, ink.b, paraAlpha);
            drawRect(batch, ox, oy, 14f, 1f, ink.r, ink.g, ink.b, paraAlpha);
        }

        /// ()<- Small insertion after a link in a paragraph: inline rounded pill right after an underlined link.
        private void drawInlineAfterLinkPictogram(
                Batch batch,
                float ox,
                float oy,
                Color ink,
                Color accent,
                float alpha) {
            final float paraAlpha = (selected ? 0.50f : 0.42f) * alpha;
            drawRect(batch, ox, oy + 12f, 18f, 1f, ink.r, ink.g, ink.b, paraAlpha);

            // Middle paragraph line: neutral prose, underlined link, then small inline insertion pill.
            drawRect(batch, ox, oy + 8f, 3f, 1f, ink.r, ink.g, ink.b, paraAlpha);
            drawRect(batch, ox + 4f, oy + 8f, 4f, 1f, accent.r, accent.g, accent.b, alpha);
            drawRect(batch, ox + 4f, oy + 6f, 4f, 1f, accent.r, accent.g, accent.b, 0.85f * alpha);

            final float pillAlpha = (selected ? 0.26f : 0.20f) * alpha;
            drawRect(batch, ox + 10f, oy + 10f, 7f, 1f, accent.r, accent.g, accent.b, pillAlpha);
            drawRect(batch, ox + 9f, oy + 7f, 9f, 3f, accent.r, accent.g, accent.b, pillAlpha);
            drawRect(batch, ox + 10f, oy + 6f, 7f, 1f, accent.r, accent.g, accent.b, pillAlpha);
            drawRect(batch, ox + 11f, oy + 8f, 5f, 1f, accent.r, accent.g, accent.b, alpha);

            drawRect(batch, ox, oy + 4f, 18f, 1f, ink.r, ink.g, ink.b, paraAlpha);
            drawRect(batch, ox, oy, 12f, 1f, ink.r, ink.g, ink.b, paraAlpha);
        }

        private void drawCardSurface(
                Batch batch,
                float x,
                float y,
                float w,
                float h,
                Color ink,
                float alpha) {
            final Drawable backdrop = selected
                    ? (theme.getActiveChipStyle() != null ? theme.getActiveChipStyle().up : null)
                    : (theme.getPaperBg() != null
                            ? theme.getPaperBg()
                            : (theme.getInactiveChipStyle() != null ? theme.getInactiveChipStyle().up : null));
            if (backdrop != null) {
                batch.setColor(1f, 1f, 1f, alpha);
                backdrop.draw(batch, x, y, w, h);
            }
            if (selected) {
                drawRect(batch, x, y, w, h, ink.r, ink.g, ink.b, 0.14f * alpha);
            }
        }

        private void drawFrame(
                Batch batch,
                float x,
                float y,
                float w,
                float h,
                float r,
                float g,
                float b,
                float a) {
            drawRect(batch, x, y + h - 1f, w, 1f, r, g, b, a);
            drawRect(batch, x, y, w, 1f, r, g, b, a);
            if (h > 2f) {
                drawRect(batch, x, y + 1f, 1f, h - 2f, r, g, b, a);
                drawRect(batch, x + w - 1f, y + 1f, 1f, h - 2f, r, g, b, a);
            }
        }

        private void drawRect(
                Batch batch,
                float x,
                float y,
                float w,
                float h,
                float r,
                float g,
                float b,
                float a) {
            batch.setColor(r, g, b, a);
            solidDrawable.draw(batch, x, y, w, h);
        }
    }
}
