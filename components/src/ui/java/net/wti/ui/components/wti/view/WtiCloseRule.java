package net.wti.ui.components.wti.view;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.InputEvent;

/// A close rule (WTI-UI-01.4 rule 8): a thin line with a small × at its left end, in the
/// gutter of its expansion's own indent, so the indent shows the nesting (James, 05:34Z and
/// 05:40Z). Pressing anywhere on the row closes the expansion. Its accessible label is
/// "Close".
final class WtiCloseRule extends Widget {

    static final String ACCESSIBLE_LABEL = "Close";

    private final WtiDocStyle style;
    private final String embedAddress;
    private final GlyphLayout glyph = new GlyphLayout();
    private final boolean top;

    WtiCloseRule(WtiDocStyle style, String embedAddress, boolean top, final Runnable onClose) {
        this.style = style;
        this.embedAddress = embedAddress;
        this.top = top;
        setName(ACCESSIBLE_LABEL);
        if (style.marker != null) {
            glyph.setText(style.marker.font, style.closeGlyph);
        }
        addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                onClose.run();
            }
        });
    }

    /// @return the address of the embed this rule closes
    String getEmbedAddress() {
        return embedAddress;
    }

    /// @return true for the rule above a body, false for the one below it
    boolean isTop() {
        return top;
    }

    /// @return the width the × takes at the left end, including its gap to the line
    float getGlyphWidth() {
        return glyph.width + 6f;
    }

    @Override
    public float getPrefHeight() {
        return style.ruleHeight;
    }

    @Override
    public float getPrefWidth() {
        return 0;
    }

    /// The whole row, plus a slop above and below, is the tap target.
    @Override
    public Actor hit(float x, float y, boolean touchable) {
        if (touchable && getTouchable() != com.badlogic.gdx.scenes.scene2d.Touchable.enabled) {
            return null;
        }
        if (x >= 0 && x < getWidth() && y >= -style.ruleHitSlop && y < getHeight() + style.ruleHitSlop) {
            return this;
        }
        return null;
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        validate();
        final float midY = getY() + getHeight() / 2f;
        float lineStart = getX();
        if (style.marker != null) {
            final com.badlogic.gdx.graphics.Color c = style.marker.fontColor;
            style.marker.font.setColor(c.r, c.g, c.b, c.a * parentAlpha);
            style.marker.font.draw(batch, style.closeGlyph, getX(), midY + glyph.height / 2f);
            lineStart += getGlyphWidth();
        }
        if (style.rule != null) {
            style.rule.draw(batch, lineStart, midY - style.lineThickness / 2f, Math.max(0, getX() + getWidth() - lineStart), style.lineThickness);
        }
    }
}
