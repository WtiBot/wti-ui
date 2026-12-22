package net.wti.ui.components.wti.view;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

import java.util.Map;
import java.util.WeakHashMap;

/// One unbreakable piece of a {@link WtiFlowRow}: a word with its trailing spaces, in one
/// style. Package-private: hosts only see {@link WtiDocPage}.
final class WtiFlowPiece extends Label {

    private static final Map<BitmapFont, Float> SPACE_WIDTHS = new WeakHashMap<>();

    private final String address;
    private final Drawable underline;
    private final float thickness;
    /// Width of the trailing whitespace, which may hang past the right edge when wrapping.
    private float trailingSpace;
    /// Width of the word itself, by glyph advances.
    private final float wordAdvance;

    WtiFlowPiece(String text, LabelStyle style, String address, float scale, Drawable underline, float thickness,
                 float wordSpacing) {
        // The label draws only the word; the trailing whitespace is measured from the font's
        // space advance, because a glyph layout drops trailing spaces from its width.
        super(word(text), style);
        this.address = address;
        this.underline = underline;
        this.thickness = thickness;
        setFontScale(scale);
        setWrap(false);
        final int spaces = text.length() - word(text).length();
        trailingSpace = spaces == 0 ? 0 : spaces * spaceWidth(style.font) * scale + wordSpacing;
        wordAdvance = advance(style.font, word(text)) * scale;
    }

    /// How far the pen moves across a word: the sum of its glyph advances. A glyph layout's
    /// width stops at the last glyph's ink and drops its right side bearing, which would
    /// squeeze the gap before the next piece.
    private static float advance(BitmapFont font, String word) {
        if (word.isEmpty()) {
            return 0;
        }
        final GlyphLayout layout = new GlyphLayout(font, word);
        float widest = 0;
        for (GlyphLayout.GlyphRun run : layout.runs) {
            float x = run.x;
            for (int i = 0; i < run.xAdvances.size; i++) {
                x += run.xAdvances.get(i);
            }
            widest = Math.max(widest, x);
        }
        return Math.max(widest, layout.width) / font.getScaleX();
    }

    /// The width of one space in this font, measured as drawn ("x x" minus "xx"). A font's
    /// own space advance isn't reliable across generators (FreeType fonts report too little).
    private static float spaceWidth(BitmapFont font) {
        Float w = SPACE_WIDTHS.get(font);
        if (w == null) {
            final GlyphLayout layout = new GlyphLayout(font, "x x");
            final float spaced = layout.width;
            layout.setText(font, "xx");
            w = Math.max(1f, (spaced - layout.width) / font.getScaleX());
            // "x x" and "xx" both end on the same glyph's ink, so the difference is one space.
            SPACE_WIDTHS.put(font, w);
        }
        return w;
    }

    private static String word(String text) {
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }

    @Override
    public float getPrefWidth() {
        return wordAdvance + trailingSpace;
    }

    /// @return the address of the document node this piece came from
    String getAddress() {
        return address;
    }

    /// @return true when this piece is drawn underlined
    boolean isUnderlined() {
        return underline != null;
    }

    /// @return the width of the piece's trailing whitespace
    float getTrailingSpace() {
        return trailingSpace;
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        super.draw(batch, parentAlpha);
        if (underline != null) {
            // Underline under the word only, not its trailing space.
            underline.draw(batch, getX(), getY() + 1f, Math.max(0, getWidth() - trailingSpace), thickness);
        }
    }
}
