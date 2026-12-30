package net.wti.ui.demo.wtilang.shell;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Label;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import net.wti.ui.demo.wtilang.api.WtiExampleEntry;
import net.wti.ui.demo.wtilang.api.WtiRenderedDocument;

import java.util.function.BiFunction;

/// Read-only companion pane using the existing reader renderer for the live draft.
/// Only a change in exact source or example identity replaces the mounted projection.
final class WtiDemoDraftPreview extends Table {

    private final BiFunction<WtiExampleEntry, String, WtiRenderedDocument> render;
    private final Label unavailable;
    private WtiExampleEntry displayedEntry;
    private String displayedText;

    WtiDemoDraftPreview(
            WtiDemoShellTheme theme,
            BiFunction<WtiExampleEntry, String, WtiRenderedDocument> render) {
        this.render = render;
        this.unavailable = new Label("Preview unavailable. Your draft is unchanged.", theme.getWarning());
        this.unavailable.setWrap(true);
        top().left();
        if (theme.getPaper() != null) {
            setBackground(theme.getPaper());
        }
        // The scrolling pane remains usable, but links cannot navigate or edit the document.
        setTouchable(Touchable.disabled);
    }

    void showDraft(WtiExampleEntry entry, String source) {
        if (displayedEntry == entry && source.equals(displayedText)) {
            return;
        }
        displayedEntry = entry;
        displayedText = source;
        clearChildren();

        Actor page = null;
        try {
            final WtiRenderedDocument snapshot = render.apply(entry, source);
            if (snapshot != null) {
                page = snapshot.getActor();
            }
        } catch (RuntimeException ignored) {
            // An optional display projection must never interrupt editing the draft.
        }
        add(page == null ? unavailable : page).growX().minWidth(0f).top().left().pad(12f);
        invalidateHierarchy();
    }

    void clearDraft() {
        if (displayedEntry != null) {
            displayedEntry = null;
            displayedText = null;
            clearChildren();
        }
    }
}
