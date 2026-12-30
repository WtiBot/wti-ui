package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;
import net.wti.ui.demo.wtilang.live.model.WtiTextSearcher;

import java.util.List;

/// Compact per-panel Find & Replace bar (`Ctrl+F` / `Ctrl+H`).
///
/// Auto-expands collapsed enclosing embeds when jumping to matches via `Enter` /
/// `Shift+Enter`, supports case-sensitivity toggle (`Aa`), and closes cleanly on `Esc`.
public final class WtiFindReplaceBar extends Table {

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final Runnable returnFocusToEditor;

    private final TextField findField;
    private final TextField replaceField;
    private final Table replaceRow;
    private final Cell<Table> replaceCell;
    private final Label countLabel;
    private final TextButton caseButton;

    private boolean caseSensitive;

    public WtiFindReplaceBar(
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            Runnable returnFocusToEditor) {
        this.session = session;
        this.theme = theme;
        this.returnFocusToEditor = returnFocusToEditor;

        if (theme.getBreadcrumbBg() != null) {
            setBackground(theme.getBreadcrumbBg());
        }
        pad(4f, 8f, 4f, 8f);
        left();
        setVisible(false);

        this.findField = new TextField("", theme.getFieldStyle());
        this.findField.setMessageText("Find in panel...");
        this.findField.setTextFieldListener(new TextField.TextFieldListener() {
            @Override
            public void keyTyped(TextField textField, char c) {
                refreshMatchCount();
            }
        });
        this.findField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    final boolean shift = com.badlogic.gdx.Gdx.input != null
                            && (com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_LEFT)
                                    || com.badlogic.gdx.Gdx.input.isKeyPressed(Input.Keys.SHIFT_RIGHT));
                    jumpMatch(!shift);
                    return true;
                }
                if (keycode == Input.Keys.ESCAPE) {
                    closeBar();
                    return true;
                }
                return false;
            }
        });

        this.replaceField = new TextField("", theme.getFieldStyle());
        this.replaceField.setMessageText("Replace with...");
        this.replaceField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    replaceCurrent();
                    return true;
                }
                if (keycode == Input.Keys.ESCAPE) {
                    closeBar();
                    return true;
                }
                return false;
            }
        });

        this.countLabel = new Label("0/0", theme.getDarkMutedStyle());

        final TextButton prevBtn = makeButton("<", new Runnable() {
            @Override
            public void run() {
                jumpMatch(false);
            }
        });
        final TextButton nextBtn = makeButton(">", new Runnable() {
            @Override
            public void run() {
                jumpMatch(true);
            }
        });
        this.caseButton = makeButton("Aa", new Runnable() {
            @Override
            public void run() {
                caseSensitive = !caseSensitive;
                caseButton.setStyle(caseSensitive ? theme.getActiveChipStyle() : theme.getLightToolbarButtonStyle());
                refreshMatchCount();
            }
        });
        final TextButton closeBtn = makeButton("x", new Runnable() {
            @Override
            public void run() {
                closeBar();
            }
        });

        final Table findRow = new Table();
        findRow.left();
        findRow.add(findField).growX().minWidth(120f).padRight(4f);
        findRow.add(prevBtn).padRight(2f);
        findRow.add(nextBtn).padRight(4f);
        findRow.add(caseButton).padRight(6f);
        findRow.add(countLabel).padRight(6f);
        findRow.add(closeBtn);

        this.replaceRow = new Table();
        this.replaceRow.left();
        replaceRow.add(replaceField).growX().minWidth(120f).padRight(4f);
        replaceRow.add(makeButton("Replace", new Runnable() {
            @Override
            public void run() {
                replaceCurrent();
            }
        })).padRight(4f);
        replaceRow.add(makeButton("All", new Runnable() {
            @Override
            public void run() {
                replaceAll();
            }
        }));

        add(findRow).growX().row();
        this.replaceCell = add((Table) null).growX();
    }

    // Scene2D tables still measure invisible actors unless their layout size collapses.
    @Override
    public float getMinWidth() {
        return isVisible() ? super.getMinWidth() : 0f;
    }

    @Override
    public float getPrefWidth() {
        return isVisible() ? super.getPrefWidth() : 0f;
    }

    @Override
    public float getMinHeight() {
        return isVisible() ? super.getMinHeight() : 0f;
    }

    @Override
    public float getPrefHeight() {
        return isVisible() ? super.getPrefHeight() : 0f;
    }

    public boolean containsActor(Actor actor) {
        return actor != null && (actor == this || actor.isDescendantOf(this));
    }

    public void open(boolean withReplace) {
        final Table wantedReplaceRow = withReplace ? replaceRow : null;
        if (!isVisible() || replaceCell.getActor() != wantedReplaceRow) {
            replaceCell.setActor(wantedReplaceRow).padTop(withReplace ? 3f : 0f);
            setVisible(true);
            invalidateHierarchy();
        }
        final String sel = session.getSelectedText();
        if (!sel.isEmpty() && sel.indexOf('\n') < 0 && sel.indexOf('\r') < 0) {
            findField.setText(sel);
            findField.setCursorPosition(sel.length());
        }
        refreshMatchCount();
        final Stage stage = getStage();
        if (stage != null) {
            stage.setKeyboardFocus(findField);
        }
    }

    public void closeBar() {
        if (!isVisible()) {
            return;
        }
        setVisible(false);
        invalidateHierarchy();
        if (returnFocusToEditor != null) {
            returnFocusToEditor.run();
        }
    }

    private void jumpMatch(boolean forward) {
        final String query = findField.getText();
        final List<WtiTextSearcher.MatchSpan> matches = session.findMatches(query, caseSensitive);
        if (matches.isEmpty()) {
            countLabel.setText("0/0");
            return;
        }
        final int idx = forward
                ? WtiTextSearcher.indexAtOrAfter(matches, session.getSnapshot().getCaretOffset())
                : WtiTextSearcher.indexBefore(matches, session.getSnapshot().getSelectionStart());
        final WtiTextSearcher.MatchSpan m = matches.get(idx);
        session.jumpToMatch(m.getStart(), m.getEnd());
        countLabel.setText((idx + 1) + "/" + matches.size());
    }

    private void replaceCurrent() {
        final String query = findField.getText();
        final WtiLiveEditorSession.ReplaceResult result =
                session.replaceCurrent(query, replaceField.getText(), caseSensitive);
        if (result == WtiLiveEditorSession.ReplaceResult.REFUSED) {
            return;
        }
        if (result == WtiLiveEditorSession.ReplaceResult.REPLACED) {
            refreshMatchCount();
        }
        jumpMatch(true);
    }

    private void replaceAll() {
        session.replaceAllMatches(findField.getText(), replaceField.getText(), caseSensitive);
        refreshMatchCount();
    }

    private void refreshMatchCount() {
        final String query = findField.getText();
        if (query == null || query.isEmpty()) {
            countLabel.setText("0/0");
            return;
        }
        final List<WtiTextSearcher.MatchSpan> matches = session.findMatches(query, caseSensitive);
        countLabel.setText(matches.isEmpty() ? "0/0" : matches.size() + " found");
    }

    private TextButton makeButton(String text, final Runnable action) {
        final TextButton btn = new TextButton(text, theme.getLightToolbarButtonStyle());
        btn.pad(1f, 6f, 1f, 6f);
        btn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                action.run();
            }
        });
        return btn;
    }
}
