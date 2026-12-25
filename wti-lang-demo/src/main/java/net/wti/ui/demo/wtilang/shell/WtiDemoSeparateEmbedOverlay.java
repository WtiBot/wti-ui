package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import net.wti.ui.components.wti.doc.WtiDoc;
import net.wti.ui.components.wti.doc.WtiDocEmbed;
import net.wti.ui.components.wti.doc.WtiDocLink;
import net.wti.ui.components.wti.view.WtiDocListener;
import net.wti.ui.components.wti.view.WtiDocPage;
import net.wti.ui.demo.wtilang.api.WtiDemoInteractionListener;

import java.util.ArrayDeque;
import java.util.Deque;

/// Overlay card displaying a separate `[x]<-{}` (peek) or `[x]->{}` (page) embed using a
/// real {@link WtiDocPage} inside a vertical {@link ScrollPane}.
///
/// Nested separate embeds triggered from inside the overlay push onto a local navigation stack
/// with a `Back` button, and closing the overlay dismisses the parent and all child frames.
/// Links forward to the host {@link WtiDemoInteractionListener}.
public final class WtiDemoSeparateEmbedOverlay extends Table {

    private static final class OverlayFrame {
        final String revision;
        final WtiDocEmbed embed;

        OverlayFrame(String revision, WtiDocEmbed embed) {
            this.revision = revision;
            this.embed = embed;
        }
    }

    private final WtiDemoShellTheme theme;
    private final WtiDemoInteractionListener listener;
    private final Runnable onStateChanged;
    private final Deque<OverlayFrame> frameStack = new ArrayDeque<OverlayFrame>();

    private boolean overlayOpen;
    private String currentEmbedLabel = "";
    private ScrollPane currentScrollPane;
    private WtiDocPage currentPage;

    /// Creates an initially hidden overlay using the shared shell theme and host callbacks.
    public WtiDemoSeparateEmbedOverlay(
            WtiDemoShellTheme theme,
            WtiDemoInteractionListener listener,
            Runnable onStateChanged) {
        if (theme == null) {
            throw new IllegalArgumentException("theme must not be null");
        }
        this.theme = theme;
        this.listener = listener == null ? WtiDemoInteractionListener.NONE : listener;
        this.onStateChanged = onStateChanged;
        if (theme.getOverlayBackdrop() != null) {
            setBackground(theme.getOverlayBackdrop());
        }
        setVisible(false);
        setTouchable(Touchable.disabled);
        pad(24f);
    }

    /// Opens the overlay at depth 1 for a top-level separate embed, clearing any prior stack.
    ///
    /// @param parentRevision revision string of the document that contains the embed
    /// @param embed          separate embed node whose body will be displayed
    public void showEmbed(final String parentRevision, final WtiDocEmbed embed) {
        if (embed == null) {
            return;
        }
        frameStack.clear();
        pushFrame(parentRevision, embed);
    }

    private void pushFrame(String parentRevision, WtiDocEmbed embed) {
        final String baseRevision = parentRevision == null ? "" : parentRevision;
        final String embedRevision = baseRevision + "#" + embed.getAddress();
        final OverlayFrame frame = new OverlayFrame(embedRevision, embed);
        frameStack.push(frame);
        renderTopFrame();
    }

    /// Pops the current nested overlay frame and returns to its parent frame if one exists.
    ///
    /// @return true when a parent frame was restored
    public boolean navigateBack() {
        if (frameStack.size() <= 1) {
            return false;
        }
        frameStack.pop();
        renderTopFrame();
        return true;
    }

    private void renderTopFrame() {
        final OverlayFrame frame = frameStack.peek();
        if (frame == null) {
            closeOverlay();
            return;
        }
        final String embedRevision = frame.revision;
        final WtiDocEmbed embed = frame.embed;
        final String kindSuffix = embed.isSmall() ? " (peek)" : " (page)";
        final String headingText = embed.getLabel() + kindSuffix;

        final WtiDocPage page = new WtiDocPage(theme.getDocStyle(), new WtiDocListener() {
            @Override
            public void linkOpened(WtiDocLink link) {
                listener.onLinkOpened(link);
            }

            @Override
            public void separateEmbedOpened(WtiDocEmbed innerEmbed) {
                if (innerEmbed != null) {
                    pushFrame(embedRevision, innerEmbed);
                }
            }
        });
        page.pad(14f);
        page.setDocument(new WtiDoc(embedRevision, embed.getBody()));

        final Table paperCard = new Table();
        if (theme.getPaper() != null) {
            paperCard.setBackground(theme.getPaper());
        }
        paperCard.top().left();
        paperCard.add(page).growX().top().left();

        final ScrollPane bodyScroll = new ScrollPane(paperCard, theme.getScrollPane());
        bodyScroll.setScrollingDisabled(true, false);
        bodyScroll.setFadeScrollBars(false);
        bodyScroll.setOverscroll(false, false);

        final Label titleLabel = new Label(headingText, theme.getHeading());
        titleLabel.setEllipsis(true);
        titleLabel.setAlignment(Align.left);

        final Table header = new Table();
        if (theme.getBar() != null) {
            header.setBackground(theme.getBar());
        }
        header.pad(8f, 12f, 8f, 12f);
        if (frameStack.size() > 1) {
            final TextButton backButton = new TextButton("\u2039 Back", theme.getButton());
            backButton.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    navigateBack();
                }
            });
            header.add(backButton).height(34f).padRight(8f);
        }
        header.add(titleLabel).growX().minWidth(0f).padRight(8f);

        final TextButton closeButton = new TextButton("Close", theme.getButton());
        closeButton.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                closeOverlay();
            }
        });
        header.add(closeButton).height(34f).padLeft(4f);

        final Table dialog = new Table();
        dialog.top().left();
        dialog.add(header).growX().row();
        if (theme.getDivider() != null) {
            final Table rule = new Table();
            rule.setBackground(theme.getDivider());
            dialog.add(rule).height(1f).growX().row();
        }
        dialog.add(bodyScroll).grow();

        clearChildren();
        add(dialog).grow().maxWidth(760f).maxHeight(560f);

        this.currentEmbedLabel = headingText;
        this.currentScrollPane = bodyScroll;
        this.currentPage = page;
        this.overlayOpen = true;
        setVisible(true);
        setTouchable(Touchable.enabled);
        invalidateHierarchy();
        if (getStage() != null) {
            getStage().setScrollFocus(bodyScroll);
        }
        notifyStateChanged();
    }

    /// Dismisses the overlay and clears its navigation stack and embedded page actors.
    public void closeOverlay() {
        if (!overlayOpen && frameStack.isEmpty()) {
            return;
        }
        frameStack.clear();
        overlayOpen = false;
        currentEmbedLabel = "";
        currentScrollPane = null;
        currentPage = null;
        clearChildren();
        setVisible(false);
        setTouchable(Touchable.disabled);
        invalidateHierarchy();
        notifyStateChanged();
    }

    /// @return true while a separate embed peek or page is open
    public boolean isOverlayOpen() {
        return overlayOpen;
    }

    /// @return number of stacked separate-embed frames currently open (0 when closed)
    public int getDepth() {
        return frameStack.size();
    }

    /// @return title plus `(peek)` or `(page)` suffix while open, or empty string when closed
    public String getCurrentEmbedLabel() {
        return currentEmbedLabel;
    }

    /// @return the active overlay ScrollPane, or null when closed
    public ScrollPane getScrollPane() {
        return currentScrollPane;
    }

    /// @return the active embedded {@link WtiDocPage}, or null when closed
    public WtiDocPage getCurrentPage() {
        return currentPage;
    }

    private void notifyStateChanged() {
        if (onStateChanged != null) {
            onStateChanged.run();
        }
    }
}
