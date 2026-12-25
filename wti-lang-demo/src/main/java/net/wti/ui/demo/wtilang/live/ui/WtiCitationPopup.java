package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiCitationIntentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiCitationProvider;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

import java.util.List;

/// Stage-anchored non-stealing citation picker popover supporting both `@person` tag
/// autocomplete (`PERSON_PICK`) and `@person: query` statement chunk search (`STATEMENT_SEARCH`).
public final class WtiCitationPopup extends Table {

    private static final float POPUP_WIDTH = 460f;
    private static final float POPUP_MAX_HEIGHT = 290f;

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final Runnable returnFocusToEditor;

    private final Label headerLabel;
    private final TextField filterField;
    private final Table listTable;
    private final ScrollPane listScroll;

    private boolean updatingFilter;

    public WtiCitationPopup(
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            Runnable returnFocusToEditor) {
        this.session = session;
        this.theme = theme;
        this.returnFocusToEditor = returnFocusToEditor;

        setVisible(false);
        if (theme.getPopupBg() != null) {
            setBackground(theme.getPopupBg());
        }
        pad(8f);
        top().left();

        this.headerLabel = new Label("", theme.getMutedStyle());
        this.headerLabel.setAlignment(Align.left);
        this.headerLabel.setWrap(true);

        this.filterField = new TextField("", theme.getFieldStyle());
        this.filterField.setMessageText("Filter statements...");
        this.filterField.setTextFieldListener(new TextField.TextFieldListener() {
            @Override
            public void keyTyped(TextField textField, char c) {
                if (!updatingFilter) {
                    session.updateCitationSearchQuery(textField.getText());
                }
            }
        });
        this.filterField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.DOWN) {
                    return session.stepCitationSuggestion(1);
                }
                if (keycode == Input.Keys.UP) {
                    return session.stepCitationSuggestion(-1);
                }
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    return session.commitCitationSelection();
                }
                if (keycode == Input.Keys.ESCAPE) {
                    session.dismissCitationIntent();
                    if (WtiCitationPopup.this.returnFocusToEditor != null) {
                        WtiCitationPopup.this.returnFocusToEditor.run();
                    }
                    return true;
                }
                return false;
            }
        });

        this.listTable = new Table();
        this.listTable.top().left();
        this.listScroll = new ScrollPane(listTable, theme.getScrollPaneStyle());
        this.listScroll.setScrollingDisabled(true, false);
        this.listScroll.setFadeScrollBars(false);

        add(headerLabel).growX().padBottom(4f).row();
        add(filterField).growX().padBottom(6f).row();
        add(listScroll).growX().maxHeight(POPUP_MAX_HEIGHT - 74f).top().left();
    }

    public boolean containsActor(Actor actor) {
        return actor != null && (actor == this || actor.isDescendantOf(this));
    }

    public void updateIntent(WtiCitationIntentSnapshot intent, WtiFlowTextBlock.StageAnchor anchor) {
        if (intent == null || anchor == null
                || intent.getMode() == WtiCitationIntentSnapshot.Mode.RESIZE_CHUNK) {
            setVisible(false);
            return;
        }
        final boolean isPerson = intent.getMode() == WtiCitationIntentSnapshot.Mode.PERSON_PICK;
        final boolean showFilter = !isPerson && intent.isPopupFocused();

        if (isPerson) {
            headerLabel.setText("Tag person to cite \u00b7 Up/Down \u00b7 Tab/Enter search statements \u00b7 Space for plain @mention");
        } else {
            headerLabel.setText("Cite @" + intent.getAuthorHandle()
                    + " \u00b7 Keep typing to filter \u00b7 Up/Down + Enter to insert & resize");
        }

        filterField.setVisible(showFilter);
        if (showFilter && !filterField.getText().equals(intent.getQueryText())) {
            updatingFilter = true;
            filterField.setText(intent.getQueryText());
            filterField.setCursorPosition(filterField.getText().length());
            updatingFilter = false;
        }

        rebuildRows(intent);
        pack();
        final Stage stage = getStage();
        final float maxW = stage != null ? Math.max(240f, stage.getWidth() - 24f) : POPUP_WIDTH;
        setWidth(Math.min(POPUP_WIDTH, maxW));
        setHeight(Math.min(POPUP_MAX_HEIGHT, getPrefHeight()));
        positionNear(anchor);
        setVisible(true);
        toFront();

        if (showFilter && stage != null && stage.getKeyboardFocus() != filterField) {
            stage.setKeyboardFocus(filterField);
        }
    }

    private void rebuildRows(WtiCitationIntentSnapshot intent) {
        listTable.clearChildren();
        final int selected = intent.getSelectedIndex();

        if (intent.getMode() == WtiCitationIntentSnapshot.Mode.PERSON_PICK) {
            final List<WtiCitationProvider.PersonSummary> authors = intent.getAuthors();
            if (authors.isEmpty()) {
                listTable.add(new Label("No matching people", theme.getMutedStyle())).left().pad(4f);
                return;
            }
            for (int i = 0; i < authors.size(); i++) {
                final int idx = i;
                final WtiCitationProvider.PersonSummary p = authors.get(i);
                final Table row = makeRow(i == selected);
                final String countText = p.getStatementCount() == 1 ? "1 statement" : (p.getStatementCount() + " statements");
                final Label title = new Label("@" + p.getHandle() + " \u00b7 " + p.getDisplayName() + " (" + countText + ")", theme.getUiStyle());
                title.setEllipsis(true);
                final Label sub = new Label(p.getLatestPreview(), theme.getMutedStyle());
                sub.setEllipsis(true);
                row.add(title).growX().left().row();
                if (!p.getLatestPreview().isEmpty()) {
                    row.add(sub).growX().left();
                }
                row.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        session.selectCitationAuthor(idx);
                        if (returnFocusToEditor != null) {
                            returnFocusToEditor.run();
                        }
                    }
                });
                listTable.add(row).growX().padBottom(2f).row();
            }
            return;
        }

        final List<WtiCitationProvider.StatementMatch> matches = intent.getMatches();
        if (matches.isEmpty()) {
            listTable.add(new Label("No matching statements by @" + intent.getAuthorHandle(), theme.getMutedStyle()))
                    .left().pad(4f);
            return;
        }
        final int limit = Math.min(matches.size(), 16);
        for (int i = 0; i < limit; i++) {
            final int idx = i;
            final WtiCitationProvider.StatementMatch m = matches.get(i);
            final Table row = makeRow(i == selected);
            final String ts = m.getStatement().getTimestampLabel();
            final String metaText = m.getStatement().getSourceLabel()
                    + (ts.isEmpty() ? "" : (" \u00b7 " + ts));
            final Label meta = new Label(metaText, theme.getMutedStyle());
            meta.setEllipsis(true);
            final Label preview = new Label("\u201c" + m.getPreviewSlice() + "\u201d", theme.getUiStyle());
            preview.setWrap(true);
            row.add(meta).growX().left().row();
            row.add(preview).growX().left();
            row.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    session.commitCitationMatch(idx);
                }
            });
            listTable.add(row).growX().padBottom(3f).row();
        }
    }

    private Table makeRow(boolean selected) {
        final Table row = new Table();
        row.pad(4f, 6f, 4f, 6f);
        row.left();
        if (selected && theme.getPopupRowSelectedBg() != null) {
            row.setBackground(theme.getPopupRowSelectedBg());
        }
        return row;
    }

    private void positionNear(WtiFlowTextBlock.StageAnchor anchor) {
        final Stage stage = getStage();
        final float stageW = stage != null ? stage.getWidth() : 1280f;
        final float stageH = stage != null ? stage.getHeight() : 820f;
        final float x = Math.max(12f, Math.min(anchor.x, stageW - getWidth() - 12f));
        float y = anchor.y - getHeight() - 4f;
        if (y < 12f) {
            y = Math.min(stageH - getHeight() - 12f, anchor.y + anchor.lineHeight + 6f);
        }
        setPosition(x, y);
    }
}
