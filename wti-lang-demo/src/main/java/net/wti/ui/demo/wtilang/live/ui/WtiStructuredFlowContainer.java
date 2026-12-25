package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.graphics.Color;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/// Diff-and-reuse reconciler composing flowing {@link WtiFlowTextBlock} segments,
/// collapsed embed chips, and recursively nested {@link WtiSectionEditorBox} containers.
///
/// Plain typing updates only existing {@link WtiFlowTextBlock} instances in place with
/// zero tear-down. Structural children rebuild only when the slice topology changes
/// (embed create, open, close, variant convert, or tracking fallback).
public final class WtiStructuredFlowContainer extends Table {

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final WtiFlowTextBlock.BlockCallbacks blockCallbacks;

    private final Map<String, WtiFlowTextBlock> textBlocksByKey = new LinkedHashMap<String, WtiFlowTextBlock>();
    private final Map<Long, WtiSectionEditorBox> sectionBoxesById = new LinkedHashMap<Long, WtiSectionEditorBox>();
    private String lastSignature = "";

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
        for (WtiSectionEditorBox box : sectionBoxesById.values()) {
            total += 2 + box.getBodyContainer().estimateVisualLineCount();
        }
        return Math.max(1, total);
    }

    public WtiFlowTextBlock findTextBlockForOffset(int sourceOffset) {
        for (WtiSectionEditorBox box : sectionBoxesById.values()) {
            final WtiFlowTextBlock nested = box.getBodyContainer().findTextBlockForOffset(sourceOffset);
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
        final WtiSectionEditorBox direct = sectionBoxesById.get(embedId);
        if (direct != null) {
            return direct;
        }
        for (WtiSectionEditorBox box : sectionBoxesById.values()) {
            final WtiSectionEditorBox nested = box.getBodyContainer().findSectionBox(embedId);
            if (nested != null) {
                return nested;
            }
        }
        return null;
    }

    public void syncBlock(BlockNode block, DocumentSnapshot snapshot, boolean isInsideEmbed) {
        if (block == null || snapshot == null) {
            return;
        }
        final List<SliceItem> slices = block.getSlices();
        final String signature = buildSignature(slices);
        if (!signature.equals(lastSignature)) {
            rebuildChildren(slices, isInsideEmbed);
            lastSignature = signature;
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
                            snapshot.getLinkSpans());
                }
            } else if (slice.getKind() == SliceItem.Kind.EMBED_ANCHOR) {
                final EmbedEntry entry = slice.getEmbed();
                if (entry != null && entry.isExpanded()) {
                    final WtiSectionEditorBox box = sectionBoxesById.get(entry.getEmbedId());
                    if (box != null) {
                        box.syncFromEntry(entry, snapshot);
                    }
                }
            }
        }
    }

    private void rebuildChildren(List<SliceItem> slices, boolean isInsideEmbed) {
        final Map<String, WtiFlowTextBlock> keptText = new LinkedHashMap<String, WtiFlowTextBlock>();
        final Map<Long, WtiSectionEditorBox> keptBoxes = new LinkedHashMap<Long, WtiSectionEditorBox>();
        clearChildren();

        for (int i = 0; i < slices.size(); i++) {
            final SliceItem slice = slices.get(i);
            if (slice.getKind() == SliceItem.Kind.EDITABLE_TEXT) {
                WtiFlowTextBlock block = textBlocksByKey.get(slice.getBlockKey());
                if (block == null) {
                    block = new WtiFlowTextBlock(slice.getBlockKey(), session, theme, blockCallbacks);
                    if (isInsideEmbed && slices.size() == 1) {
                        block.setPlaceholder("Type section content... (} exits bottom, { exits top)");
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
                    WtiSectionEditorBox box = sectionBoxesById.get(entry.getEmbedId());
                    if (box == null) {
                        box = new WtiSectionEditorBox(entry.getEmbedId(), session, theme, blockCallbacks);
                    }
                    keptBoxes.put(entry.getEmbedId(), box);
                    add(box).growX().minWidth(40f).left().row();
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
