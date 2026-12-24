package net.wti.quest.impl;

import net.wti.quest.api.LiveQuest;
import net.wti.quest.api.QuestCompleted;
import net.wti.quest.api.QuestStatus;
import net.wti.time.api.ModelDay;
import xapi.model.api.ModelKey;
import xapi.model.service.ModelService;
import xapi.util.api.SuccessHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.function.LongSupplier;

/// Read-only preparation for reopening one completion. It loads the target, its history record and its
/// live ancestors, and never writes. Siblings and descendants are neither read nor changed.
///
/// An unchecked quest is ACTIVE and keeps the time it was completed at. That time names the generation:
/// a queued completion from before the uncheck carries an older one, so it can be refused.
public final class QuestUncheckPlanner {
    private final ModelService models;
    private final LongSupplier clock;

    public QuestUncheckPlanner(final ModelService models, final LongSupplier clock) {
        this.models = Objects.requireNonNull(models, "models");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /// completedAt must be the completion the user saw. A later completion is a conflict, never undone by guess.
    public void prepare(final ModelDay day, final ModelKey target, final long completedAt,
                        final SuccessHandler<Plan> callback) {
        final SuccessHandler<Plan> done = QuestProgressKeys.once(callback);
        try {
            QuestCompletionPlanner.validateTarget(models, day, target);
            final ModelKey dayKey = QuestProgressKeys.day(models, day);
            final ModelKey key = QuestProgressKeys.copy(models, target);
            final int dayNum = day.getDayNum();
            QuestProgressKeys.optional(models, LiveQuest.class, key, QuestProgressKeys.then(done, live -> {
                check(live, key, dayKey, dayNum);
                final boolean open = QuestCompletionPlanner.reopenedFrom(live) != null;
                if (!Objects.equals(live.getFinishedAtMillis(), completedAt)
                        || live.getStatus() != QuestStatus.FINISHED && !open) {
                    throw new IllegalStateException("This quest is no longer checked by that completion");
                }
                final ModelKey historyKey = QuestProgressKeys.copy(models, key.getParent())
                        .getChild(QuestCompleted.MODEL_QUEST_COMPLETED, key.getId()).setKeyType(key.getKeyType());
                QuestProgressKeys.optional(models, QuestCompleted.class, historyKey, QuestProgressKeys.then(done, history -> {
                    if (history == null || !Objects.equals(history.getOccurredAtMillis(), completedAt)) {
                        throw new IllegalStateException("The completion to uncheck has no matching history");
                    }
                    final Plan plan = new Plan(open ? live : reopen(live), history);
                    ancestors(key.getParent(), dayKey, dayNum, plan, done);
                }));
            }));
        } catch (final Throwable failure) {
            QuestProgressKeys.fail(done, failure);
        }
    }

    /// ALL_OF: a finished ancestor is no longer true once a descendant reopens. An open one is left alone.
    private void ancestors(final ModelKey key, final ModelKey day, final int dayNum, final Plan plan,
                           final SuccessHandler<Plan> done) {
        if (QuestProgressKeys.same(models, key, day)) {
            done.onSuccess(plan);
            return;
        }
        QuestProgressKeys.optional(models, LiveQuest.class, key, QuestProgressKeys.then(done, live -> {
            check(live, key, day, dayNum);
            if (live.getStatus() == QuestStatus.FINISHED) {
                plan.ancestors.add(reopen(live));
            }
            ancestors(key.getParent(), day, dayNum, plan, done);
        }));
    }

    private void check(final LiveQuest live, final ModelKey key, final ModelKey day, final int dayNum) {
        if (live == null) throw new IllegalStateException("Checklist member has not been started");
        QuestProgressKeys.definition(models, live.getSourceDefinitionKey());
        QuestProgressKeys.live(models, live, key, day, dayNum, live.getSourceDefinitionKey());
        new ChecklistProjectionService(models).supported(live);
        final QuestStatus status = live.getStatus();
        if (status != null && status != QuestStatus.ACTIVE && status != QuestStatus.FINISHED) {
            throw new IllegalStateException("This quest is not active or finished");
        }
    }

    private LiveQuest reopen(final LiveQuest live) {
        final Long finished = live.getFinishedAtMillis();
        if (finished == null || finished <= 0) {
            throw new IllegalStateException("Finished quest has no usable completion timestamp");
        }
        final LiveQuest open = models.create(LiveQuest.class);
        open.absorb(live);
        open.setKey(QuestProgressKeys.copy(models, live.getKey()));
        open.setParentDayKey(QuestProgressKeys.copy(models, live.getParentDayKey()));
        open.setSourceDefinitionKey(QuestProgressKeys.copy(models, live.getSourceDefinitionKey()));
        open.setTags(live.getTags() == null ? null : live.getTags().clone());
        open.setStatus(QuestStatus.ACTIVE);
        open.setUpdatedAtMillis(Math.max(clock.getAsLong(), finished));
        return open;
    }

    public static final class Plan {
        private final LiveQuest live;
        private final QuestCompleted history;
        private final List<LiveQuest> ancestors = new ArrayList<>();
        private Plan(final LiveQuest live, final QuestCompleted history) {
            this.live = live;
            this.history = history;
        }
        public LiveQuest getLive() { return live; }
        /// The superseded completion, unchanged. Committing it with the uncheck keeps the evidence in one receipt.
        public QuestCompleted getHistory() { return history; }
        /// Only the ancestors that must reopen, nearest first.
        public List<LiveQuest> getAncestors() { return Collections.unmodifiableList(ancestors); }
    }
}
