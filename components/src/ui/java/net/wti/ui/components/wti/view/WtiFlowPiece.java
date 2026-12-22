package net.wti.ui.components.wti.view;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/// One unbreakable piece of a {@link WtiFlowRow}: a word with its trailing spaces, in one
/// style. Package-private: hosts only see {@link WtiDocPage}.
final class WtiFlowPiece extends Label {

    private final String address;
    private final Drawable underline;
    private final float thickness;
    /// Width of the trailing whitespace, which may hang past the right edge when wrapping.
    private float trailingSpace;

    WtiFlowPiece(String text, LabelStyle style, String address, float scale, Drawable underline, float thickness) {
        super(text, style);
        this.address = address;
        this.underline = underline;
        this.thickness = thickness;
        setFontScale(scale);
        setWrap(false);
        measureTrailingSpace(text);
    }

    private void measureTrailingSpace(String text) {
        int end = text.length();
        while (end > 0 && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        if (end == text.length()) {
            trailingSpace = 0;
            return;
        }
        final float full = getPrefWidth();
        final Label word = new Label(text.substring(0, end), getStyle());
        word.setFontScale(getFontScaleX(), getFontScaleY());
        trailingSpace = Math.max(0, full - word.getPrefWidth());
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
