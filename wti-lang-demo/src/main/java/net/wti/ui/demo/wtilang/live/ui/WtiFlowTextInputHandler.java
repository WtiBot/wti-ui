package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

/// Package-private pointer, multi-click, 500ms touch long-press, and keyboard shortcut
/// listener for {@link WtiFlowTextBlock}.
final class WtiFlowTextInputHandler extends InputListener {

    interface Host {
        void focusSelf();

        int getSourceStart();

        int hitTestOffset(float localX, float localY);

        WtiFlowTextBlock.StageAnchor toStageAnchor(float localX, float localY);

        WtiFlowTextBlock.StageAnchor getStageAnchorForSourceOffset(int sourceOffset);

        void moveVertical(int deltaLine, boolean extend);

        void jumpLineEdge(boolean end, boolean extend);
    }

    private final Host host;
    private final WtiLiveEditorSession session;
    private final WtiFlowTextBlock.BlockCallbacks callbacks;

    private long lastClickTimeMs;
    private int lastClickCount;
    private int lastClickSourceOffset = -1;
    private boolean longPressPending;
    private float longPressElapsed;
    private float longPressDownX;
    private float longPressDownY;
    private float longPressStageX;
    private float longPressStageY;

    WtiFlowTextInputHandler(
            Host host,
            WtiLiveEditorSession session,
            WtiFlowTextBlock.BlockCallbacks callbacks) {
        this.host = host;
        this.session = session;
        this.callbacks = callbacks;
    }

    void actLongPress(float delta) {
        if (!longPressPending) {
            return;
        }
        longPressElapsed += delta;
        if (longPressElapsed >= 0.50f) {
            longPressPending = false;
            if (callbacks != null) {
                callbacks.onContextMenuRequested(longPressStageX, longPressStageY);
            }
        }
    }

    @Override
    public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
        if (event.getButton() == Input.Buttons.RIGHT) {
            host.focusSelf();
            final int offset = host.getSourceStart() + host.hitTestOffset(x, y);
            final int selStart = session.getSnapshot().getSelectionStart();
            final int selEnd = session.getSnapshot().getSelectionEnd();
            if (!(offset >= selStart && offset <= selEnd && selEnd > selStart)) {
                session.setCaret(offset, false);
            }
            if (callbacks != null) {
                final WtiFlowTextBlock.StageAnchor anchor = host.toStageAnchor(x, y);
                callbacks.onContextMenuRequested(anchor.x, anchor.y);
            }
            return true;
        }
        if (event.getButton() != Input.Buttons.LEFT) {
            return false;
        }
        host.focusSelf();
        final int offset = host.getSourceStart() + host.hitTestOffset(x, y);
        final boolean shift = isShiftDown();

        longPressPending = true;
        longPressElapsed = 0f;
        longPressDownX = x;
        longPressDownY = y;
        final WtiFlowTextBlock.StageAnchor anchor = host.toStageAnchor(x, y);
        longPressStageX = anchor.x;
        longPressStageY = anchor.y;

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
            session.setCaret(host.getSourceStart() + host.hitTestOffset(x, y), true);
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

        // Opening modes require physical Ctrl, unlike shortcuts that also accept Command.
        if (ctrl && !alt && !shift && !Gdx.input.isKeyPressed(Input.Keys.SYM)
                && !session.isReadOnly() && handleEmbedVariantHotkey(keycode)) {
            return true;
        }
        if (handleCtrlShortcuts(keycode, ctrl, shift)) {
            return true;
        }
        if (keycode == Input.Keys.F2) {
            if (callbacks != null) {
                callbacks.onRenameActiveSectionRequested();
            }
            return true;
        }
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
                final WtiFlowTextBlock.StageAnchor anchor =
                        host.getStageAnchorForSourceOffset(session.getSnapshot().getCaretOffset());
                callbacks.onContextMenuRequested(anchor.x, anchor.y);
            }
            return true;
        }
        if (keycode == Input.Keys.TAB) {
            return session.engageLinkPopover(true);
        }
        if (keycode == Input.Keys.ESCAPE) {
            final boolean plainEscape = !ctrl && !alt && !shift;
            // Collapse is session layout-only (no source or undo writes), so plain Escape
            // behaves the same in editable and read-only modes.
            return session.escape(plainEscape);
        }
        return handleNavigationAndEditingKeys(keycode, ctrl, shift);
    }

    @Override
    public boolean keyTyped(InputEvent event, char character) {
        if (isCtrlOrCmdDown() || isAltDown()) {
            return false;
        }
        if (character == '\t' || character == '\r' || character == '\n'
                || character == '\b' || character == 127 || character == 27 || character < 32) {
            return false;
        }
        session.typeChar(character);
        return true;
    }

    private boolean handleEmbedVariantHotkey(int keycode) {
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
        return false;
    }

    private boolean handleCtrlShortcuts(int keycode, boolean ctrl, boolean shift) {
        if (!ctrl) {
            return false;
        }
        if (keycode == Input.Keys.SPACE) {
            if (session.engageLinkPopover(false)) {
                return true;
            }
            return session.engageCitationAtCaret();
        }
        if (keycode == Input.Keys.B) {
            session.wrapSelection("*", "*");
            return true;
        }
        if (keycode == Input.Keys.I) {
            session.wrapSelection("_", "_");
            return true;
        }
        if (keycode == Input.Keys.U) {
            session.wrapSelection("__", "__");
            return true;
        }
        if (shift && keycode == Input.Keys.E) {
            if (callbacks != null) {
                callbacks.onExtractToSectionAndRename();
            }
            return true;
        }
        if (shift && keycode == Input.Keys.R) {
            session.toggleReadOnly();
            return true;
        }
        if (keycode == Input.Keys.K) {
            session.wrapSelectionAsLink();
            return true;
        }
        if (shift && keycode == Input.Keys.C) {
            session.wrapSelection("`", "`");
            return true;
        }
        if (keycode == Input.Keys.F) {
            if (callbacks != null) {
                callbacks.onFindRequested(false);
            }
            return true;
        }
        if (keycode == Input.Keys.H) {
            if (callbacks != null) {
                callbacks.onFindRequested(true);
            }
            return true;
        }
        if (keycode == Input.Keys.S) {
            if (callbacks != null) {
                callbacks.onSaveRequested();
            }
            return true;
        }
        if (keycode == Input.Keys.Z) {
            if (shift) {
                session.redo();
            } else {
                session.undo();
            }
            return true;
        }
        if (keycode == Input.Keys.Y) {
            session.redo();
            return true;
        }
        if (keycode == Input.Keys.A) {
            session.selectAll();
            return true;
        }
        if (keycode == Input.Keys.V) {
            if (Gdx.app != null && Gdx.app.getClipboard() != null) {
                final String clip = Gdx.app.getClipboard().getContents();
                if (clip != null && !clip.isEmpty()) {
                    session.paste(clip);
                }
            }
            return true;
        }
        if (keycode == Input.Keys.C) {
            final String sel = session.getSelectedText();
            if (!sel.isEmpty() && Gdx.app != null && Gdx.app.getClipboard() != null) {
                Gdx.app.getClipboard().setContents(sel);
            }
            return true;
        }
        if (keycode == Input.Keys.X) {
            if (Gdx.app != null && Gdx.app.getClipboard() != null) {
                final String cut = session.cutSelection();
                if (!cut.isEmpty()) {
                    Gdx.app.getClipboard().setContents(cut);
                }
            }
            return true;
        }
        return false;
    }

    private boolean handleNavigationAndEditingKeys(int keycode, boolean ctrl, boolean shift) {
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
            if (callbacks != null) {
                callbacks.onHorizontalCaretMoved();
            }
            return true;
        }
        if (keycode == Input.Keys.RIGHT) {
            if (ctrl) {
                session.moveCaretByWord(1, shift);
            } else {
                session.moveCaret(WtiLiveEditorSession.Direction.RIGHT, shift);
            }
            if (callbacks != null) {
                callbacks.onHorizontalCaretMoved();
            }
            return true;
        }
        if (keycode == Input.Keys.UP) {
            host.moveVertical(-1, shift);
            return true;
        }
        if (keycode == Input.Keys.DOWN) {
            host.moveVertical(1, shift);
            return true;
        }
        if (keycode == Input.Keys.HOME) {
            if (ctrl) {
                session.setCaret(0, shift);
            } else {
                host.jumpLineEdge(false, shift);
            }
            return true;
        }
        if (keycode == Input.Keys.END) {
            if (ctrl) {
                session.setCaret(session.getSource().length(), shift);
            } else {
                host.jumpLineEdge(true, shift);
            }
            return true;
        }
        return false;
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
