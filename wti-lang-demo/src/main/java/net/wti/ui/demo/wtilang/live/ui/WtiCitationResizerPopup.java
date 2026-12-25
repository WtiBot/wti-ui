package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.GlyphLayout;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiCitationIntentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiCitationRangeMath;
import net.wti.ui.demo.wtilang.live.model.WtiCitationStatement;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

import java.util.List;

/// Interactive stage-anchored chunk resizer for live citations.
///
/// Renders the full original statement as clickable wrapped word chips (highlighting the
/// currently cited slice `[sliceStart, sliceEnd)`), paired with keyboard and button controls
/// for expanding/shrinking either edge by word or sentence, snapping to enclosing sentences,
/// jumping to the source statement, and returning cleanly with `Enter`/`Esc`.
public final class WtiCitationResizerPopup extends Table {

    public interface Callbacks {
        void onJumpToSource(WtiCitationStatement statement, int sliceStart, int sliceEnd);

        void onReturnFocusToEditor();
    }

    private static final float RESIZER_WIDTH = 540f;
    private static final float RESIZER_MAX_HEIGHT = 360f;
    private static final float WORD_GAP = 4f;
    private static final float WORD_PAD_X = 6f;

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final Callbacks callbacks;
    private final GlyphLayout measureLayout = new GlyphLayout();

    private final Label titleLabel;
    private final Label hintLabel;
    private final Table bodyTable;
    private final ScrollPane bodyScroll;
    private final Table controlsTable;

    private WtiCitationIntentSnapshot currentIntent;

    public WtiCitationResizerPopup(
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            Callbacks callbacks) {
        this.session = session;
        this.theme = theme;
        this.callbacks = callbacks;

        setVisible(false);
        if (theme.getPopupBg() != null) {
            setBackground(theme.getPopupBg());
        }
        pad(10f);
        top().left();

        this.titleLabel = new Label("", theme.getUiStyle());
        this.titleLabel.setEllipsis(true);
        this.titleLabel.setAlignment(Align.left);

        this.hintLabel = new Label("", theme.getMutedStyle());
        this.hintLabel.setWrap(true);
        this.hintLabel.setAlignment(Align.left);

        this.bodyTable = new Table();
        this.bodyTable.top().left();
        this.bodyScroll = new ScrollPane(bodyTable, theme.getScrollPaneStyle());
        this.bodyScroll.setScrollingDisabled(true, false);
        this.bodyScroll.setFadeScrollBars(false);

        this.controlsTable = new Table();
        this.controlsTable.left();

        final Table header = new Table();
        header.left();
        final TextButton jumpBtn = makeChip("\u2197 Source", new Runnable() {
            @Override
            public void run() {
                jumpToSource();
            }
        });
        final TextButton doneBtn = makeChip("Done", new Runnable() {
            @Override
            public void run() {
                closeResizer();
            }
        });
        header.add(titleLabel).growX().minWidth(80f).left().padRight(6f);
        header.add(jumpBtn).padRight(4f);
        header.add(doneBtn).right();

        add(header).growX().padBottom(4f).row();
        add(hintLabel).growX().padBottom(6f).row();
        add(bodyScroll).growX().maxHeight(190f).padBottom(6f).top().left().row();
        add(controlsTable).growX().left();

        addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                return handleKeyDown(keycode, event);
            }
        });
    }

    public boolean containsActor(Actor actor) {
        return actor != null && (actor == this || actor.isDescendantOf(this));
    }

    public void updateIntent(WtiCitationIntentSnapshot intent, WtiFlowTextBlock.StageAnchor anchor) {
        if (intent == null || anchor == null
                || intent.getMode() != WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            setVisible(false);
            currentIntent = null;
            return;
        }
        this.currentIntent = intent;
        final WtiCitationStatement stmt = intent.getStatement();
        bodyTable.clearChildren();
        controlsTable.clearChildren();

        if (stmt == null) {
            titleLabel.setText("Citation \u00b7 @" + intent.getAuthorHandle());
            hintLabel.setText(intent.getUnavailableReason().isEmpty()
                    ? "Original statement unavailable — citation pin preserved."
                    : intent.getUnavailableReason());
            bodyTable.add(new Label("No live source text found for this citation pin.", theme.getMutedStyle()))
                    .left().pad(6f);
        } else {
            final String full = stmt.getFullText();
            final List<WtiCitationRangeMath.WordToken> tokens = WtiCitationRangeMath.tokenizeWords(full);
            final int sIdx = WtiCitationRangeMath.firstTokenIntersecting(tokens, intent.getSliceStart(), intent.getSliceEnd());
            final int eIdx = WtiCitationRangeMath.lastTokenIntersecting(tokens, intent.getSliceStart(), intent.getSliceEnd());
            final String spanSummary = tokens.isEmpty()
                    ? "0 words"
                    : ("words " + (sIdx + 1) + "\u2013" + (eIdx + 1) + " of " + tokens.size());
            final String srcLabel = intent.getSourceLabel().isEmpty() ? stmt.getSourceLabel() : intent.getSourceLabel();
            titleLabel.setText("Resize \u00b7 @" + intent.getAuthorHandle() + " \u00b7 " + srcLabel + " (" + spanSummary + ")");

            if (intent.isRematchedAfterEdit()) {
                hintLabel.setText("Source text changed — re-matched chunk \u00b7 Shift+Left/Right start \u00b7 Left/Right end \u00b7 Enter done");
            } else {
                hintLabel.setText("Click any word to resize \u00b7 Shift+\u2190/\u2192 start \u00b7 \u2190/\u2192 end \u00b7 1 Sent \u00b7 2 Full \u00b7 O Source \u00b7 Enter done");
            }
            buildWordChips(full, tokens, intent.getSliceStart(), intent.getSliceEnd());
            buildBoundaryControls(stmt, intent.getSliceStart(), intent.getSliceEnd());
        }

        pack();
        final Stage stage = getStage();
        final float maxW = stage != null ? Math.max(280f, stage.getWidth() - 24f) : RESIZER_WIDTH;
        setWidth(Math.min(RESIZER_WIDTH, maxW));
        setHeight(Math.min(RESIZER_MAX_HEIGHT, getPrefHeight()));
        positionNear(anchor);
        setVisible(true);
        toFront();

        if (stage != null && stage.getKeyboardFocus() != this) {
            stage.setKeyboardFocus(this);
        }
    }

    private void buildWordChips(
            final String full,
            List<WtiCitationRangeMath.WordToken> tokens,
            final int sliceStart,
            final int sliceEnd) {
        final float maxRowWidth = RESIZER_WIDTH - 44f;
        Table row = new Table();
        row.left();
        float usedWidth = 0f;

        for (int i = 0; i < tokens.size(); i++) {
            final WtiCitationRangeMath.WordToken tok = tokens.get(i);
            final boolean active = tok.end > sliceStart && tok.start < sliceEnd;
            measureLayout.setText(theme.getChromeFont(), tok.text);
            final float chipW = measureLayout.width + WORD_PAD_X * 2f + 2f;

            if (usedWidth > 0f && usedWidth + chipW > maxRowWidth) {
                bodyTable.add(row).left().padBottom(3f).row();
                row = new Table();
                row.left();
                usedWidth = 0f;
            }
            final TextButton chip = new TextButton(
                    tok.text,
                    active ? theme.getCitationWordActiveStyle() : theme.getCitationWordMutedStyle());
            chip.pad(2f, WORD_PAD_X, 2f, WORD_PAD_X);
            chip.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    final int[] next = WtiCitationRangeMath.resizeByWordClick(
                            full, sliceStart, sliceEnd, tok.start, tok.end);
                    session.resizeActiveCitation(next[0], next[1], true);
                }
            });
            row.add(chip).padRight(WORD_GAP);
            usedWidth += chipW + WORD_GAP;
        }
        if (row.getChildren().size > 0) {
            bodyTable.add(row).left().row();
        }
    }

    private void buildBoundaryControls(final WtiCitationStatement stmt, final int start, final int end) {
        final String full = stmt.getFullText();

        final Table edgeRow = new Table();
        edgeRow.left();
        edgeRow.add(new Label("Start:", theme.getMutedStyle())).padRight(4f);
        edgeRow.add(makeChip("\u00ab Sent", new Runnable() {
            @Override
            public void run() {
                applyRange(WtiCitationRangeMath.expandStartBySentence(full, start, end));
            }
        })).padRight(3f);
        edgeRow.add(makeChip("\u2190 Word", new Runnable() {
            @Override
            public void run() {
                applyRange(WtiCitationRangeMath.expandStartByWord(full, start, end));
            }
        })).padRight(3f);
        edgeRow.add(makeChip("Word \u2192", new Runnable() {
            @Override
            public void run() {
                applyRange(WtiCitationRangeMath.shrinkStartByWord(full, start, end));
            }
        })).padRight(12f);

        edgeRow.add(new Label("End:", theme.getMutedStyle())).padRight(4f);
        edgeRow.add(makeChip("\u2190 Word", new Runnable() {
            @Override
            public void run() {
                applyRange(WtiCitationRangeMath.shrinkEndByWord(full, start, end));
            }
        })).padRight(3f);
        edgeRow.add(makeChip("Word \u2192", new Runnable() {
            @Override
            public void run() {
                applyRange(WtiCitationRangeMath.expandEndByWord(full, start, end));
            }
        })).padRight(3f);
        edgeRow.add(makeChip("Sent \u00bb", new Runnable() {
            @Override
            public void run() {
                applyRange(WtiCitationRangeMath.expandEndBySentence(full, start, end));
            }
        }));

        final Table presetRow = new Table();
        presetRow.left();
        presetRow.add(makeChip("Sentence (1)", new Runnable() {
            @Override
            public void run() {
                applyRange(WtiCitationRangeMath.snapToEnclosingSentences(full, start, end));
            }
        })).padRight(4f);
        presetRow.add(makeChip("Full (2)", new Runnable() {
            @Override
            public void run() {
                applyRange(new int[]{0, full.length()});
            }
        })).padRight(4f);
        presetRow.add(makeChip("Jump \u2197 (O)", new Runnable() {
            @Override
            public void run() {
                jumpToSource();
            }
        }));

        controlsTable.add(edgeRow).left().padBottom(4f).row();
        controlsTable.add(presetRow).left();
    }

    private boolean handleKeyDown(int keycode, InputEvent event) {
        if (currentIntent == null) {
            return false;
        }
        if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER || keycode == Input.Keys.ESCAPE) {
            closeResizer();
            return true;
        }
        final boolean shift = com.badlogic.gdx.Gdx.input != null
                && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT));
        final boolean alt = com.badlogic.gdx.Gdx.input != null
                && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.ALT_LEFT)
                || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.ALT_RIGHT));
        final boolean ctrl = com.badlogic.gdx.Gdx.input != null
                && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_LEFT)
                || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.CONTROL_RIGHT)
                || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SYM));

        if (ctrl && keycode == Input.Keys.Z) {
            session.undo();
            return true;
        }
        if (ctrl && keycode == Input.Keys.Y) {
            session.redo();
            return true;
        }
        final WtiCitationStatement stmt = currentIntent.getStatement();
        if (stmt == null) {
            return false;
        }
        final String full = stmt.getFullText();
        final int s = currentIntent.getSliceStart();
        final int e = currentIntent.getSliceEnd();

        if (keycode == Input.Keys.O) {
            jumpToSource();
            return true;
        }
        if (keycode == Input.Keys.NUM_1 || keycode == Input.Keys.S) {
            applyRange(WtiCitationRangeMath.snapToEnclosingSentences(full, s, e));
            return true;
        }
        if (keycode == Input.Keys.NUM_2 || keycode == Input.Keys.F) {
            applyRange(new int[]{0, full.length()});
            return true;
        }
        if (keycode == Input.Keys.LEFT) {
            if (alt && shift) {
                applyRange(WtiCitationRangeMath.expandStartBySentence(full, s, e));
            } else if (shift) {
                applyRange(WtiCitationRangeMath.expandStartByWord(full, s, e));
            } else {
                applyRange(WtiCitationRangeMath.shrinkEndByWord(full, s, e));
            }
            return true;
        }
        if (keycode == Input.Keys.RIGHT) {
            if (alt) {
                applyRange(WtiCitationRangeMath.expandEndBySentence(full, s, e));
            } else if (shift) {
                applyRange(WtiCitationRangeMath.shrinkStartByWord(full, s, e));
            } else {
                applyRange(WtiCitationRangeMath.expandEndByWord(full, s, e));
            }
            return true;
        }
        return false;
    }

    private void applyRange(int[] range) {
        if (range != null && range.length == 2) {
            session.resizeActiveCitation(range[0], range[1], true);
        }
    }

    private void jumpToSource() {
        if (currentIntent == null || currentIntent.getStatement() == null) {
            return;
        }
        final WtiCitationStatement stmt = currentIntent.getStatement();
        final int s = currentIntent.getSliceStart();
        final int e = currentIntent.getSliceEnd();
        session.dismissCitationIntent();
        if (callbacks != null) {
            callbacks.onJumpToSource(stmt, s, e);
        }
    }

    private void closeResizer() {
        session.dismissCitationIntent();
        if (callbacks != null) {
            callbacks.onReturnFocusToEditor();
        }
    }

    private TextButton makeChip(String text, final Runnable action) {
        final TextButton btn = new TextButton(text, theme.getCitationWordMutedStyle());
        btn.pad(2f, 6f, 2f, 6f);
        btn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                action.run();
            }
        });
        return btn;
    }

    private void positionNear(WtiFlowTextBlock.StageAnchor anchor) {
        final Stage stage = getStage();
        final float stageW = stage != null ? stage.getWidth() : 1280f;
        final float stageH = stage != null ? stage.getHeight() : 820f;
        final float x = Math.max(12f, Math.min(anchor.x, stageW - getWidth() - 12f));
        float y = anchor.y - getHeight() - 6f;
        if (y < 12f) {
            y = Math.min(stageH - getHeight() - 12f, anchor.y + anchor.lineHeight + 8f);
        }
        setPosition(x, y);
    }
}
