package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.BitmapFont;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Widget;
import de.mocra.cy.lang.syntax.Diagnostic;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineLinkSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.InlineStyleSpan;
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiParserContextHelper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Auto-growing wrapped multi-line editable text block over {@link BitmapFont} + {@link GlyphLayout}.
///
/// Updates height and calls {@code invalidateHierarchy()} only when the wrapped visual line
/// count changes, exposes exact stage coordinates for any UTF-16 source offset, handles
/// trailing-space advances (`"x x" - "xx"`), skips bare `\r`, and keeps UTF-16 surrogate
/// pairs intact during caret movement and hit-testing.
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

        void onMoveToAdjacentBlock(WtiFlowTextBlock fromBlock, int deltaDir, float preferredLocalX);

        void onContextMenuRequested(float stageX, float stageY);

        void onFindRequested(boolean showReplace);

        void onRenameActiveSectionRequested();

        void onExtractToSectionAndRename();
    }

    private static final class VisualLine {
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

    private static final float PAD_X = 4f;
    private static final float PAD_Y = 3f;
    private static final float CARET_WIDTH = 2f;

    private final String blockKey;
    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final BlockCallbacks callbacks;
    private final GlyphLayout measureLayout = new GlyphLayout();
    private final Vector2 tmpVec = new Vector2();

    private int sourceStart;
    private int sourceEnd;
    private String text = "";
    private String placeholder = "";
    private int caretSourceOffset;
    private int selSourceStart;
    private int selSourceEnd;
    private boolean showCaret;
    private List<InlineLinkSpan> localLinks = Collections.emptyList();
    private List<InlineStyleSpan> localStyles = Collections.emptyList();
    private List<Diagnostic> localDiagnostics = Collections.emptyList();
    private float caretBeaconAlpha;

    private float lastMeasureWidth = -1f;
    private List<VisualLine> visualLines = new ArrayList<VisualLine>();
    private int lastReportedLineCount = -1;
    private float caretBlinkTimer;
    private boolean caretBlinkOn = true;

    // Multi-click & 500ms touch long-press state
    private long lastClickTimeMs;
    private int lastClickCount;
    private int lastClickSourceOffset = -1;
    private boolean longPressPending;
    private float longPressElapsed;
    private float longPressDownX;
    private float longPressDownY;
    private float longPressStageX;
    private float longPressStageY;

    public WtiFlowTextBlock(
            String blockKey,
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            BlockCallbacks callbacks) {
        this.blockKey = blockKey;
        this.session = session;
        this.theme = theme;
        this.callbacks = callbacks;
        installListeners();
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
        return Math.max(1, visualLines.size());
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
        final int safeStart = Math.max(0, Math.min(newSourceStart, fullSource.length()));
        final int safeEnd = Math.max(safeStart, Math.min(newSourceEnd, fullSource.length()));
        final String newText = fullSource.substring(safeStart, safeEnd);

        this.sourceStart = safeStart;
        this.sourceEnd = safeEnd;
        this.caretSourceOffset = caretOffset;
        this.selSourceStart = selectionStart;
        this.selSourceEnd = selectionEnd;
        this.showCaret = caretOffset >= safeStart && caretOffset <= safeEnd;

        final List<InlineLinkSpan> filtered = new ArrayList<InlineLinkSpan>();
        if (allLinks != null) {
            for (int i = 0; i < allLinks.size(); i++) {
                final InlineLinkSpan span = allLinks.get(i);
                if (span.getStartOffset() < safeEnd && span.getEndOffset() > safeStart) {
                    filtered.add(span);
                }
            }
        }
        this.localLinks = filtered;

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

        final boolean textChanged = !newText.equals(this.text);
        this.text = newText;
        if (textChanged) {
            final int prevLineCount = visualLines.size();
            lastMeasureWidth = -1f;
            ensureLayout();
            final int newLineCount = visualLines.size();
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
        final float lineHeight = lineHeight();
        return Math.max(lineHeight + PAD_Y * 2f, visualLines.size() * lineHeight + PAD_Y * 2f);
    }

    @Override
    public void layout() {
        final float prevWidth = lastMeasureWidth;
        ensureLayout();
        if (prevWidth >= 0f && Math.abs(getWidth() - prevWidth) > 0.5f && callbacks != null) {
            final int count = visualLines.size();
            if (count != lastReportedLineCount) {
                lastReportedLineCount = count;
                callbacks.onVisualLineCountChanged(this, count);
            }
        }
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        if (longPressPending) {
            longPressElapsed += delta;
            if (longPressElapsed >= 0.50f) {
                longPressPending = false;
                if (callbacks != null) {
                    callbacks.onContextMenuRequested(longPressStageX, longPressStageY);
                }
            }
        }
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

    /// Computes exact stage coordinates for a UTF-16 offset clamped to this block.
    public StageAnchor getStageAnchorForSourceOffset(int sourceOffset) {
        ensureLayout();
        final int rel = Math.max(0, Math.min(sourceOffset - sourceStart, text.length()));
        final float[] local = localCaretPosition(rel);
        tmpVec.set(local[0], local[1]);
        localToStageCoordinates(tmpVec);
        return new StageAnchor(tmpVec.x, tmpVec.y, lineHeight());
    }

    public boolean hasKeyboardFocus() {
        final Stage stage = getStage();
        return stage != null && stage.getKeyboardFocus() == this;
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        validate();
        ensureLayout();
        final BitmapFont font = theme.getBodyFont();
        final float lineHeight = lineHeight();
        final float baseX = getX() + PAD_X;
        final float topY = getY() + getHeight() - PAD_Y;
        final Color prevColor = batch.getColor();
        final Color fontPrev = font.getColor();

        // 1. Selection highlight
        final int localSelStart = Math.max(0, selSourceStart - sourceStart);
        final int localSelEnd = Math.min(text.length(), selSourceEnd - sourceStart);
        if (selSourceEnd > selSourceStart && localSelEnd > localSelStart && theme.getSelectionDrawable() != null) {
            batch.setColor(1f, 1f, 1f, parentAlpha);
            for (int i = 0; i < visualLines.size(); i++) {
                final VisualLine line = visualLines.get(i);
                final int s = Math.max(localSelStart, line.startRel);
                final int e = Math.min(localSelEnd, line.endRel);
                if (e > s) {
                    final float x0 = baseX + measurePrefix(font, line.startRel, s);
                    final float x1 = baseX + measurePrefix(font, line.startRel, e);
                    final float y = topY - (i + 1) * lineHeight;
                    theme.getSelectionDrawable().draw(batch, x0, y, Math.max(2f, x1 - x0), lineHeight);
                }
            }
        }

        // 1.5 Exit-caret beacon pulse (helps eye track landing spot after exiting tall section)
        if (showCaret && caretBeaconAlpha > 0.01f && theme.getCaretBeaconDrawable() != null) {
            final int rel = Math.max(0, Math.min(caretSourceOffset - sourceStart, text.length()));
            final int lineIdx = lineIndexForRelOffset(rel);
            final float by = topY - (lineIdx + 1) * lineHeight;
            batch.setColor(1f, 1f, 1f, caretBeaconAlpha * parentAlpha);
            theme.getCaretBeaconDrawable().draw(batch, getX(), by, getWidth(), lineHeight);
        }

        // 2. Styled text runs (zero-width-drift syntax tinting + code pills + link/diagnostic underlines)
        batch.setColor(prevColor);
        if (text.isEmpty() && !placeholder.isEmpty()) {
            final Color p = theme.getPlaceholderInk();
            font.setColor(p.r, p.g, p.b, p.a * parentAlpha);
            font.draw(batch, placeholder, baseX, topY - font.getData().descent * 0.25f);
        } else {
            final WtiStyledRunPainter.WidthMeasurer measurer = new WtiStyledRunPainter.WidthMeasurer() {
                @Override
                public float measure(int startRel, int endRel) {
                    return measurePrefix(font, startRel, endRel);
                }
            };
            for (int i = 0; i < visualLines.size(); i++) {
                final VisualLine line = visualLines.get(i);
                final float drawY = topY - i * lineHeight;
                WtiStyledRunPainter.drawStyledLine(
                        batch,
                        font,
                        theme,
                        text,
                        sourceStart,
                        line.startRel,
                        line.endRel,
                        baseX,
                        drawY,
                        lineHeight,
                        parentAlpha,
                        localStyles,
                        measurer);
                WtiStyledRunPainter.drawDiagnosticUnderlines(
                        batch,
                        theme,
                        sourceStart,
                        line.startRel,
                        line.endRel,
                        baseX,
                        drawY,
                        lineHeight,
                        parentAlpha,
                        localDiagnostics,
                        measurer);
            }
        }

        // 4. Caret bar
        if (showCaret && hasKeyboardFocus() && caretBlinkOn && theme.getCaretDrawable() != null) {
            final int rel = Math.max(0, Math.min(caretSourceOffset - sourceStart, text.length()));
            final float[] pos = localCaretPosition(rel);
            batch.setColor(1f, 1f, 1f, parentAlpha);
            theme.getCaretDrawable().draw(
                    batch,
                    getX() + pos[0],
                    getY() + pos[1],
                    CARET_WIDTH,
                    lineHeight);
        }

        font.setColor(fontPrev);
        batch.setColor(prevColor);
    }

    private void installListeners() {
        addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                final Stage stage = getStage();
                if (event.getButton() == Input.Buttons.RIGHT) {
                    if (stage != null) {
                        stage.setKeyboardFocus(WtiFlowTextBlock.this);
                    }
                    final int rel = hitTestOffset(x, y);
                    final int offset = sourceStart + rel;
                    final int selStart = session.getSnapshot().getSelectionStart();
                    final int selEnd = session.getSnapshot().getSelectionEnd();
                    if (!(offset >= selStart && offset <= selEnd && selEnd > selStart)) {
                        session.setCaret(offset, false);
                    }
                    tmpVec.set(x, y);
                    localToStageCoordinates(tmpVec);
                    if (callbacks != null) {
                        callbacks.onContextMenuRequested(tmpVec.x, tmpVec.y);
                    }
                    return true;
                }
                if (event.getButton() != Input.Buttons.LEFT) {
                    return false;
                }
                if (stage != null) {
                    stage.setKeyboardFocus(WtiFlowTextBlock.this);
                }
                final int rel = hitTestOffset(x, y);
                final int offset = sourceStart + rel;
                final boolean shift = isShiftDown();

                // Arm 500ms touch long-press context menu.
                longPressPending = true;
                longPressElapsed = 0f;
                longPressDownX = x;
                longPressDownY = y;
                tmpVec.set(x, y);
                localToStageCoordinates(tmpVec);
                longPressStageX = tmpVec.x;
                longPressStageY = tmpVec.y;

                // Double-click selects word; triple-click selects line.
                final long now = System.currentTimeMillis();
                if (!shift && lastClickSourceOffset == offset && (now - lastClickTimeMs) <= 380L) {
                    lastClickCount = Math.min(3, lastClickCount + 1);
                } else {
                    lastClickCount = 1;
                }
                lastClickTimeMs = now;
                lastClickSourceOffset = offset;
                if (lastClickCount == 2) {
                    session.selectWordAt(offset);
                } else if (lastClickCount == 3) {
                    session.selectLineAt(offset);
                } else {
                    session.setCaret(offset, shift);
                }
                return true;
            }

            @Override
            public void touchDragged(InputEvent event, float x, float y, int pointer) {
                if (longPressPending && (Math.abs(x - longPressDownX) > 8f || Math.abs(y - longPressDownY) > 8f)) {
                    longPressPending = false;
                }
                if (lastClickCount == 1) {
                    final int rel = hitTestOffset(x, y);
                    session.setCaret(sourceStart + rel, true);
                }
            }

            @Override
            public void touchUp(InputEvent event, float x, float y, int pointer, int button) {
                longPressPending = false;
            }

            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                final boolean ctrl = isCtrlOrCmdDown();
                final boolean alt = isAltDown();
                final boolean shift = isShiftDown();

                // Keyboard-only embed mode switching inside an open Section Editor (Alt+1..4).
                if (alt && !ctrl) {
                    if (keycode == Input.Keys.NUM_1) {
                        return session.changeActiveEmbedVariant(WtiEmbedVariant.SEPARATE_LARGE);
                    }
                    if (keycode == Input.Keys.NUM_2) {
                        return session.changeActiveEmbedVariant(WtiEmbedVariant.SEPARATE_SMALL);
                    }
                    if (keycode == Input.Keys.NUM_3) {
                        return session.changeActiveEmbedVariant(WtiEmbedVariant.INLINE_LARGE);
                    }
                    if (keycode == Input.Keys.NUM_4) {
                        return session.changeActiveEmbedVariant(WtiEmbedVariant.INLINE_SMALL);
                    }
                }

                if (ctrl && keycode == Input.Keys.SPACE) {
                    if (session.engageLinkPopover(false)) {
                        return true;
                    }
                    return session.engageCitationAtCaret();
                }
                if (ctrl && keycode == Input.Keys.B) {
                    session.wrapSelection("*", "*");
                    return true;
                }
                if (ctrl && keycode == Input.Keys.I) {
                    session.wrapSelection("_", "_");
                    return true;
                }
                if (ctrl && keycode == Input.Keys.U) {
                    session.wrapSelection("__", "__");
                    return true;
                }
                if (ctrl && shift && keycode == Input.Keys.E) {
                    if (callbacks != null) {
                        callbacks.onExtractToSectionAndRename();
                    }
                    return true;
                }
                if (ctrl && shift && keycode == Input.Keys.R) {
                    session.toggleReadOnly();
                    return true;
                }
                if (ctrl && keycode == Input.Keys.K) {
                    session.wrapSelectionAsLink();
                    return true;
                }
                if (ctrl && shift && keycode == Input.Keys.C) {
                    session.wrapSelection("`", "`");
                    return true;
                }
                if (ctrl && keycode == Input.Keys.F) {
                    if (callbacks != null) {
                        callbacks.onFindRequested(false);
                    }
                    return true;
                }
                if (ctrl && keycode == Input.Keys.H) {
                    if (callbacks != null) {
                        callbacks.onFindRequested(true);
                    }
                    return true;
                }
                if (keycode == Input.Keys.F2) {
                    if (callbacks != null) {
                        callbacks.onRenameActiveSectionRequested();
                    }
                    return true;
                }
                if (ctrl && keycode == Input.Keys.S) {
                    if (callbacks != null) {
                        callbacks.onSaveRequested();
                    }
                    return true;
                }
                if (ctrl && keycode == Input.Keys.Z) {
                    if (shift) {
                        session.redo();
                    } else {
                        session.undo();
                    }
                    return true;
                }
                if (ctrl && keycode == Input.Keys.Y) {
                    session.redo();
                    return true;
                }
                if (ctrl && keycode == Input.Keys.A) {
                    session.selectAll();
                    return true;
                }
                if (ctrl && keycode == Input.Keys.V) {
                    if (Gdx.app != null && Gdx.app.getClipboard() != null) {
                        final String clip = Gdx.app.getClipboard().getContents();
                        if (clip != null && !clip.isEmpty()) {
                            session.paste(clip);
                        }
                    }
                    return true;
                }
                if (ctrl && keycode == Input.Keys.C) {
                    final String sel = session.getSelectedText();
                    if (!sel.isEmpty() && Gdx.app != null && Gdx.app.getClipboard() != null) {
                        Gdx.app.getClipboard().setContents(sel);
                    }
                    return true;
                }
                if (ctrl && keycode == Input.Keys.X) {
                    final String sel = session.getSelectedText();
                    if (!sel.isEmpty() && Gdx.app != null && Gdx.app.getClipboard() != null) {
                        Gdx.app.getClipboard().setContents(sel);
                        session.backspace();
                    }
                    return true;
                }

                // Inline target completion (`[label](query|`): navigate & commit without stealing focus!
                if (session.isInlineTargetMode()) {
                    if (keycode == Input.Keys.DOWN) {
                        return session.stepInlineSuggestion(1);
                    }
                    if (keycode == Input.Keys.UP) {
                        return session.stepInlineSuggestion(-1);
                    }
                    if (keycode == Input.Keys.TAB || keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                        return session.commitInlineSuggestion();
                    }
                }

                // Live citation picker (`@person` / `@person: query`): navigate & commit without stealing focus!
                if (session.isCitationPickerActive()) {
                    if (keycode == Input.Keys.DOWN) {
                        return session.stepCitationSuggestion(1);
                    }
                    if (keycode == Input.Keys.UP) {
                        return session.stepCitationSuggestion(-1);
                    }
                    if (keycode == Input.Keys.TAB || keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                        return session.commitCitationSelection();
                    }
                }

                if (keycode == Input.Keys.MENU || (shift && keycode == Input.Keys.F10)) {
                    if (callbacks != null) {
                        final StageAnchor anchor = getStageAnchorForSourceOffset(session.getSnapshot().getCaretOffset());
                        callbacks.onContextMenuRequested(anchor.x, anchor.y);
                    }
                    return true;
                }
                if (keycode == Input.Keys.TAB) {
                    return session.engageLinkPopover(true);
                }
                if (keycode == Input.Keys.ESCAPE) {
                    return session.escape();
                }
                if (keycode == Input.Keys.BACKSPACE) {
                    if (ctrl) {
                        session.deleteWordBackward();
                    } else {
                        session.backspace();
                    }
                    return true;
                }
                if (keycode == Input.Keys.FORWARD_DEL) {
                    if (ctrl) {
                        session.deleteWordForward();
                    } else {
                        session.deleteForward();
                    }
                    return true;
                }
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    session.insertNewline();
                    return true;
                }
                if (keycode == Input.Keys.LEFT) {
                    if (ctrl) {
                        session.moveCaretByWord(-1, shift);
                    } else {
                        session.moveCaret(WtiLiveEditorSession.Direction.LEFT, shift);
                    }
                    return true;
                }
                if (keycode == Input.Keys.RIGHT) {
                    if (ctrl) {
                        session.moveCaretByWord(1, shift);
                    } else {
                        session.moveCaret(WtiLiveEditorSession.Direction.RIGHT, shift);
                    }
                    return true;
                }
                if (keycode == Input.Keys.UP) {
                    moveVertical(-1, shift);
                    return true;
                }
                if (keycode == Input.Keys.DOWN) {
                    moveVertical(1, shift);
                    return true;
                }
                if (keycode == Input.Keys.HOME) {
                    if (ctrl) {
                        session.setCaret(0, shift);
                    } else {
                        jumpLineEdge(false, shift);
                    }
                    return true;
                }
                if (keycode == Input.Keys.END) {
                    if (ctrl) {
                        session.setCaret(session.getSource().length(), shift);
                    } else {
                        jumpLineEdge(true, shift);
                    }
                    return true;
                }
                return false;
            }

            @Override
            public boolean keyTyped(InputEvent event, char character) {
                if (isCtrlOrCmdDown() || isAltDown()) {
                    return false;
                }
                if (character == '\t' || character == '\r' || character == '\n'
                        || character == '\b' || character == 127 || character == 27) {
                    return false;
                }
                if (character < 32) {
                    return false;
                }
                session.typeChar(character);
                return true;
            }
        });
    }

    private void moveVertical(int deltaLine, boolean extend) {
        ensureLayout();
        final int rel = Math.max(0, Math.min(caretSourceOffset - sourceStart, text.length()));
        final int lineIdx = lineIndexForRelOffset(rel);
        final float targetX = measurePrefix(theme.getBodyFont(), visualLines.get(lineIdx).startRel, rel);
        final int targetLineIdx = lineIdx + deltaLine;
        if (targetLineIdx < 0) {
            session.moveCaret(WtiLiveEditorSession.Direction.UP, extend);
            if (session.getSnapshot().getCaretOffset() == caretSourceOffset && callbacks != null) {
                callbacks.onMoveToAdjacentBlock(this, -1, targetX);
            }
            return;
        }
        if (targetLineIdx >= visualLines.size()) {
            session.moveCaret(WtiLiveEditorSession.Direction.DOWN, extend);
            if (session.getSnapshot().getCaretOffset() == caretSourceOffset && callbacks != null) {
                callbacks.onMoveToAdjacentBlock(this, 1, targetX);
            }
            return;
        }
        final VisualLine dest = visualLines.get(targetLineIdx);
        final int destRel = offsetOnLineForX(dest, targetX);
        session.setCaret(sourceStart + destRel, extend);
    }

    public void focusLineAtPreferredX(boolean fromTop, float preferredLocalX) {
        ensureLayout();
        final int lineIdx = fromTop ? 0 : Math.max(0, visualLines.size() - 1);
        final VisualLine line = visualLines.get(lineIdx);
        final int rel = offsetOnLineForX(line, preferredLocalX);
        session.setCaret(sourceStart + rel, false);
    }

    private void jumpLineEdge(boolean end, boolean extend) {
        ensureLayout();
        final int rel = Math.max(0, Math.min(caretSourceOffset - sourceStart, text.length()));
        final VisualLine line = visualLines.get(lineIndexForRelOffset(rel));
        session.setCaret(sourceStart + (end ? line.endRel : line.startRel), extend);
    }

    private void notifyCaretAnchor() {
        // Scroll reveal & popover positioning are now driven centrally post-layout by WtiStructuredDocumentView.
    }

    private int hitTestOffset(float localX, float localY) {
        ensureLayout();
        final float lineHeight = lineHeight();
        final float topY = getHeight() - PAD_Y;
        int lineIdx = (int) ((topY - localY) / lineHeight);
        lineIdx = Math.max(0, Math.min(lineIdx, visualLines.size() - 1));
        final VisualLine line = visualLines.get(lineIdx);
        return offsetOnLineForX(line, localX - PAD_X);
    }

    private int offsetOnLineForX(VisualLine line, float x) {
        if (x <= 0f || line.startRel == line.endRel) {
            return line.startRel;
        }
        final BitmapFont font = theme.getBodyFont();
        float prevWidth = 0f;
        int i = line.startRel;
        while (i < line.endRel) {
            final int next = Math.min(line.endRel, WtiParserContextHelper.stepCodePoint(text, i, 1));
            final float w = measurePrefix(font, line.startRel, next);
            if (x < (prevWidth + w) * 0.5f) {
                return i;
            }
            prevWidth = w;
            i = next;
        }
        return line.endRel;
    }

    private float[] localCaretPosition(int rel) {
        final int lineIdx = lineIndexForRelOffset(rel);
        final VisualLine line = visualLines.get(lineIdx);
        final float x = PAD_X + measurePrefix(theme.getBodyFont(), line.startRel, rel);
        final float y = getHeight() - PAD_Y - (lineIdx + 1) * lineHeight();
        return new float[]{x, y};
    }

    private int lineIndexForRelOffset(int rel) {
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

    private void ensureLayout() {
        final float available = Math.max(60f, getWidth() - PAD_X * 2f);
        if (lastMeasureWidth >= 0f && Math.abs(available - lastMeasureWidth) < 0.5f) {
            return;
        }
        lastMeasureWidth = available;
        visualLines = wrapText(text, available, theme.getBodyFont());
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
                        final float w = measureRange(font, src, segStart, next);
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

    private float measurePrefix(BitmapFont font, int startRel, int endRel) {
        if (endRel <= startRel) {
            return 0f;
        }
        return measureRange(font, text, startRel, endRel);
    }

    private float measureRange(BitmapFont font, String src, int start, int end) {
        if (end <= start) {
            return 0f;
        }
        return measureTextWidth(font, stripBareCarriageReturn(src.substring(start, end)));
    }

    /// Measures exact advance width including trailing spaces (`"x x" - "xx"` idiom).
    private float measureTextWidth(BitmapFont font, String str) {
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

    private static String stripBareCarriageReturn(String s) {
        return s.indexOf('\r') >= 0 ? s.replace("\r", "") : s;
    }

    private float lineHeight() {
        return Math.max(18f, theme.getBodyFont().getLineHeight() * 1.15f);
    }

    private static boolean isCtrlOrCmdDown() {
        return Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
                || Gdx.input.isKeyPressed(Input.Keys.SYM));
    }

    private static boolean isShiftDown() {
        return Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT));
    }

    private static boolean isAltDown() {
        return Gdx.input != null && (Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                || Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT));
    }
}
