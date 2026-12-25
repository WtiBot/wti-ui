package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import de.mocra.cy.lang.syntax.Diagnostic;
import de.mocra.cy.lang.syntax.TextSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineStyleSpan;
import net.wti.ui.demo.wtilang.live.model.WtiPinHealthScanner;

import java.util.List;

/// Zero-width-drift syntax painter for {@link WtiFlowTextBlock}.
///
/// Uses the exact same {@link BitmapFont} metrics for every run so caret X/Y positions
/// and hit-testing remain pixel-exact while tinting links (with crisp 1px underline),
/// code pills, `@references`, `# headings`, and muted format marks.
final class WtiStyledRunPainter {

    interface WidthMeasurer {
        float measure(int startRel, int endRel);
    }

    private WtiStyledRunPainter() {
    }

    static void drawStyledLine(
            Batch batch,
            BitmapFont font,
            WtiLiveEditorTheme theme,
            String fullBlockText,
            int blockSourceStart,
            int lineStartRel,
            int lineEndRel,
            float baseX,
            float drawY,
            float lineHeight,
            float parentAlpha,
            List<InlineStyleSpan> localStyles,
            WidthMeasurer measurer) {
        if (lineEndRel <= lineStartRel) {
            return;
        }
        if (localStyles == null || localStyles.isEmpty()) {
            final Color ink = theme.getTextInk();
            font.setColor(ink.r, ink.g, ink.b, ink.a * parentAlpha);
            font.draw(batch, stripBareCr(fullBlockText.substring(lineStartRel, lineEndRel)), baseX, drawY);
            return;
        }

        // 1. Background pills for code spans and cited quotes first.
        batch.setColor(1f, 1f, 1f, parentAlpha);
        for (int i = 0; i < localStyles.size(); i++) {
            final InlineStyleSpan s = localStyles.get(i);
            final com.badlogic.gdx.scenes.scene2d.utils.Drawable pill;
            if (s.getKind() == InlineStyleSpan.Kind.CODE) {
                pill = theme.getCodePillBg();
            } else if (s.getKind() == InlineStyleSpan.Kind.CITATION_QUOTE) {
                pill = theme.getCitationQuoteBg();
            } else {
                continue;
            }
            if (pill == null) {
                continue;
            }
            final int rs = Math.max(lineStartRel, s.getStartOffset() - blockSourceStart);
            final int re = Math.min(lineEndRel, s.getEndOffset() - blockSourceStart);
            if (re > rs) {
                final float x0 = baseX + measurer.measure(lineStartRel, rs);
                final float x1 = baseX + measurer.measure(lineStartRel, re);
                pill.draw(batch, x0 - 1f, drawY - lineHeight + 2f, Math.max(2f, x1 - x0 + 2f), lineHeight - 2f);
            }
        }

        // 2. Partition the line into contiguous colored runs without changing glyph spacing.
        int cursor = lineStartRel;
        while (cursor < lineEndRel) {
            final InlineStyleSpan.Kind kind = styleAt(localStyles, blockSourceStart + cursor);
            int next = cursor + 1;
            while (next < lineEndRel && styleAt(localStyles, blockSourceStart + next) == kind) {
                next++;
            }
            final float xOffset = measurer.measure(lineStartRel, cursor);
            final String slice = stripBareCr(fullBlockText.substring(cursor, next));
            if (!slice.isEmpty()) {
                final Color c = colorFor(theme, kind);
                font.setColor(c.r, c.g, c.b, c.a * parentAlpha);
                font.draw(batch, slice, baseX + xOffset, drawY);
            }
            // Crisp 1px underline under links and external URLs.
            if ((kind == InlineStyleSpan.Kind.LINK || kind == InlineStyleSpan.Kind.EXTERNAL_URL)
                    && theme.getLinkUnderlineDrawable() != null) {
                final float x1 = measurer.measure(lineStartRel, next);
                batch.setColor(1f, 1f, 1f, parentAlpha);
                theme.getLinkUnderlineDrawable().draw(
                        batch,
                        baseX + xOffset,
                        drawY - lineHeight + 2f,
                        Math.max(2f, x1 - xOffset),
                        1.5f);
            }
            cursor = next;
        }
    }

    static void drawDiagnosticUnderlines(
            Batch batch,
            WtiLiveEditorTheme theme,
            int blockSourceStart,
            int lineStartRel,
            int lineEndRel,
            float baseX,
            float drawY,
            float lineHeight,
            float parentAlpha,
            List<Diagnostic> localDiagnostics,
            WidthMeasurer measurer) {
        if (localDiagnostics == null || localDiagnostics.isEmpty()
                || theme.getDiagnosticUnderlineDrawable() == null) {
            return;
        }
        batch.setColor(1f, 1f, 1f, parentAlpha);
        for (int i = 0; i < localDiagnostics.size(); i++) {
            final TextSpan span = localDiagnostics.get(i).span();
            final int ds = Math.max(lineStartRel, span.start() - blockSourceStart);
            final int de = Math.min(lineEndRel, span.end() - blockSourceStart);
            if (de > ds) {
                final float x0 = baseX + measurer.measure(lineStartRel, ds);
                final float x1 = baseX + measurer.measure(lineStartRel, de);
                theme.getDiagnosticUnderlineDrawable().draw(
                        batch,
                        x0,
                        drawY - lineHeight + 1f,
                        Math.max(6f, x1 - x0),
                        2f);
            }
        }
    }

    static void drawPinIssueUnderlines(
            Batch batch,
            WtiLiveEditorTheme theme,
            int blockSourceStart,
            int lineStartRel,
            int lineEndRel,
            float baseX,
            float drawY,
            float lineHeight,
            float parentAlpha,
            List<WtiPinHealthScanner.PinIssue> localPinIssues,
            WidthMeasurer measurer) {
        if (localPinIssues == null || localPinIssues.isEmpty()
                || theme.getPinIssueUnderlineDrawable() == null) {
            return;
        }
        batch.setColor(1f, 1f, 1f, parentAlpha);
        for (int i = 0; i < localPinIssues.size(); i++) {
            final WtiPinHealthScanner.PinIssue issue = localPinIssues.get(i);
            final int ps = Math.max(lineStartRel, issue.getStartOffset() - blockSourceStart);
            final int pe = Math.min(lineEndRel, issue.getEndOffset() - blockSourceStart);
            if (pe > ps) {
                final float x0 = baseX + measurer.measure(lineStartRel, ps);
                final float x1 = baseX + measurer.measure(lineStartRel, pe);
                theme.getPinIssueUnderlineDrawable().draw(
                        batch,
                        x0,
                        drawY - lineHeight + 0.5f,
                        Math.max(6f, x1 - x0),
                        2f);
            }
        }
    }

    private static InlineStyleSpan.Kind styleAt(List<InlineStyleSpan> styles, int sourceOffset) {
        InlineStyleSpan.Kind best = null;
        for (int i = 0; i < styles.size(); i++) {
            final InlineStyleSpan s = styles.get(i);
            if (sourceOffset >= s.getStartOffset() && sourceOffset < s.getEndOffset()) {
                if (best == null || priority(s.getKind()) > priority(best)) {
                    best = s.getKind();
                }
            }
        }
        return best;
    }

    private static int priority(InlineStyleSpan.Kind kind) {
        switch (kind) {
            case CODE:
                return 5;
            case EXTERNAL_URL:
            case LINK:
                return 4;
            case REFERENCE:
            case CITATION_QUOTE:
                return 3;
            case FORMAT_MARK:
                return 2;
            case HEADING:
                return 1;
            default:
                return 0;
        }
    }

    private static Color colorFor(WtiLiveEditorTheme theme, InlineStyleSpan.Kind kind) {
        if (kind == null) {
            return theme.getTextInk();
        }
        switch (kind) {
            case LINK:
                return theme.getLinkInk();
            case EXTERNAL_URL:
                return theme.getExternalLinkInk();
            case CODE:
                return theme.getCodeInk();
            case REFERENCE:
                return theme.getReferenceInk();
            case CITATION_QUOTE:
                return theme.getCitationQuoteInk();
            case HEADING:
                return theme.getHeadingInk();
            case FORMAT_MARK:
                return theme.getFormatMarkInk();
            default:
                return theme.getTextInk();
        }
    }

    private static String stripBareCr(String s) {
        return s.indexOf('\r') >= 0 ? s.replace("\r", "") : s;
    }
}
