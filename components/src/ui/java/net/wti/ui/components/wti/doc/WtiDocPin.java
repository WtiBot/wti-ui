package net.wti.ui.components.wti.doc;

/// A pin: a link or citation fixed to one exact revision of its target (WTI-UI-02 pin-state).
///
/// James's rule on history #41 (decision 1B): if the problem is missing data, the pin is
/// broken; if it is missing access to data, it is not broken, and it creates a request to make
/// that data "public enough" to publish. A pin never silently retargets to a newer revision.
public final class WtiDocPin {

    /// What happened when this reader tried to open the pinned original.
    public enum State {
        /// The exact revision and place opened.
        OPEN,
        /// The revision or the place is missing. Nothing anyone grants can fix this.
        BROKEN,
        /// The original exists but this reader can't open it. Asks for access, not a fix.
        NO_ACCESS
    }

    private final WtiDocPath target;
    private final String revision;
    private final State state;
    private final boolean required;
    private final boolean changed;

    /// @param target   where the pin points, in its own document
    /// @param revision the exact revision of that document it points at
    /// @param state    what opening it gave this reader
    /// @param required true for evidence pins: those in decisions and review sign-offs
    /// @param changed  true when this revision adds the pin or changes where it points
    public WtiDocPin(WtiDocPath target, String revision, State state, boolean required, boolean changed) {
        if (target == null || revision == null || revision.isEmpty() || state == null) {
            throw new IllegalArgumentException("A pin needs a target, an exact revision and a state");
        }
        this.target = target;
        this.revision = revision;
        this.state = state;
        this.required = required;
        this.changed = changed;
    }

    public WtiDocPath getTarget() {
        return target;
    }

    public String getRevision() {
        return revision;
    }

    public State getState() {
        return state;
    }

    public boolean isRequired() {
        return required;
    }

    public boolean isChanged() {
        return changed;
    }

    @Override
    public String toString() {
        return target + "@" + revision + " " + state;
    }
}
