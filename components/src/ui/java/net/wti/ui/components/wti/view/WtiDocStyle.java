package net.wti.ui.components.wti.view;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.ui.Label.LabelStyle;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;

/// How a {@link WtiDocPage} looks. Every field can be set from a Skin; {@link #WtiDocStyle(LabelStyle)}
/// fills the rest from one base style so a page works before a theme defines it.
public class WtiDocStyle {

    /// Plain text.
    public LabelStyle text;
    /// Bold, italic and both; default to {@link #text} with a tint until a theme gives real fonts.
    public LabelStyle bold, italic, boldItalic;
    /// Inline code.
    public LabelStyle code;
    /// Links, and the labels of embeds (closed and open).
    public LabelStyle link, trigger, triggerOpen;
    /// Faint markers: unsupported nodes, "opened below", the failure note, the close glyph.
    public LabelStyle marker;
    /// The close rule's line and the underline; when null, a page draws neither line.
    public Drawable rule;
    /// The glyph on a close rule. "Close" is its accessible label (James, 05:30Z).
    public String closeGlyph = "\u00d7";
    /// What starts a bullet row.
    public String bullet = "\u2022 ";
    /// Left indent per nesting level, in pixels.
    public float indent = 16f;
    /// Space between rows and between sections.
    public float rowGap = 2f, sectionGap = 8f;
    /// Drawn height of a close rule row; with {@link #ruleHitSlop} above and below, the tap
    /// target is the whole row (spec: at least 44 px on touch screens).
    public float ruleHeight = 20f, ruleHitSlop = 12f;
    /// Font scale for bigger and smaller text.
    public float biggerScale = 1.25f, smallerScale = 0.85f;
    /// Extra pixels added to each gap between words, for fonts whose space is narrow.
    public float wordSpacing = 0f;
    /// Line thickness for rules and underlines.
    public float lineThickness = 1f;

    public WtiDocStyle() {
    }

    /// Derives every style from one base, tinting the ones a theme would give their own font.
    public WtiDocStyle(LabelStyle base) {
        text = base;
        bold = tinted(base, new Color(0f, 0f, 0f, 1f));
        italic = tinted(base, new Color(0.35f, 0.2f, 0.45f, 1f));
        boldItalic = tinted(base, new Color(0.25f, 0.1f, 0.35f, 1f));
        code = tinted(base, new Color(0.47f, 0.33f, 0.28f, 1f));
        link = tinted(base, new Color(0.08f, 0.4f, 0.75f, 1f));
        trigger = tinted(base, new Color(0.08f, 0.4f, 0.75f, 1f));
        triggerOpen = tinted(base, new Color(0.05f, 0.28f, 0.55f, 1f));
        marker = tinted(base, new Color(0.55f, 0.55f, 0.55f, 1f));
    }

    public WtiDocStyle(WtiDocStyle other) {
        text = other.text;
        bold = other.bold;
        italic = other.italic;
        boldItalic = other.boldItalic;
        code = other.code;
        link = other.link;
        trigger = other.trigger;
        triggerOpen = other.triggerOpen;
        marker = other.marker;
        rule = other.rule;
        closeGlyph = other.closeGlyph;
        bullet = other.bullet;
        indent = other.indent;
        rowGap = other.rowGap;
        sectionGap = other.sectionGap;
        ruleHeight = other.ruleHeight;
        ruleHitSlop = other.ruleHitSlop;
        biggerScale = other.biggerScale;
        smallerScale = other.smallerScale;
        lineThickness = other.lineThickness;
        wordSpacing = other.wordSpacing;
    }

    private static LabelStyle tinted(LabelStyle base, Color color) {
        final LabelStyle style = new LabelStyle(base);
        style.fontColor = color;
        return style;
    }
}
