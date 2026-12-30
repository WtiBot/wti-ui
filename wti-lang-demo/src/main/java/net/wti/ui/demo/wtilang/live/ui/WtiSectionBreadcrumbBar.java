package net.wti.ui.demo.wtilang.live.ui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.TextButton;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import net.wti.ui.demo.wtilang.live.model.WtiEditorBlockTree.BreadcrumbEntry;
import net.wti.ui.demo.wtilang.live.model.WtiLiveEditorSession;

import java.util.List;

/// Quiet auto-hiding section ancestry bar shown only when focused inside a nested embed.
///
/// Clicking `Document` exits back to the root level; clicking any ancestor focuses it.
/// Right side displays the canonical {@code WtiDocPath} (option A: `doc/Parent/Child~2`),
/// clickable to copy to clipboard.
public final class WtiSectionBreadcrumbBar extends Table {

    private final WtiLiveEditorSession session;
    private final WtiLiveEditorTheme theme;
    private final Runnable onAfterNavigate;
    private String lastSignature = "";

    public WtiSectionBreadcrumbBar(
            WtiLiveEditorSession session,
            WtiLiveEditorTheme theme,
            Runnable onAfterNavigate) {
        this.session = session;
        this.theme = theme;
        this.onAfterNavigate = onAfterNavigate;
        if (theme.getBreadcrumbBg() != null) {
            setBackground(theme.getBreadcrumbBg());
        }
        pad(2f, 10f, 2f, 10f);
        left();
        setVisible(false);
    }

    public void syncTrail(List<BreadcrumbEntry> trail) {
        syncTrail(trail, "");
    }

    public void syncTrail(List<BreadcrumbEntry> trail, final String canonicalDocPath) {
        if (trail == null || trail.isEmpty()) {
            if (isVisible()) {
                clearChildren();
                lastSignature = "";
                setVisible(false);
                invalidateHierarchy();
            }
            return;
        }
        final String safePath = canonicalDocPath == null ? "" : canonicalDocPath;
        final StringBuilder sig = new StringBuilder();
        for (int i = 0; i < trail.size(); i++) {
            final BreadcrumbEntry e = trail.get(i);
            sig.append(e.getEmbedId()).append(':').append(e.getRawLabel())
                    .append(':').append(e.getVariant().getBadge()).append('|');
        }
        sig.append("path=").append(safePath);
        final String nextSig = sig.toString();
        if (nextSig.equals(lastSignature) && isVisible()) {
            return;
        }
        lastSignature = nextSig;
        clearChildren();
        setVisible(true);

        final TextButton rootBtn = new TextButton("Document", theme.getBreadcrumbButtonStyle());
        rootBtn.pad(1f, 4f, 1f, 4f);
        rootBtn.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                session.exitToRoot();
                if (onAfterNavigate != null) {
                    onAfterNavigate.run();
                }
            }
        });
        add(rootBtn).left();

        for (int i = 0; i < trail.size(); i++) {
            final BreadcrumbEntry entry = trail.get(i);
            final boolean isLast = i == trail.size() - 1;
            add(new Label("  \u203a  ", theme.getDarkMutedStyle())).left();
            final String text = entry.getVariant().getOpenDelim() + entry.getRawLabel()
                    + entry.getVariant().getCloseDelim() + entry.getVariant().getArrow();
            if (isLast) {
                add(new Label(text + " (" + entry.getVariant().getBadge() + ")", theme.getDarkStatusStyle())).left();
            } else {
                final long targetId = entry.getEmbedId();
                final TextButton btn = new TextButton(text, theme.getBreadcrumbButtonStyle());
                btn.pad(1f, 4f, 1f, 4f);
                btn.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        session.openAndEnterEmbed(targetId);
                        if (onAfterNavigate != null) {
                            onAfterNavigate.run();
                        }
                    }
                });
                add(btn).left();
            }
        }
        if (!safePath.isEmpty()) {
            final TextButton pathChip = new TextButton(safePath, theme.getBreadcrumbButtonStyle());
            pathChip.pad(1f, 6f, 1f, 6f);
            pathChip.getLabel().setEllipsis(true);
            pathChip.getLabelCell().minWidth(0f);
            pathChip.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    if (Gdx.app != null && Gdx.app.getClipboard() != null) {
                        Gdx.app.getClipboard().setContents(safePath);
                    }
                    if (onAfterNavigate != null) {
                        onAfterNavigate.run();
                    }
                }
            });
            // A long copyable path must not force the whole editor wider than its viewport.
            add().expandX();
            add(pathChip).minWidth(48f).right().padLeft(10f);
        }
        invalidateHierarchy();
    }
}
