package net.wti.ui.components.wti.doc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/// Decides what saving and promoting a revision do while some of its pins can't be opened
/// (WTI-UI-02 pin-state, decision 1B on history #41: warn, and block only promotion).
///
/// - Saving a draft always goes ahead. Every pin that didn't open is reported as a warning.
/// - A pin this reader has no access to adds an access request instead of counting as broken.
/// - Promotion (accepting the revision as the official one) is blocked while a required pin
///   that this revision adds or changes is broken, unless someone records an override.
///   Pins that were already broken in an accepted revision don't block, so a stale old
///   citation can't freeze a document.
public final class WtiDocPinGate {

    private WtiDocPinGate() {
    }

    /// Someone's explicit decision to promote despite broken required pins. The host
    /// authenticates who decided; this only refuses a blank actor or reason.
    public static final class Override {
        private final String who;
        private final String reason;

        public Override(String who, String reason) {
            if (blank(who) || blank(reason)) {
                throw new IllegalArgumentException("An override names who decided and why");
            }
            this.who = who;
            this.reason = reason;
        }

        /// @return true for null or text made only of whitespace or space characters
        /// (including U+00A0 and U+2003, which String.trim() keeps)
        private static boolean blank(String text) {
            if (text == null) {
                return true;
            }
            for (int i = 0; i < text.length(); ) {
                final int c = text.codePointAt(i);
                if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)) {
                    return false;
                }
                i += Character.charCount(c);
            }
            return true;
        }

        public String getWho() {
            return who;
        }

        public String getReason() {
            return reason;
        }
    }

    /// The outcome for one revision.
    public static final class Verdict {
        private final List<WtiDocPin> warnings;
        private final List<WtiDocPin> accessRequests;
        private final List<WtiDocPin> promotionBlockers;
        private final Override override;

        Verdict(List<WtiDocPin> warnings, List<WtiDocPin> accessRequests, List<WtiDocPin> promotionBlockers,
                Override override) {
            this.warnings = Collections.unmodifiableList(warnings);
            this.accessRequests = Collections.unmodifiableList(accessRequests);
            this.promotionBlockers = Collections.unmodifiableList(promotionBlockers);
            this.override = override;
        }

        /// @return always true: a draft saves whatever its pins do
        public boolean canSave() {
            return true;
        }

        /// @return true when nothing blocks promotion, or an override was recorded
        public boolean canPromote() {
            return promotionBlockers.isEmpty() || override != null;
        }

        /// @return every pin that didn't open, broken or not reachable, in document order
        public List<WtiDocPin> getWarnings() {
            return warnings;
        }

        /// @return pins to ask access for, so their data can become public enough to publish
        public List<WtiDocPin> getAccessRequests() {
            return accessRequests;
        }

        /// @return new or changed required pins that are broken; shown even when overridden
        public List<WtiDocPin> getPromotionBlockers() {
            return promotionBlockers;
        }

        /// @return the recorded override, or null
        public Override getOverride() {
            return override;
        }
    }

    /// @param pins     every pin in the revision, in document order
    /// @param override an explicit override for promotion, or null
    public static Verdict check(List<WtiDocPin> pins, Override override) {
        final List<WtiDocPin> warnings = new ArrayList<>();
        final List<WtiDocPin> access = new ArrayList<>();
        final List<WtiDocPin> blockers = new ArrayList<>();
        for (WtiDocPin pin : pins) {
            switch (pin.getState()) {
                case OPEN:
                    break;
                case NO_ACCESS:
                    warnings.add(pin);
                    access.add(pin);
                    break;
                case BROKEN:
                    warnings.add(pin);
                    if (pin.isRequired() && pin.isChanged()) {
                        blockers.add(pin);
                    }
                    break;
                default:
                    throw new IllegalStateException("Unknown pin state " + pin.getState());
            }
        }
        return new Verdict(warnings, access, blockers, blockers.isEmpty() ? null : override);
    }
}
