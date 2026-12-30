package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import de.mocra.cy.lang.syntax.Diagnostic;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineLinkSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineStyleSpan;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiPinHealthScanner;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Auto-growing wrapped multi-line editable text block over {@link BitmapFont}.
///
/// Delegates line wrapping/measurement to {@link WtiFlowTextLayout} and pointer/keyboard
/// handling to {@link WtiFlowTextInputHandler}, keeping this widget focused on snapshot
/// sync, caret blink/beacon state, sizing, and drawing.
public final class WtiFlowTextBlock extends Widget {

    /// Stage-space anchor box for popover placement or ScrollPane caret reveal.
    public static final class StageAnchor {
        public final float x;
        public final float y;
        public final float lineHeight;

        public StageAnchor(float x, float y, float lineHeight) {
            this.x = x;
            this.y = y;
            this.lineHeight = lineHeight;
        }
    }

    /// Host callbacks for actions handled above the individual text block.
    public interface BlockCallbacks {
        void onSaveRequested();

        void onVisualLineCountChanged(WtiFlowTextBlock block, int visualLineCount);

        void onHorizontalCaretMoved();

        void onMoveToAdjacentBlock(WtiFlowTextBlock fromBlock, int deltaDir, float preferredLocalX);

        void onContextMenuRequested(float stageX, float stageY);

        void onFindRequested(boolean showReplace);

        void onRenameActiveSectionRequested();

        void onExtractToSectionAndRename();
    }

    private static final float PAD_X = 4f;
    private static final float PAD_Y = 3f;
    private static final float CARET_WIDTH = 2f;

    private final String blockKey;
    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final BlockCallbacks callbacks;
    private final WtiFlowTextLayout textLayout = new WtiFlowTextLayout();
    private final WtiFlowTextInputHandler inputHandler;
    private final Vector2 tmpVec = new Vector2();

    private int sourceStart;
    private int sourceEnd;
    private String text = "";
    private String placeholder = "";
    private int caretSourceOffset;
    private int selSourceStart;
    private int selSourceEnd;
    private boolean showCaret;
    private List<InlineStyleSpan> localStyles = Collections.emptyList();
    private List<Diagnostic> localDiagnostics = Collections.emptyList();
    private List<WtiPinHealthScanner.PinIssue> localPinIssues = Collections.emptyList();
    private float caretBeaconAlpha;
    private int lastReportedLineCount = -1;
    private float caretBlinkTimer;
    private boolean caretBlinkOn = true;

    public WtiFlowTextBlock(
            String blockKey,
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            BlockCallbacks callbacks) {
        this.blockKey = blockKey;
        this.session = session;
        this.theme = theme;
        this.callbacks = callbacks;
        this.inputHandler = new WtiFlowTextInputHandler(new WtiFlowTextInputHandler.Host() {
            @Override
            public void focusSelf() {
                final Stage stage = getStage();
                if (stage != null) {
                    stage.setKeyboardFocus(WtiFlowTextBlock.this);
                }
            }

            @Override
            public int getSourceStart() {
                return sourceStart;
            }

            @Override
            public int hitTestOffset(float localX, float localY) {
                ensureLayout();
                return textLayout.hitTestOffset(text, localX, localY, getHeight(), PAD_X, PAD_Y, theme.getBodyFont());
            }

            @Override
            public StageAnchor toStageAnchor(float localX, float localY) {
                tmpVec.set(localX, localY);
                localToStageCoordinates(tmpVec);
                return new StageAnchor(tmpVec.x, tmpVec.y, textLayout.lineHeight(theme.getBodyFont()));
            }

            @Override
            public StageAnchor getStageAnchorForSourceOffset(int sourceOffset) {
                return WtiFlowTextBlock.this.getStageAnchorForSourceOffset(sourceOffset);
            }

            @Override
            public void moveVertical(int deltaLine, boolean extend) {
                WtiFlowTextBlock.this.moveVertical(deltaLine, extend);
            }

            @Override
            public void jumpLineEdge(boolean end, boolean extend) {
                WtiFlowTextBlock.this.jumpLineEdge(end, extend);
            }
        }, session, callbacks);
        addListener(this.inputHandler);
    }

    public String getBlockKey() {
        return blockKey;
    }

    public int getSourceStart() {
        return sourceStart;
    }

    public int getSourceEnd() {
        return sourceEnd;
    }

    public int getVisualLineCount() {
        ensureLayout();
        return textLayout.getLineCount();
    }

    public void setPlaceholder(String placeholder) {
        this.placeholder = placeholder == null ? "" : placeholder;
    }

    public void triggerCaretBeacon() {
        this.caretBeaconAlpha = 1f;
    }

    /// Updates this block in place from the latest session snapshot without rebuilding actors.
    public void syncFromSnapshot(
            int newSourceStart,
            int newSourceEnd,
            String fullSource,
            int caretOffset,
            int selectionStart,
            int selectionEnd,
            List<InlineLinkSpan> allLinks,
            List<InlineStyleSpan> allStyles,
            List<Diagnostic> allDiagnostics) {
        syncFromSnapshot(newSourceStart, newSourceEnd, fullSource, caretOffset, selectionStart,
                selectionEnd, allLinks, allStyles, allDiagnostics, null);
    }

    public void syncFromSnapshot(
            int newSourceStart,
            int newSourceEnd,
            String fullSource,
            int caretOffset,
            int selectionStart,
            int selectionEnd,
            List<InlineLinkSpan> allLinks,
            List<InlineStyleSpan> allStyles,
            List<Diagnostic> allDiagnostics,
            List<WtiPinHealthScanner.PinIssue> allPinIssues) {
        final int safeStart = Math.max(0, Math.min(newSourceStart, fullSource.length()));
        final int safeEnd = Math.max(safeStart, Math.min(newSourceEnd, fullSource.length()));
        final String newText = fullSource.substring(safeStart, safeEnd);

        this.sourceStart = safeStart;
        this.sourceEnd = safeEnd;
        this.caretSourceOffset = caretOffset;
        this.selSourceStart = selectionStart;
        this.selSourceEnd = selectionEnd;
        this.showCaret = caretOffset >= safeStart && caretOffset <= safeEnd;

        final List<InlineStyleSpan> filteredStyles = new ArrayList<InlineStyleSpan>();
        if (allStyles != null) {
            for (int i = 0; i < allStyles.size(); i++) {
                final InlineStyleSpan span = allStyles.get(i);
                if (span.getStartOffset() < safeEnd && span.getEndOffset() > safeStart) {
                    filteredStyles.add(span);
                }
            }
        }
        this.localStyles = filteredStyles;

        final List<Diagnostic> filteredDiags = new ArrayList<Diagnostic>();
        if (allDiagnostics != null) {
            for (int i = 0; i < allDiagnostics.size(); i++) {
                final Diagnostic d = allDiagnostics.get(i);
                if (d.span().start() < safeEnd && d.span().end() > safeStart) {
                    filteredDiags.add(d);
                }
            }
        }
        this.localDiagnostics = filteredDiags;

        final List<WtiPinHealthScanner.PinIssue> filteredPins = new ArrayList<WtiPinHealthScanner.PinIssue>();
        if (allPinIssues != null) {
            for (int i = 0; i < allPinIssues.size(); i++) {
                final WtiPinHealthScanner.PinIssue p = allPinIssues.get(i);
                if (p.getStartOffset() < safeEnd && p.getEndOffset() > safeStart) {
                    filteredPins.add(p);
                }
            }
        }
        this.localPinIssues = filteredPins;

        final boolean textChanged = !newText.equals(this.text);
        this.text = newText;
        if (textChanged) {
            final int prevLineCount = textLayout.getVisualLines().size();
            textLayout.invalidate();
            ensureLayout();
            final int newLineCount = textLayout.getVisualLines().size();
            if (newLineCount != prevLineCount) {
                invalidateHierarchy();
            }
            if (newLineCount != lastReportedLineCount) {
                lastReportedLineCount = newLineCount;
                if (callbacks != null) {
                    callbacks.onVisualLineCountChanged(this, newLineCount);
                }
            }
        }
        caretBlinkTimer = 0f;
        caretBlinkOn = true;
    }

    @Override
    public float getPrefWidth() {
        return Math.max(120f, getWidth());
    }

    @Override
    public float getPrefHeight() {
        ensureLayout();
        final float lh = textLayout.lineHeight(theme.getBodyFont());
        return Math.max(lh + PAD_Y * 2f, textLayout.getVisualLines().size() * lh + PAD_Y * 2f);
    }

    @Override
    public void layout() {
        ensureLayout();
        final int count = textLayout.getLineCount();
        if (count != lastReportedLineCount && callbacks != null) {
            lastReportedLineCount = count;
            callbacks.onVisualLineCountChanged(this, count);
        }
    }

    @Override
    protected void sizeChanged() {
        super.sizeChanged();
        final int previousLineCount = textLayout.getLineCount();
        ensureLayout();
        if (textLayout.getLineCount() != previousLineCount) {
            // Scene2D tables measure height before assigning the new column width.
            // Re-measure the ancestors once the text has wrapped at its actual width.
            invalidateHierarchy();
        }
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        inputHandler.actLongPress(delta);
        if (caretBeaconAlpha > 0f && delta > 0f) {
            caretBeaconAlpha = Math.max(0f, caretBeaconAlpha - delta / 0.38f);
        }
        if (hasKeyboardFocus()) {
            caretBlinkTimer += delta;
            if (caretBlinkTimer >= 0.53f) {
                caretBlinkTimer = 0f;
                caretBlinkOn = !caretBlinkOn;
            }
        } else {
            caretBlinkOn = true;
            caretBlinkTimer = 0f;
        }
    }

    public StageAnchor getStageAnchorForSourceOffset(int sourceOffset) {
        ensureLayout();
        final int rel = Math.max(0, Math.min(sourceOffset - sourceStart, text.length()));
        final float[] local = textLayout.localCaretPosition(
                text, rel, getHeight(), PAD_X, PAD_Y, theme.getBodyFont());
        tmpVec.set(local[0], local[1]);
        localToStageCoordinates(tmpVec);
        return new StageAnchor(tmpVec.x, tmpVec.y, textLayout.lineHeight(theme.getBodyFont()));
    }

    public boolean hasKeyboardFocus() {
        final Stage stage = getStage();
        return stage != null && stage.getKeyboardFocus() == this;
    }

    public void focusLineAtPreferredX(boolean fromTop, float preferredLocalX) {
        ensureLayout();
        final List<WtiFlowTextLayout.VisualLine> lines = textLayout.getVisualLines();
        final int lineIdx = fromTop ? 0 : Math.max(0, lines.size() - 1);
        final int rel = textLayout.offsetOnLineForX(text, lines.get(lineIdx), preferredLocalX, theme.getBodyFont());
        session.setCaret(sourceStart + rel, false);
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        validate();
        ensureLayout();
        final BitmapFont font = theme.getBodyFont();
        final float lh = textLayout.lineHeight(font);
        final float baseX = getX() + PAD_X;
        final float topY = getY() + getHeight() - PAD_Y;
        final Color prevColor = batch.getColor();
        final Color fontPrev = font.getColor();
        final List<WtiFlowTextLayout.VisualLine> lines = textLayout.getVisualLines();

        final int localSelStart = Math.max(0, selSourceStart - sourceStart);
        final int localSelEnd = Math.min(text.length(), selSourceEnd - sourceStart);
        if (selSourceEnd > selSourceStart && localSelEnd > localSelStart && theme.getSelectionDrawable() != null) {
            batch.setColor(1f, 1f, 1f, parentAlpha);
            for (int i = 0; i < lines.size(); i++) {
                final WtiFlowTextLayout.VisualLine line = lines.get(i);
                final int s = Math.max(localSelStart, line.startRel);
                final int e = Math.min(localSelEnd, line.endRel);
                if (e > s) {
                    final float x0 = baseX + textLayout.measurePrefix(font, text, line.startRel, s);
                    final float x1 = baseX + textLayout.measurePrefix(font, text, line.startRel, e);
                    theme.getSelectionDrawable().draw(batch, x0, topY - (i + 1) * lh, Math.max(2f, x1 - x0), lh);
                }
            }
        }

        if (showCaret && caretBeaconAlpha > 0.01f && theme.getCaretBeaconDrawable() != null) {
            final int rel = Math.max(0, Math.min(caretSourceOffset - sourceStart, text.length()));
            final int lineIdx = textLayout.lineIndexForRelOffset(text, rel);
            batch.setColor(1f, 1f, 1f, caretBeaconAlpha * parentAlpha);
            theme.getCaretBeaconDrawable().draw(batch, getX(), topY - (lineIdx + 1) * lh, getWidth(), lh);
        }

        batch.setColor(prevColor);
        if (text.isEmpty() && !placeholder.isEmpty()) {
            final Color p = theme.getPlaceholderInk();
            font.setColor(p.r, p.g, p.b, p.a * parentAlpha);
            font.draw(batch, placeholder, baseX, topY - font.getData().descent * 0.25f);
        } else {
            final WtiStyledRunPainter.WidthMeasurer measurer = new WtiStyledRunPainter.WidthMeasurer() {
                @Override
                public float measure(int startRel, int endRel) {
                    return textLayout.measurePrefix(font, text, startRel, endRel);
                }
            };
            for (int i = 0; i < lines.size(); i++) {
                final WtiFlowTextLayout.VisualLine line = lines.get(i);
                final float drawY = topY - i * lh;
                WtiStyledRunPainter.drawStyledLine(
                        batch, font, theme, text, sourceStart,
                        line.startRel, line.endRel, baseX, drawY, lh, parentAlpha, localStyles, measurer);
                WtiStyledRunPainter.drawDiagnosticUnderlines(
                        batch, theme, sourceStart,
                        line.startRel, line.endRel, baseX, drawY, lh, parentAlpha, localDiagnostics, measurer);
                WtiStyledRunPainter.drawPinIssueUnderlines(
                        batch, theme, sourceStart,
                        line.startRel, line.endRel, baseX, drawY, lh, parentAlpha, localPinIssues, measurer);
            }
        }

        if (showCaret && hasKeyboardFocus() && caretBlinkOn && theme.getCaretDrawable() != null) {
            final int rel = Math.max(0, Math.min(caretSourceOffset - sourceStart, text.length()));
            final float[] pos = textLayout.localCaretPosition(text, rel, getHeight(), PAD_X, PAD_Y, font);
            batch.setColor(1f, 1f, 1f, parentAlpha);
            theme.getCaretDrawable().draw(batch, getX() + pos[0], getY() + pos[1], CARET_WIDTH, lh);
        }

        font.setColor(fontPrev);
        batch.setColor(prevColor);
    }

    private void moveVertical(int deltaLine, boolean extend) {
        ensureLayout();
        final List<WtiFlowTextLayout.VisualLine> lines = textLayout.getVisualLines();
        final int rel = Math.max(0, Math.min(caretSourceOffset - sourceStart, text.length()));
        final int lineIdx = textLayout.lineIndexForRelOffset(text, rel);
        final float targetX = textLayout.measurePrefix(theme.getBodyFont(), text, lines.get(lineIdx).startRel, rel);
        final int targetLineIdx = lineIdx + deltaLine;
        if (targetLineIdx < 0) {
            session.moveCaret(WtiLiveEditorSession.Direction.UP, extend);
            if (session.getSnapshot().getCaretOffset() == caretSourceOffset && callbacks != null) {
                callbacks.onMoveToAdjacentBlock(this, -1, targetX);
            }
            return;
        }
        if (targetLineIdx >= lines.size()) {
            session.moveCaret(WtiLiveEditorSession.Direction.DOWN, extend);
            if (session.getSnapshot().getCaretOffset() == caretSourceOffset && callbacks != null) {
                callbacks.onMoveToAdjacentBlock(this, 1, targetX);
            }
            return;
        }
        final int destRel = textLayout.offsetOnLineForX(text, lines.get(targetLineIdx), targetX, theme.getBodyFont());
        session.setCaret(sourceStart + destRel, extend);
    }

    private void jumpLineEdge(boolean end, boolean extend) {
        ensureLayout();
        final int rel = Math.max(0, Math.min(caretSourceOffset - sourceStart, text.length()));
        final WtiFlowTextLayout.VisualLine line =
                textLayout.getVisualLines().get(textLayout.lineIndexForRelOffset(text, rel));
        session.setCaret(sourceStart + (end ? line.endRel : line.startRel), extend);
    }

    private void ensureLayout() {
        textLayout.ensureLayout(text, getWidth() - PAD_X * 2f, theme.getBodyFont());
    }
}
