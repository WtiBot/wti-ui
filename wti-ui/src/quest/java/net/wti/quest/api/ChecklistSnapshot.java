package net.wti.quest.api;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/// Immutable rendering values for one definition and its members in preorder.
/// Encoded keys retain full namespace, ancestry and key type; no mutable models escape.
public final class ChecklistSnapshot {
    private final Entry root;
    private final List<Entry> children;
    private final boolean canStart;

    public ChecklistSnapshot(final Entry root, final List<Entry> children, final boolean canStart) {
        this.root = root;
        this.children = Collections.unmodifiableList(new ArrayList<>(children));
        this.canStart = canStart;
    }

    public Entry getRoot() { return root; }
    public List<Entry> getChildren() { return children; }
    public boolean canStart() { return canStart; }

    /// Current source text when it differs from an active occurrence's authored snapshot.
    /// It is display-only: tools, drafts, and completions keep using the occurrence text.
    public static final class DefinitionText {
        private final String title, description;

        public DefinitionText(final String title, final String description) {
            this.title = title;
            this.description = description;
        }

        public String getTitle() { return title; }
        public String getDescription() { return description; }

        public boolean differsFrom(final String recordedTitle, final String recordedDescription) {
            return !Objects.equals(title, recordedTitle) || descriptionDiffersFrom(recordedDescription);
        }

        public boolean descriptionDiffersFrom(final String recordedDescription) {
            return !Objects.equals(description, recordedDescription)
                    && !(blank(description) && blank(recordedDescription));
        }

        private static boolean blank(final String value) {
            return value == null || value.trim().isEmpty();
        }
    }

    /// One immutable row. A null live key means no owner/day or no writable membership; acknowledged status can still be shown.
    public static final class Entry {
        private final String definitionKey, liveKey, title, description, memberId;
        private final int quantity;
        private final QuestStatus status;
        private final boolean started, canComplete;
        private final int nestingLevel;
        private final boolean waitingForChildren;
        private final Long finishedAtMillis;
        private final DefinitionText currentDefinitionText;

        public Entry(final String definitionKey, final String liveKey, final String title,
                     final String description, final int quantity, final QuestStatus status,
                     final boolean started, final boolean canComplete) {
            this(definitionKey, liveKey, title, description, quantity, status, started, canComplete, null);
        }

        /// memberId is the root-relative note path of slash-separated authored ChildRef IDs.
        /// A direct member retains its original ID. Every segment excludes slashes.
        /// Roots and projections without a verified membership intentionally supply null.
        public Entry(final String definitionKey, final String liveKey, final String title,
                     final String description, final int quantity, final QuestStatus status,
                     final boolean started, final boolean canComplete, final String memberId) {
            this(definitionKey, liveKey, title, description, quantity, status, started, canComplete,
                    memberId, 0, false);
        }

        public Entry(final String definitionKey, final String liveKey, final String title,
                     final String description, final int quantity, final QuestStatus status,
                     final boolean started, final boolean canComplete, final String memberId,
                     final int nestingLevel, final boolean waitingForChildren) {
            this(definitionKey, liveKey, title, description, quantity, status, started, canComplete, memberId,
                    nestingLevel, waitingForChildren, null);
        }

        /// finishedAtMillis is the current completion of a finished row, or the last unchecked one of an open row.
        public Entry(final String definitionKey, final String liveKey, final String title,
                     final String description, final int quantity, final QuestStatus status,
                     final boolean started, final boolean canComplete, final String memberId,

                     final int nestingLevel, final boolean waitingForChildren, final Long finishedAtMillis) {
            this(definitionKey, liveKey, title, description, quantity, status, started, canComplete,
                    memberId, nestingLevel, waitingForChildren, finishedAtMillis, null);
        }

        public Entry(final String definitionKey, final String liveKey, final String title,
                     final String description, final int quantity, final QuestStatus status,
                     final boolean started, final boolean canComplete, final String memberId,
                     final int nestingLevel, final boolean waitingForChildren, final Long finishedAtMillis,
                     final DefinitionText currentDefinitionText) {
            this.definitionKey = definitionKey;
            this.liveKey = liveKey;
            this.title = title;
            this.description = description;
            this.quantity = quantity;
            this.status = status;
            this.started = started;
            this.canComplete = canComplete;
            this.memberId = memberId;
            this.nestingLevel = nestingLevel;
            this.waitingForChildren = waitingForChildren;
            // The model codec writes an absent boxed number as zero.

            this.finishedAtMillis = finishedAtMillis == null || finishedAtMillis <= 0 ? null : finishedAtMillis;
            this.currentDefinitionText = started && liveKey != null
                    && (status == null || status == QuestStatus.ACTIVE)
                    && currentDefinitionText != null && currentDefinitionText.differsFrom(title, description)
                    ? currentDefinitionText : null;
        }

        public DefinitionText getCurrentDefinitionText() { return currentDefinitionText; }

        public String getMemberId() { return memberId; }
        /// Additional indentation below a direct member. Never used as an identity.
        public int getNestingLevel() { return nestingLevel; }
        public boolean isWaitingForChildren() { return waitingForChildren; }
        public String getDefinitionKey() { return definitionKey; }
        public String getLiveKey() { return liveKey; }
        public String getTitle() { return title; }
        public String getDescription() { return description; }
        public int getQuantity() { return quantity; }
        public QuestStatus getStatus() { return status; }
        public boolean isStarted() { return started; }
        public boolean isComplete() { return status == QuestStatus.FINISHED; }
        public boolean canComplete() { return canComplete; }
        public Long getFinishedAtMillis() { return finishedAtMillis; }
        /// The completion this open row was unchecked from; null when it was never checked.
        public Long getReopenedFrom() { return isComplete() ? null : finishedAtMillis; }
        /// Only an acknowledged completion has a time to undo.
        public boolean canUncheck() { return isComplete() && finishedAtMillis != null && liveKey != null; }
    }
}
