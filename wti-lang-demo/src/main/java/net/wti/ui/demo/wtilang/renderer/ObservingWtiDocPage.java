package net.wti.ui.demo.wtilang.renderer;

import net.wti.ui.components.wti.view.WtiDocListener;
import net.wti.ui.components.wti.view.WtiDocPage;
import net.wti.ui.components.wti.view.WtiDocStyle;

import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/// Package-private {@link WtiDocPage} subclass that reports effective open-embed snapshot
/// changes after each {@link #rebuild()} without modifying {@link WtiDocPage}.
///
/// Observation starts disabled so initial construction and {@link #show} do not emit spurious
/// callbacks; {@link #beginObserving()} snapshots the baseline right after initial layout.
public final class ObservingWtiDocPage extends WtiDocPage {

    private final Consumer<List<String>> onViewStateChanged;
    private List<String> lastNotifiedSnapshot = Collections.emptyList();
    private boolean observing;

    public ObservingWtiDocPage(WtiDocStyle style, WtiDocListener listener, Consumer<List<String>> onViewStateChanged) {
        super(style, listener);
        this.onViewStateChanged = onViewStateChanged;
    }

    /// Captures the current view-state snapshot as the baseline and enables change callbacks
    /// for subsequent rebuilds.
    public void beginObserving() {
        lastNotifiedSnapshot = getViewState().snapshot();
        observing = true;
    }

    /// Rebuilds the page first so any invariant enforced during layout (such as auto-closing
    /// an empty embed) settles before comparing against the last notified snapshot.
    @Override
    public void rebuild() {
        super.rebuild();
        final List<String> current = getViewState().snapshot();
        if (!observing) {
            lastNotifiedSnapshot = current;
            return;
        }
        if (!current.equals(lastNotifiedSnapshot)) {
            // Update before invoking the callback to avoid stale comparisons on re-entrant calls.
            lastNotifiedSnapshot = current;
            if (onViewStateChanged != null) {
                onViewStateChanged.accept(current);
            }
        }
    }
}
