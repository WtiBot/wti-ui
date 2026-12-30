package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.ui.TextField;
import com.badlogic.gdx.scenes.scene2d.ui.TooltipManager;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.EmbedEntry;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.JustExitedSide;
import net.wti.ui.demo.wtilang.live.model.WtiEmbedVariant;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

/// Framed, depth-indented, elastic-height Section Editor box for one open embed.
///
/// Features the 4-way inline mode selector ({@code []->}, {@code []<-}, {@code ()->}, {@code ()<-})
/// with small native paragraph-line pictograms and plain-language hover tooltips, distinct border
/// tints for focused / lingering {@code JUST_EXITED} / malformed states, and Gemi's progressive
/// wrapped visual-line close-rule tiers (1 / 2-5 / >5 lines) scoped strictly to this box's own
/// body (PR #43 no-ancestor-promotion invariant) with tier-bucket hysteresis.
public final class WtiSectionEditorBox extends Table {

    private static final int TIER_SINGLE = 0;
    private static final int TIER_TOP_RULE = 1;
    private static final int TIER_FULL_RULES = 2;

    private final long embedId;
    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final WtiStructuredFlowContainer bodyContainer;

    private final Table borderFrame;
    private final Table innerSurface;
    private final Table titleSlot;
    private final Label titleLabel;
    private final TextField renameField;
    private final Label exitHintLabel;
    private final TooltipManager modeTooltipManager;
    private final WtiEmbedModeChip[] variantButtons;
    private final Table topRuleSlot;
    private final Table bottomRuleSlot;

    private String currentRawLabel = "";
    private boolean renaming;
    private int currentTier = -1;
    private int currentDepth = 1;
    private boolean currentLarge;

    public WtiSectionEditorBox(
            long embedId,
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            WtiFlowTextBlock.BlockCallbacks blockCallbacks) {
        this.embedId = embedId;
        this.session = session;
        this.theme = theme;
        this.bodyContainer = new WtiStructuredFlowContainer(session, theme, blockCallbacks);

        this.borderFrame = new Table();
        this.borderFrame.pad(2f, 4f, 2f, 2f);
        this.innerSurface = new Table();
        if (theme.getSectionBodyBg() != null) {
            this.innerSurface.setBackground(theme.getSectionBodyBg());
        }
        this.innerSurface.top().left();

        final Table header = new Table();
        if (theme.getSectionHeaderBg() != null) {
            header.setBackground(theme.getSectionHeaderBg());
        }
        header.pad(3f, 6f, 3f, 6f);
        header.left();

        final Label.LabelStyle titleStyle = theme.makeSectionTitleStyle();
        this.titleLabel = new Label("", titleStyle);
        this.titleLabel.setEllipsis(true);
        this.titleLabel.setAlignment(Align.left);
        this.titleLabel.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (getTapCount() >= 2) {
                    beginInlineRename();
                }
            }
        });

        this.renameField = new TextField("", theme.getFieldStyle());
        this.renameField.setMessageText("Section label...");
        this.renameField.addListener(new InputListener() {
            @Override
            public boolean keyDown(InputEvent event, int keycode) {
                if (keycode == Input.Keys.ENTER || keycode == Input.Keys.NUMPAD_ENTER) {
                    commitInlineRename();
                    return true;
                }
                if (keycode == Input.Keys.ESCAPE) {
                    cancelInlineRename();
                    return true;
                }
                return false;
            }
        });

        this.titleSlot = new Table();
        this.titleSlot.left();
        this.titleSlot.add(titleLabel).growX().minWidth(80f).left();

        final Label.LabelStyle hintStyle = theme.makeSectionHintStyle();
        this.exitHintLabel = new Label("", hintStyle);
        this.exitHintLabel.setAlignment(Align.right);

        final WtiEmbedVariant[] variants = WtiEmbedVariant.values();
        this.modeTooltipManager = Gdx.app != null ? WtiEmbedModeChip.createTooltipManager() : null;
        this.variantButtons = new WtiEmbedModeChip[variants.length];
        final Table radioStrip = new Table();
        for (int i = 0; i < variants.length; i++) {
            final WtiEmbedVariant v = variants[i];
            final WtiEmbedModeChip btn = new WtiEmbedModeChip(v, theme, modeTooltipManager);
            btn.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    session.changeEmbedVariant(WtiSectionEditorBox.this.embedId, v);
                    btn.syncCheckedState();
                }
            });
            variantButtons[i] = btn;
            radioStrip.add(btn).padRight(i < variants.length - 1 ? 3f : 0f);
        }

        final TextButton closeButton = new TextButton("x", theme.getCloseChipStyle());
        closeButton.pad(1f, 7f, 1f, 7f);
        closeButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                requestAnimatedClose();
            }
        });

        // Quiet header: generous room for the embed name + compact radio chips + close button.
        header.add(titleSlot).growX().minWidth(80f).left().padRight(8f);
        header.add(radioStrip).right().padRight(6f);
        header.add(exitHintLabel).right().padRight(6f);
        header.add(closeButton).right();

        this.topRuleSlot = new Table();
        this.topRuleSlot.left();
        this.bottomRuleSlot = new Table();
        this.bottomRuleSlot.left();

        innerSurface.add(header).growX().row();
        innerSurface.add(topRuleSlot).growX().row();
        innerSurface.add(bodyContainer).growX().pad(4f, 8f, 4f, 8f).row();
        innerSurface.add(bottomRuleSlot).growX();

        borderFrame.add(innerSurface).growX();
        add(borderFrame).growX().padTop(4f).padBottom(4f).padLeft(14f);
    }

    @Override
    protected void setStage(Stage stage) {
        if (stage == null && modeTooltipManager != null) {
            WtiEmbedModeChip.hideTooltips(modeTooltipManager);
        }
        super.setStage(stage);
    }

    public long getEmbedId() {
        return embedId;
    }

    public WtiStructuredFlowContainer getBodyContainer() {
        return bodyContainer;
    }

    public boolean isRenameFieldActor(Actor actor) {
        return renaming && actor != null && (actor == renameField || actor.isDescendantOf(renameField));
    }

    public void beginInlineRename() {
        if (renaming) {
            return;
        }
        renaming = true;
        renameField.setText(currentRawLabel);
        renameField.selectAll();
        titleSlot.clearChildren();
        titleSlot.add(renameField).growX().minWidth(100f).left();
        invalidateHierarchy();
        final Stage stage = getStage();
        if (stage != null) {
            stage.setKeyboardFocus(renameField);
        }
    }

    private void commitInlineRename() {
        if (!renaming) {
            return;
        }
        final String updated = renameField.getText();
        renaming = false;
        restoreTitleLabel();
        session.renameEmbedLabel(embedId, updated);
    }

    private void cancelInlineRename() {
        if (!renaming) {
            return;
        }
        renaming = false;
        restoreTitleLabel();
        final WtiFlowTextBlock body = bodyContainer.findTextBlockForOffset(session.getSnapshot().getCaretOffset());
        final Stage stage = getStage();
        if (body != null && stage != null) {
            stage.setKeyboardFocus(body);
        }
    }

    private void restoreTitleLabel() {
        titleSlot.clearChildren();
        titleSlot.add(titleLabel).growX().minWidth(80f).left();
        invalidateHierarchy();
    }

    public void syncFromEntry(EmbedEntry entry, DocumentSnapshot snapshot) {
        if (entry == null) {
            return;
        }
        this.currentDepth = entry.getDepth();
        this.currentLarge = entry.getVariant().isLarge();
        this.currentRawLabel = entry.getRawLabel();

        titleLabel.setText(entry.getVariant().getOpenDelim() + entry.getRawLabel()
                + entry.getVariant().getCloseDelim() + entry.getVariant().getArrow());

        final WtiEmbedVariant[] variants = WtiEmbedVariant.values();
        for (int i = 0; i < variants.length; i++) {
            final boolean selected = variants[i] == entry.getVariant();
            variantButtons[i].setSelected(selected);
        }

        if (entry.isJustExited()) {
            exitHintLabel.setText(entry.getJustExitedSide() == JustExitedSide.BEFORE_TOP
                    ? "Down re-enter"
                    : "Up re-enter");
        } else if (entry.hasDiagnostics()) {
            exitHintLabel.setText("issue");
        } else {
            exitHintLabel.setText("");
        }

        final Drawable border;
        if (entry.hasDiagnostics()) {
            border = theme.getBorderMalformed();
        } else if (entry.isJustExited()) {
            border = theme.getBorderJustExited();
        } else if (entry.isFocused()) {
            border = theme.getBorderFocused();
        } else {
            border = theme.getCloseRule();
        }
        borderFrame.setBackground(border);

        if (entry.getBodyBlock() != null) {
            bodyContainer.syncBlock(entry.getBodyBlock(), snapshot, true);
        }
        refreshTierChrome(bodyContainer.estimateVisualLineCount());
    }

    public void refreshTierChrome(int visualLines) {
        final int nextTier;
        if (currentLarge || currentDepth > 1 || visualLines > 5) {
            nextTier = TIER_FULL_RULES;
        } else if (visualLines >= 2) {
            nextTier = TIER_TOP_RULE;
        } else {
            nextTier = TIER_SINGLE;
        }
        if (nextTier == currentTier) {
            return;
        }
        currentTier = nextTier;
        topRuleSlot.clearChildren();
        bottomRuleSlot.clearChildren();
        if (nextTier == TIER_TOP_RULE || nextTier == TIER_FULL_RULES) {
            topRuleSlot.add(buildCloseRuleRow()).growX().height(16f);
        }
        if (nextTier == TIER_FULL_RULES) {
            bottomRuleSlot.add(buildCloseRuleRow()).growX().height(16f);
        }
        invalidateHierarchy();
    }

    private Table buildCloseRuleRow() {
        final Table row = new Table();
        row.padLeft(6f).padRight(6f);
        final Table leftLine = new Table();
        final Table rightLine = new Table();
        if (theme.getCloseRule() != null) {
            leftLine.setBackground(theme.getCloseRule());
            rightLine.setBackground(theme.getCloseRule());
        }
        final Label xLabel = new Label(" x ", theme.makeCloseRuleLabelStyle());
        row.add(leftLine).growX().height(1f).center();
        row.add(xLabel).center();
        row.add(rightLine).growX().height(1f).center();
        row.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                requestAnimatedClose();
            }
        });
        return row;
    }

    private void requestAnimatedClose() {
        if (getParent() instanceof WtiAnimatedCollapseBox) {
            ((WtiAnimatedCollapseBox) getParent()).animateClose(new Runnable() {
                @Override
                public void run() {
                    session.collapseEmbed(embedId);
                }
            });
        } else {
            session.collapseEmbed(embedId);
        }
    }
}
