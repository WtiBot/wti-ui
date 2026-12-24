package net.wti.quest.api;

import xapi.model.api.ModelKey;
import xapi.util.api.SuccessHandler;

/// Optional acknowledged atomic history/live completion; capability is configuration, not health.
public interface QuestAtomicCompletion {
    boolean supportsAtomicCompletion();
    void complete(ModelKey day, ModelKey live, SuccessHandler<QuestCompletionResult> callback);

    /// Complete an occurrence that was unchecked from the completion at reopenedFrom; null is a first completion.
    default void complete(final ModelKey day, final ModelKey live, final Long reopenedFrom,
                          final SuccessHandler<QuestCompletionResult> callback) {
        if (reopenedFrom != null) throw new UnsupportedOperationException("This provider cannot complete an unchecked quest");
        complete(day, live, callback);
    }

    default boolean supportsUncheck() { return false; }

    /// Reopen exactly the completion recorded at completedAt, and every finished ancestor it invalidates.
    default void uncheck(final ModelKey day, final ModelKey live, final long completedAt,
                         final SuccessHandler<QuestCompletionResult> callback) {
        throw new UnsupportedOperationException("This provider cannot uncheck quests");
    }
}
