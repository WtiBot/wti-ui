package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import net.wti.ui.demo.wtilang.live.model.WtiParserContextHelper;

import java.util.ArrayList;
import java.util.List;

/// Package-private wrapped line layout and exact glyph-width measurement engine for
/// {@link WtiFlowTextBlock}, preserving UTF-16 surrogate pairs and trailing spaces.
final class WtiFlowTextLayout {

    static final class VisualLine {
        final int startRel;
        final int endRel;
        final String displayText;
        final float width;

        VisualLine(int startRel, int endRel, String displayText, float width) {
            this.startRel = startRel;
            this.endRel = endRel;
            this.displayText = displayText;
            this.width = width;
        }
    }

    private final GlyphLayout measureLayout = new GlyphLayout();
    private float lastMeasureWidth = -1f;
    private List<VisualLine> visualLines = new ArrayList<VisualLine>();

    void invalidate() {
        lastMeasureWidth = -1f;
    }

    float getLastMeasureWidth() {
        return lastMeasureWidth;
    }

    List<VisualLine> getVisualLines() {
        return visualLines;
    }

    int getLineCount() {
        return Math.max(1, visualLines.size());
    }

    void ensureLayout(String text, float availableWidth, BitmapFont font) {
        final float available = Math.max(60f, availableWidth);
        if (lastMeasureWidth >= 0f && Math.abs(available - lastMeasureWidth) < 0.5f) {
            return;
        }
        lastMeasureWidth = available;
        visualLines = wrapText(text, available, font);
    }

    float lineHeight(BitmapFont font) {
        return Math.max(18f, font.getLineHeight() * 1.15f);
    }

    int hitTestOffset(
            String text,
            float localX,
            float localY,
            float widgetHeight,
            float padX,
            float padY,
            BitmapFont font) {
        final float lh = lineHeight(font);
        final float topY = widgetHeight - padY;
        int lineIdx = (int) ((topY - localY) / lh);
        lineIdx = Math.max(0, Math.min(lineIdx, visualLines.size() - 1));
        return offsetOnLineForX(text, visualLines.get(lineIdx), localX - padX, font);
    }

    int offsetOnLineForX(String text, VisualLine line, float x, BitmapFont font) {
        if (x <= 0f || line.startRel == line.endRel) {
            return line.startRel;
        }
        float prevWidth = 0f;
        int i = line.startRel;
        while (i < line.endRel) {
            final int next = Math.min(line.endRel, WtiParserContextHelper.stepCodePoint(text, i, 1));
            final float w = measurePrefix(font, text, line.startRel, next);
            if (x < (prevWidth + w) * 0.5f) {
                return i;
            }
            prevWidth = w;
            i = next;
        }
        return line.endRel;
    }

    float[] localCaretPosition(
            String text,
            int rel,
            float widgetHeight,
            float padX,
            float padY,
            BitmapFont font) {
        final int lineIdx = lineIndexForRelOffset(text, rel);
        final VisualLine line = visualLines.get(lineIdx);
        final float x = padX + measurePrefix(font, text, line.startRel, rel);
        final float y = widgetHeight - padY - (lineIdx + 1) * lineHeight(font);
        return new float[]{x, y};
    }

    int lineIndexForRelOffset(String text, int rel) {
        for (int i = 0; i < visualLines.size(); i++) {
            final VisualLine line = visualLines.get(i);
            final boolean last = i == visualLines.size() - 1;
            if (rel >= line.startRel && (rel < line.endRel || last)) {
                return i;
            }
            if (rel == line.endRel && !last && line.endRel < text.length()
                    && (text.charAt(line.endRel) == '\n' || text.charAt(line.endRel) == '\r')) {
                return i;
            }
        }
        return Math.max(0, visualLines.size() - 1);
    }

    float measurePrefix(BitmapFont font, String text, int startRel, int endRel) {
        if (endRel <= startRel) {
            return 0f;
        }
        return measureTextWidth(font, stripBareCarriageReturn(text.substring(startRel, endRel)));
    }

    /// Measures exact advance width including trailing spaces (`"x x" - "xx"` idiom).
    float measureTextWidth(BitmapFont font, String str) {
        if (str == null || str.isEmpty()) {
            return 0f;
        }
        if (str.charAt(str.length() - 1) == ' ') {
            measureLayout.setText(font, "x" + str + "x");
            final float wrapped = measureLayout.width;
            measureLayout.setText(font, "xx");
            return Math.max(0f, wrapped - measureLayout.width);
        }
        measureLayout.setText(font, str);
        return measureLayout.width;
    }

    static String stripBareCarriageReturn(String s) {
        return s.indexOf('\r') >= 0 ? s.replace("\r", "") : s;
    }

    private List<VisualLine> wrapText(String src, float maxWidth, BitmapFont font) {
        final List<VisualLine> out = new ArrayList<VisualLine>();
        final int n = src.length();
        if (n == 0) {
            out.add(new VisualLine(0, 0, "", 0f));
            return out;
        }
        int lineStart = 0;
        while (lineStart <= n) {
            int hardEnd = lineStart;
            while (hardEnd < n && src.charAt(hardEnd) != '\n' && src.charAt(hardEnd) != '\r') {
                hardEnd++;
            }
            if (lineStart == hardEnd) {
                out.add(new VisualLine(lineStart, lineStart, "", 0f));
            } else {
                int segStart = lineStart;
                while (segStart < hardEnd) {
                    int lastBreak = -1;
                    int pos = segStart;
                    while (pos < hardEnd) {
                        final int next = Math.min(hardEnd, WtiParserContextHelper.stepCodePoint(src, pos, 1));
                        final float w = measurePrefix(font, src, segStart, next);
                        if (w > maxWidth && pos > segStart) {
                            break;
                        }
                        if (src.charAt(pos) == ' ' || src.charAt(pos) == '\t') {
                            lastBreak = next;
                        }
                        pos = next;
                    }
                    final int segEnd;
                    if (pos < hardEnd && lastBreak > segStart) {
                        segEnd = lastBreak;
                    } else if (pos == segStart) {
                        segEnd = Math.min(hardEnd, WtiParserContextHelper.stepCodePoint(src, pos, 1));
                    } else {
                        segEnd = pos;
                    }
                    final String display = stripBareCarriageReturn(src.substring(segStart, segEnd));
                    out.add(new VisualLine(segStart, segEnd, display, measureTextWidth(font, display)));
                    segStart = segEnd;
                }
            }
            if (hardEnd >= n) {
                break;
            }
            if (src.charAt(hardEnd) == '\r' && hardEnd + 1 < n && src.charAt(hardEnd + 1) == '\n') {
                lineStart = hardEnd + 2;
            } else {
                lineStart = hardEnd + 1;
            }
            if (lineStart == n) {
                out.add(new VisualLine(n, n, "", 0f));
                break;
            }
        }
        return out;
    }
}
