package net.wti.ui.components.wti.view;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocCode;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocFailure;
import net.wti.ui.components.wti.doc.WtiDocFormat;
import net.wti.ui.components.wti.doc.WtiDocInline;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.doc.WtiDocResult;
import net.wti.ui.components.wti.doc.WtiDocRow;
import net.wti.ui.components.wti.doc.WtiDocPiece;
import net.wti.ui.components.wti.doc.WtiDocSection;
import net.wti.ui.components.wti.doc.WtiDocUnsupported;
import net.wti.ui.components.wti.state.WtiDocViewState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/// A read-only Scene2D page that draws one projected wti-lang document (WTI-UI-01.1 steps 5
/// and 6, first cut).
///
/// What it draws: sections and rows in source order; bold, italic, underline, bigger,
/// smaller and inline code; bullets with their level; links; the four embeds; faint markers
/// for nodes it doesn't draw yet. Rows wrap to the page width, so nothing is wider than the
/// page and there is no sideways scroll.
///
/// Inline embeds open in place. A small `(x)<-{}` opens right under its row; a large
/// `(x)->{}` opens at the end of its section, and its label says "opened below". An open
/// expansion that holds another open one, and every large one, gets a close rule above and
/// below its body; the innermost small one closes from its own label (WTI-UI-01.4 rule 8).
/// Separate `[x]` embeds and links go to the {@link WtiDocListener}: opening pages and
/// following links is the host's job.
///
/// It reads documents only through the contract in `net.wti.ui.components.wti.doc`, so it
/// works with any {@link net.wti.ui.components.wti.doc.WtiDocSource}: today's parser now,
/// the new one later. It never loads, fetches or saves.
///
/// Usage: put it in a ScrollPane with `setScrollingDisabled(true, false)` and call
/// {@link #show(WtiDocResult, String)} or {@link #setDocument(WtiDoc)}.
public class WtiDocPage extends Table {

    private static final String CANT_SHOW = "This note can't be shown as formatted text, so here it is as written.";

    private final WtiDocStyle style;
    private final WtiDocListener listener;
    private final WtiDocViewState state = new WtiDocViewState("");
    /// The first actor of each open large embed's body, for "opened below" to scroll to.
    private final Map<String, Actor> bodyTops = new HashMap<>();
    private WtiDoc doc;
    private WtiDocFailure failure;
    private String rawText;

    public WtiDocPage(WtiDocStyle style, WtiDocListener listener) {
        this.style = style;
        this.listener = listener == null ? WtiDocListener.NONE : listener;
        top().left();
    }

    /// Shows a parse result: the document, or the raw text with a short note when it failed.
    ///
    /// @param rawText the source, shown as written when the result is a failure
    public void show(WtiDocResult result, String rawText) {
        if (result.isSuccess()) {
            setDocument(result.getDoc());
        } else {
            this.doc = null;
            this.failure = result.getFailure();
            this.rawText = rawText == null ? "" : rawText;
            rebuild();
        }
    }

    /// Shows a document. The view state is kept when the revision is the same, and starts
    /// over when it changed (a saved view of an older text could point at the wrong places).
    public void setDocument(WtiDoc doc) {
        this.doc = doc;
        this.failure = null;
        this.rawText = null;
        state.resetFor(doc == null ? "" : doc.getRevision());
        rebuild();
    }

    /// @return the live view state; call {@link #rebuild()} after changing it directly
    public WtiDocViewState getViewState() {
        return state;
    }

    /// @return the document shown, or null when showing a failure or nothing
    public WtiDoc getDocument() {
        return doc;
    }

    /// Opens or closes an inline embed by address, as a press on its label does.
    public void toggle(String embedAddress) {
        state.toggle(embedAddress);
        rebuild();
    }

    /// Lays the page out again from the document and the view state.
    public void rebuild() {
        clearChildren();
        bodyTops.clear();
        if (failure != null) {
            addWrapped(CANT_SHOW, style.marker, 0);
            addWrapped(rawText, style.text, 0);
            return;
        }
        if (doc == null) {
            return;
        }
        boolean first = true;
        for (WtiDocSection section : doc.getSections()) {
            addSection(section, 0, first);
            first = false;
        }
    }

    private void addSection(WtiDocSection section, int depth, boolean first) {
        final List<WtiDocEmbed> openBelow = new ArrayList<>();
        boolean firstRow = true;
        for (WtiDocRow row : section.getRows()) {
            final float padTop = firstRow ? (first ? 0 : style.sectionGap) : style.rowGap;
            add(buildRow(row)).growX().padLeft(depth * style.indent + row.getBulletLevel() * style.indent).padTop(padTop).row();
            firstRow = false;
            for (WtiDocInline item : row.getItems()) {
                if (item instanceof WtiDocEmbed) {
                    final WtiDocEmbed embed = (WtiDocEmbed) item;
                    if (embed.isInline() && state.isOpen(embed.getAddress())) {
                        if (embed.isSmall()) {
                            addBody(embed, depth + 1);
                        } else {
                            openBelow.add(embed);
                        }
                    }
                }
            }
        }
        // Large inline embeds open at the end of their section, in the order of their labels.
        for (WtiDocEmbed embed : openBelow) {
            addBody(embed, depth + 1);
        }
    }

    /// A restored address may point to an empty body. Check the children that will actually
    /// expand before deciding whether their parent needs close rules.
    private boolean hasOpenChild(WtiDocEmbed parent) {
        for (WtiDocSection section : parent.getBody()) {
            for (WtiDocRow row : section.getRows()) {
                for (WtiDocInline item : row.getItems()) {
                    if (item instanceof WtiDocEmbed) {
                        final WtiDocEmbed child = (WtiDocEmbed) item;
                        if (child.isInline() && !child.getBody().isEmpty() && state.isOpen(child.getAddress())) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private void addBody(final WtiDocEmbed embed, int depth) {
        // Rules above and below for every large body, and for a body that holds an open
        // expansion; none for the innermost small one, which closes from its label.
        final boolean rules = !embed.isSmall() || hasOpenChild(embed);
        final Runnable close = new Runnable() {
            @Override
            public void run() {
                state.close(embed.getAddress());
                rebuild();
            }
        };
        final float pad = depth * style.indent;
        Actor topActor = null;
        if (rules) {
            topActor = new WtiCloseRule(style, embed.getAddress(), true, close);
            add(topActor).growX().padLeft(pad - style.indent).padTop(style.rowGap).row();
        }
        boolean first = true;
        for (WtiDocSection section : embed.getBody()) {
            final int before = getChildren().size;
            addSection(section, depth, first && !rules);
            if (topActor == null && getChildren().size > before) {
                topActor = getChildren().get(before);
            }
            first = false;
        }
        if (rules) {
            add(new WtiCloseRule(style, embed.getAddress(), false, close)).growX().padLeft(pad - style.indent).padBottom(style.rowGap).row();
        }
        if (topActor != null) {
            bodyTops.put(embed.getAddress(), topActor);
        }
    }

    private Label addWrapped(String text, Label.LabelStyle labelStyle, float padLeft) {
        final Label label = new Label(text, labelStyle);
        label.setWrap(true);
        label.setAlignment(Align.topLeft);
        add(label).growX().padLeft(padLeft).padTop(style.rowGap).row();
        return label;
    }

    private WtiFlowRow buildRow(WtiDocRow row) {
        final WtiFlowRow flow = new WtiFlowRow();
        if (row.getBulletLevel() > 0) {
            flow.addActor(piece(style.bullet, style.text, row.getAddress(), 1f, false));
        }
        for (WtiDocInline item : row.getItems()) {
            if (item instanceof WtiDocPiece) {
                final WtiDocPiece piece = (WtiDocPiece) item;
                addWords(flow, piece.getText(), styleFor(piece.getFormat()), piece.getAddress(), scaleFor(piece.getFormat()),
                    WtiDocFormat.has(piece.getFormat(), WtiDocFormat.UNDERLINE), null);
            } else if (item instanceof WtiDocCode) {
                addWords(flow, ((WtiDocCode) item).getCode(), style.code, item.getAddress(), 1f, false, null);
            } else if (item instanceof WtiDocLink) {
                final WtiDocLink link = (WtiDocLink) item;
                addWords(flow, link.getLabel(), style.link, link.getAddress(), 1f, true, new Runnable() {
                    @Override
                    public void run() {
                        listener.linkOpened(link);
                    }
                });
            } else if (item instanceof WtiDocEmbed) {
                addEmbedLabel(flow, (WtiDocEmbed) item);
            } else if (item instanceof WtiDocUnsupported) {
                final WtiDocUnsupported u = (WtiDocUnsupported) item;
                addWords(flow, u.getText().isEmpty() ? "\u2039" + u.getKind() + "\u203a " : u.getText() + " ",
                    style.marker, u.getAddress(), 1f, false, null);
            }
        }
        return flow;
    }

    private void addEmbedLabel(WtiFlowRow flow, final WtiDocEmbed embed) {
        if (embed.getBody().isEmpty()) {
            // Older snapshots could expand empty bodies. Drop that state before laying out the row.
            if (state.isOpen(embed.getAddress())) {
                state.close(embed.getAddress());
            }
            addWords(flow, embed.getLabel() + " ", style.text, embed.getAddress(), 1f, false, null);
            addWords(flow, "(empty)", style.marker, embed.getAddress(), 1f, false, null);
            return;
        }
        final boolean open = embed.isInline() && state.isOpen(embed.getAddress());
        final Runnable onPress;
        if (embed.isInline()) {
            onPress = new Runnable() {
                @Override
                public void run() {
                    toggle(embed.getAddress());
                }
            };
        } else {
            onPress = new Runnable() {
                @Override
                public void run() {
                    listener.separateEmbedOpened(embed);
                }
            };
        }
        addWords(flow, embed.getLabel(), open ? style.triggerOpen : style.trigger, embed.getAddress(), 1f, true, onPress);
        if (open && !embed.isSmall()) {
            // The body opens away from its label; say so, and let the reader jump to it.
            addWords(flow, " (opened below)", style.marker, embed.getAddress(), 1f, false, new Runnable() {
                @Override
                public void run() {
                    jumpTo(embed.getAddress());
                }
            });
        }
    }

    /// Scrolls the nearest ScrollPane so the open body of this embed is at the top.
    public void jumpTo(String embedAddress) {
        final Actor target = bodyTops.get(embedAddress);
        if (target == null) {
            return;
        }
        for (Actor a = getParent(); a != null; a = a.getParent()) {
            if (a instanceof ScrollPane) {
                final ScrollPane pane = (ScrollPane) a;
                pane.validate();
                final com.badlogic.gdx.math.Vector2 top = target.localToAscendantCoordinates(pane.getActor(),
                    new com.badlogic.gdx.math.Vector2(0, target.getHeight()));
                // Scene2D positions are bottom-up, scroll offsets are measured from the top.
                pane.setScrollY(pane.getActor().getHeight() - top.y);
                return;
            }
        }
    }

    /// Splits text into words that keep their trailing spaces, so a row wraps between words
    /// and whitespace is never collapsed.
    private void addWords(WtiFlowRow flow, String text, Label.LabelStyle labelStyle, String address, float scale,
                          boolean underline, Runnable onPress) {
        int start = 0;
        final int n = text.length();
        while (start < n) {
            int end = start;
            while (end < n && !Character.isWhitespace(text.charAt(end))) {
                end++;
            }
            while (end < n && Character.isWhitespace(text.charAt(end))) {
                end++;
            }
            final WtiFlowPiece piece = piece(text.substring(start, end), labelStyle, address, scale, underline);
            if (onPress != null) {
                final Runnable press = onPress;
                piece.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        press.run();
                    }
                });
            }
            flow.addActor(piece);
            start = end;
        }
    }

    private WtiFlowPiece piece(String text, Label.LabelStyle labelStyle, String address, float scale, boolean underline) {
        return new WtiFlowPiece(text.replace('\n', ' ').replace('\r', ' '), labelStyle, address, scale,
            underline ? style.rule : null, style.lineThickness, style.wordSpacing);
    }

    private Label.LabelStyle styleFor(int format) {
        final boolean bold = WtiDocFormat.has(format, WtiDocFormat.BOLD);
        final boolean italic = WtiDocFormat.has(format, WtiDocFormat.ITALIC);
        if (bold && italic) {
            return style.boldItalic;
        }
        if (bold) {
            return style.bold;
        }
        if (italic) {
            return style.italic;
        }
        return style.text;
    }

    private float scaleFor(int format) {
        if (WtiDocFormat.has(format, WtiDocFormat.BIGGER)) {
            return style.biggerScale;
        }
        if (WtiDocFormat.has(format, WtiDocFormat.SMALLER)) {
            return style.smallerScale;
        }
        return 1f;
    }
}
