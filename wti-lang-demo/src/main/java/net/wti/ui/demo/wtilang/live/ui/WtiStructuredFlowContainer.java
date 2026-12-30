package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.BlockNode;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.DocumentSnapshot;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.EmbedEntry;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.SliceItem;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Diff-and-reuse reconciler composing flowing {@link WtiFlowTextBlock} segments,
/// collapsed embed chips, and smoothly animated {@link WtiSectionEditorBox} containers.
///
/// Plain typing updates only existing {@link WtiFlowTextBlock} instances in place with
/// zero tear-down. Structural children rebuild only when the slice topology changes.
public final class WtiStructuredFlowContainer extends Table {

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final WtiFlowTextBlock.BlockCallbacks blockCallbacks;

    private final Map<String, WtiFlowTextBlock> textBlocksByKey = new LinkedHashMap<String, WtiFlowTextBlock>();
    private final Map<Long, WtiAnimatedCollapseBox> sectionBoxesById = new LinkedHashMap<Long, WtiAnimatedCollapseBox>();
    private String lastSignature = "";
    private boolean initialized;

    public WtiStructuredFlowContainer(
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            WtiFlowTextBlock.BlockCallbacks blockCallbacks) {
        this.session = session;
        this.theme = theme;
        this.blockCallbacks = blockCallbacks;
        top().left();
    }

    public int estimateVisualLineCount() {
        int total = 0;
        for (WtiFlowTextBlock block : textBlocksByKey.values()) {
            total += block.getVisualLineCount();
        }
        for (WtiAnimatedCollapseBox wrapper : sectionBoxesById.values()) {
            total += 2 + wrapper.getContent().getBodyContainer().estimateVisualLineCount();
        }
        return Math.max(1, total);
    }

    public WtiFlowTextBlock findTextBlockForOffset(int sourceOffset) {
        // Search nested open sections first so caret inside an embed body picks the inner block.
        for (WtiAnimatedCollapseBox wrapper : sectionBoxesById.values()) {
            final WtiFlowTextBlock nested = wrapper.getContent().getBodyContainer().findTextBlockForOffset(sourceOffset);
            if (nested != null) {
                return nested;
            }
        }
        for (WtiFlowTextBlock block : textBlocksByKey.values()) {
            if (sourceOffset >= block.getSourceStart() && sourceOffset <= block.getSourceEnd()) {
                return block;
            }
        }
        return null;
    }

    public WtiSectionEditorBox findSectionBox(long embedId) {
        final WtiAnimatedCollapseBox direct = sectionBoxesById.get(embedId);
        if (direct != null) {
            return direct.getContent();
        }
        for (WtiAnimatedCollapseBox wrapper : sectionBoxesById.values()) {
            final WtiSectionEditorBox nested = wrapper.getContent().getBodyContainer().findSectionBox(embedId);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    public boolean containsInlineRenameActor(Actor actor) {
        if (actor == null) {
            return false;
        }
        for (WtiAnimatedCollapseBox wrapper : sectionBoxesById.values()) {
            final WtiSectionEditorBox box = wrapper.getContent();
            if (box.isRenameFieldActor(actor)
                    || box.getBodyContainer().containsInlineRenameActor(actor)) {
                return true;
            }
        }
        return false;
    }

    /// Collects all live editable text blocks in visual document reading order.
    public void collectTextBlocksInOrder(List<WtiFlowTextBlock> out) {
        final com.badlogic.gdx.utils.SnapshotArray<Actor> children = getChildren();
        for (int i = 0; i < children.size; i++) {
            final Actor child = children.get(i);
            if (child instanceof WtiFlowTextBlock) {
                out.add((WtiFlowTextBlock) child);
            } else if (child instanceof WtiAnimatedCollapseBox) {
                ((WtiAnimatedCollapseBox) child).getContent().getBodyContainer().collectTextBlocksInOrder(out);
            }
        }
    }

    public WtiFlowTextBlock findAdjacentTextBlock(WtiFlowTextBlock current, int deltaDir) {
        final List<WtiFlowTextBlock> all = new ArrayList<WtiFlowTextBlock>();
        collectTextBlocksInOrder(all);
        final int idx = all.indexOf(current);
        if (idx < 0) {
            return null;
        }
        final int target = idx + deltaDir;
        if (target < 0 || target >= all.size()) {
            return null;
        }
        return all.get(target);
    }

    public void syncBlock(BlockNode block, DocumentSnapshot snapshot, boolean isInsideEmbed) {
        if (block == null || snapshot == null) {
            return;
        }
        final List<SliceItem> slices = block.getSlices();
        final String signature = buildSignature(slices);
        if (!signature.equals(lastSignature)) {
            rebuildChildren(slices, isInsideEmbed, initialized);
            lastSignature = signature;
            initialized = true;
        }

        for (int i = 0; i < slices.size(); i++) {
            final SliceItem slice = slices.get(i);
            if (slice.getKind() == SliceItem.Kind.EDITABLE_TEXT) {
                final WtiFlowTextBlock textBlock = textBlocksByKey.get(slice.getBlockKey());
                if (textBlock != null) {
                    textBlock.syncFromSnapshot(
                            slice.getStartOffset(),
                            slice.getEndOffset(),
                            snapshot.getSource(),
                            snapshot.getCaretOffset(),
                            snapshot.getSelectionStart(),
                            snapshot.getSelectionEnd(),
                            snapshot.getLinkSpans(),
                            snapshot.getStyleSpans(),
                            snapshot.getDiagnostics(),
                            snapshot.getPinIssues());
                }
            } else if (slice.getKind() == SliceItem.Kind.EMBED_ANCHOR) {
                final EmbedEntry entry = slice.getEmbed();
                if (entry != null && entry.isExpanded()) {
                    final WtiAnimatedCollapseBox wrapper = sectionBoxesById.get(entry.getEmbedId());
                    if (wrapper != null) {
                        wrapper.getContent().syncFromEntry(entry, snapshot);
                    }
                }
            }
        }
    }

    private void rebuildChildren(List<SliceItem> slices, boolean isInsideEmbed, boolean animateNewBoxes) {
        final Map<String, WtiFlowTextBlock> keptText = new LinkedHashMap<String, WtiFlowTextBlock>();
        final Map<Long, WtiAnimatedCollapseBox> keptBoxes = new LinkedHashMap<Long, WtiAnimatedCollapseBox>();
        clearChildren();

        for (int i = 0; i < slices.size(); i++) {
            final SliceItem slice = slices.get(i);
            if (slice.getKind() == SliceItem.Kind.EDITABLE_TEXT) {
                WtiFlowTextBlock block = textBlocksByKey.get(slice.getBlockKey());
                if (block == null) {
                    block = new WtiFlowTextBlock(slice.getBlockKey(), session, theme, blockCallbacks);
                    if (isInsideEmbed && slices.size() == 1) {
                        block.setPlaceholder("Type section content...");
                    } else if (!isInsideEmbed && slices.size() == 1) {
                        block.setPlaceholder("Type prose, [label] for link, or [label]->{ for inline section...");
                    }
                }
                keptText.put(slice.getBlockKey(), block);
                add(block).growX().minWidth(40f).left().row();
            } else if (slice.getKind() == SliceItem.Kind.EMBED_ANCHOR) {
                final EmbedEntry entry = slice.getEmbed();
                if (entry == null) {
                    continue;
                }
                if (entry.isExpanded()) {
                    WtiAnimatedCollapseBox wrapper = sectionBoxesById.get(entry.getEmbedId());
                    if (wrapper == null) {
                        final WtiSectionEditorBox box = new WtiSectionEditorBox(
                                entry.getEmbedId(), session, theme, blockCallbacks);
                        wrapper = new WtiAnimatedCollapseBox(box, animateNewBoxes);
                    }
                    keptBoxes.put(entry.getEmbedId(), wrapper);
                    add(wrapper).growX().minWidth(40f).left().row();
                } else {
                    add(buildCollapsedChip(entry)).left().padTop(2f).padBottom(2f).row();
                }
            }
        }

        textBlocksByKey.clear();
        textBlocksByKey.putAll(keptText);
        sectionBoxesById.clear();
        sectionBoxesById.putAll(keptBoxes);
    }

    private Actor buildCollapsedChip(final EmbedEntry entry) {
        final Table chip = new Table();
        if (theme.getChipBg() != null) {
            chip.setBackground(theme.getChipBg());
        }
        chip.pad(2f, 8f, 2f, 8f);
        final String text = entry.getVariant().getOpenDelim() + entry.getRawLabel()
                + entry.getVariant().getCloseDelim() + entry.getVariant().getArrow()
                + "  [" + entry.getVariant().getBadge() + " >]";
        final Label label = new Label(text, theme.makeDarkLabelStyle(theme.getLinkInk()));
        chip.add(label).left();
        chip.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                session.openAndEnterEmbed(entry.getEmbedId());
            }
        });
        return chip;
    }

    private static String buildSignature(List<SliceItem> slices) {
        final StringBuilder sb = new StringBuilder();
        for (int i = 0; i < slices.size(); i++) {
            final SliceItem s = slices.get(i);
            if (i > 0) {
                sb.append('|');
            }
            if (s.getKind() == SliceItem.Kind.EDITABLE_TEXT) {
                sb.append("T:").append(s.getBlockKey());
            } else {
                final EmbedEntry e = s.getEmbed();
                sb.append("E:").append(e == null ? -1 : e.getEmbedId())
                        .append(':').append(e != null && e.isExpanded() ? 'O' : 'C')
                        .append(':').append(e == null ? "" : e.getRawLabel())
                        .append(':').append(e == null ? "" : e.getVariant().getBadge());
            }
        }
        return sb.toString();
    }
}
