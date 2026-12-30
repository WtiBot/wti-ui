package net.wti.quest.impl;

import net.wti.quest.api.ChecklistSnapshot;
import net.wti.quest.api.ChildRef;
import net.wti.quest.api.ChildRole;
import net.wti.quest.api.ChildStartPolicy;
import net.wti.quest.api.CompletionPolicy;
import net.wti.quest.api.HasRequirements;
import net.wti.quest.api.LiveQuest;
import net.wti.quest.api.QuestDefinition;
import net.wti.quest.api.QuestStatus;
import net.wti.time.api.ModelDay;
import xapi.model.api.ModelKey;
import xapi.model.service.ModelService;
import xapi.model.service.ModelServiceWithCreateIfAbsent;
import xapi.time.X_Time;
import xapi.util.api.SuccessHandler;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.BooleanSupplier;

/// Explicit read/start operations for parallel ALL_OF checklists and authored descendants.
/// Loading never writes. Starting fills confirmed missing progress and preserves existing
/// terminal records. Callbacks stay on the model service thread; the application dispatches UI work.
/// Available conditional creation preserves racing progress; legacy providers remain non-atomic.
/// This is not an atomic multi-record start or completion transaction.
public final class ChecklistProjectionService {
    static final int MAX_DEPTH = 20;
    private final ModelService models;

    public ChecklistProjectionService(final ModelService models) {
        this.models = Objects.requireNonNull(models, "models");
    }

    /// Browse membership without choosing an owner or starting a run.
    public void loadDefinition(final ModelKey definition, final SuccessHandler<ChecklistSnapshot> callback) {
        final SuccessHandler<ChecklistSnapshot> done = QuestProgressKeys.once(callback);
        inspect(null, definition, QuestProgressKeys.then(done, plan -> done.onSuccess(plan.snapshot())));
    }

    /// Read membership and current progress without starting any missing occurrences.
    public void load(final ModelDay day, final ModelKey definition,
                     final SuccessHandler<ChecklistSnapshot> callback) {
        final SuccessHandler<ChecklistSnapshot> done = QuestProgressKeys.once(callback);
        if (day == null) {
            QuestProgressKeys.fail(done, new IllegalArgumentException("Explicit owner/day required"));
            return;
        }
        inspect(day, definition, QuestProgressKeys.then(done, plan -> done.onSuccess(plan.snapshot())));
    }

    /// Start only after an explicit user action. Partial acknowledged starts can be retried.
    public void start(final ModelDay day, final ModelKey definition,
                      final SuccessHandler<ChecklistSnapshot> callback) {
        start(day, definition, () -> true, callback);
    }

    /** A disposed run may finish its submitted write, but cannot submit the next write. */
    public void start(final ModelDay day, final ModelKey definition, final BooleanSupplier current,
                      final SuccessHandler<ChecklistSnapshot> callback) {
        final SuccessHandler<ChecklistSnapshot> done = QuestProgressKeys.once(callback);
        if (day == null) {
            QuestProgressKeys.fail(done, new IllegalArgumentException("Explicit owner/day required"));
            return;
        }
        final ModelServiceWithCreateIfAbsent creator;
        try {
            creator = QuestProgressKeys.creator(models);
        } catch (final Throwable failure) {
            QuestProgressKeys.fail(done, failure);
            return;
        }
        inspect(day, definition, QuestProgressKeys.then(done, plan -> {
            final String failure = plan.startFailure();
            if (failure != null) {
                if (plan.hasRestrictedImports()) {
                    throw new UnsupportedOperationException(failure);
                }
                throw new IllegalStateException(failure);
            }
            fill(plan, 0, current, creator, done);
        }));
    }

    void inspect(final ModelDay day, final ModelKey definition, final SuccessHandler<ChecklistPlan> callback) {
        final SuccessHandler<ChecklistPlan> done = QuestProgressKeys.once(callback);
        try {
            QuestProgressKeys.definition(models, definition);
            final ModelKey definitionCopy = QuestProgressKeys.copy(models, definition);
            final ChecklistPlan plan = new ChecklistPlan(models, day == null ? null : QuestProgressKeys.day(models, day),
                    day == null ? 0 : day.getDayNum());
            QuestProgressKeys.optional(models, QuestDefinition.class, definitionCopy, QuestProgressKeys.then(done, root -> {
                if (root == null) {
                    throw new IllegalStateException("Checklist definition is missing");
                }
                supported(root);
                if (root.getCompletionPolicy() != null && root.getCompletionPolicy() != CompletionPolicy.ALL_OF) {
                    throw new UnsupportedOperationException("Only ALL_OF checklists are supported");
                }
                final ModelKey rootLive = plan.day == null ? null : plan.day.getChild(LiveQuest.MODEL_LIVE_QUEST, root.getKey().getId());
                plan.items.add(new ChecklistPlanItem(root, rootLive, 1, root.getTags()));
                final List<ChildRef> children = new ArrayList<>();
                final Set<String> identities = new HashSet<>();
                final Set<String> ids = new HashSet<>();
                final Set<String> seenMemberIds = new HashSet<>();
                final Set<String> ambiguousMemberIds = new HashSet<>();
                if (root.getChildren() != null) {
                    for (final ChildRef child : root.getChildren()) {
                        if (child == null) {
                            throw new IllegalArgumentException("Null checklist member");
                        }
                        QuestProgressKeys.definition(models, child.getDefinitionKey());
                        final String identity = QuestProgressKeys.encoded(models, child.getDefinitionKey());
                        if (QuestProgressKeys.same(models, root.getKey(), child.getDefinitionKey())
                                || !identities.add(identity) || !ids.add(child.getDefinitionKey().getId())) {
                            throw new UnsupportedOperationException("Cyclic or duplicate checklist member");
                        }
                        if ((child.getRole() != null && child.getRole() != ChildRole.PARALLEL)
                                || (child.getStartPolicy() != null && child.getStartPolicy() != ChildStartPolicy.AFTER_PARENT_START)
                                || (child.getQuantity() != null && child.getQuantity() <= 0)) {
                            throw new UnsupportedOperationException(
                                    "Only positive-quantity parallel members starting with the parent are supported");
                        }
                        final String memberId = noteMemberId(child);
                        if (memberId != null && !seenMemberIds.add(memberId)) ambiguousMemberIds.add(memberId);
                        children.add(child);
                    }
                }
                ids.add(root.getKey().getId());
                loadChildren(plan, plan.items.get(0), children, ambiguousMemberIds, ids, 0,
                        QuestProgressKeys.then(done, ignored -> loadProgress(plan, 0, done)));
            }));
        } catch (final Throwable failure) {
            QuestProgressKeys.fail(done, failure);
        }
    }

    private void loadChildren(final ChecklistPlan plan, final ChecklistPlanItem parent, final List<ChildRef> children,
                              final Set<String> ambiguousMemberIds, final Set<String> ids, final int index,
                              final SuccessHandler<ChecklistPlan> done) {
        if (index == children.size()) {
            done.onSuccess(plan);
            return;
        }
        final ChildRef reference = children.get(index);
        final ModelKey definition = QuestProgressKeys.copy(models, reference.getDefinitionKey());
        QuestProgressKeys.optional(models, QuestDefinition.class, definition, QuestProgressKeys.then(done, child -> {
            if (child == null) {
                throw new IllegalStateException("Checklist member definition is missing");
            }
            supported(child);
            final ModelKey live = parent.key == null ? null : parent.key.getChild(LiveQuest.MODEL_LIVE_QUEST, child.getKey().getId());
            final Set<String> tags = new LinkedHashSet<>();
            if (Boolean.TRUE.equals(reference.getInheritTags())) {
                addTags(tags, parent.definition.getTags());
            }
            addTags(tags, child.getTags());
            addTags(tags, reference.getAdditionalTags());
            final String memberId = noteMemberId(reference);
            // Direct addresses remain unchanged. An unverified ancestor makes its
            // whole path unusable, even if the last member has a valid ID.
            final String notePath;
            if (parent.depth == 0) {
                notePath = ambiguousMemberIds.contains(memberId) ? null : memberId;
            } else {
                notePath = parent.memberId == null || memberId == null ? null : parent.memberId + "/" + memberId;
            }
            final ChecklistPlanItem item = new ChecklistPlanItem(child, live,
                    reference.getQuantity() == null ? 1 : reference.getQuantity(), tags.toArray(new String[0]),
                    notePath, parent.depth + 1);
            plan.items.add(item);
            if (child.getChildren() == null || child.getChildren().isEmpty()) {
                loadChildren(plan, parent, children, ambiguousMemberIds, ids, index + 1, done);
                return;
            }
            final List<ChildRef> nested = nestedChildren(plan, item, ids);
            loadChildren(plan, item, nested, ambiguousMemberIds, ids, 0, QuestProgressKeys.then(done,
                    ignored -> loadChildren(plan, parent, children, ambiguousMemberIds, ids, index + 1, done)));
        }));
    }

    /// Distinguish generated pairs from stable imported edges before deciding whether
    /// the complete tree supports progress. A malformed generated pair cannot fall back.
    private List<ChildRef> nestedChildren(final ChecklistPlan plan, final ChecklistPlanItem parent,
                                         final Set<String> ids) {
        final QuestDefinition definition = parent.definition;
        if (parent.depth >= MAX_DEPTH || definition.getCompletionPolicy() != CompletionPolicy.ALL_OF) {
            throw new UnsupportedOperationException("Unsupported nested checklist");
        }
        final List<ChildRef> result = new ArrayList<>();
        final Set<String> members = new HashSet<>();
        for (final ChildRef edge : definition.getChildren()) {
            if (edge == null) {
                throw new IllegalArgumentException("Missing member");
            }
            final ModelKey key = edge.getDefinitionKey();
            QuestProgressKeys.definition(models, key);
            final String id = key.getId();
            if (key.getParent() != null || !definition.getKey().getNamespace().equals(key.getNamespace())
                    || edge.getRole() != ChildRole.PARALLEL
                    || edge.getStartPolicy() != ChildStartPolicy.AFTER_PARENT_START
                    || !Integer.valueOf(1).equals(edge.getQuantity()) || !ids.add(id)) {
                throw new UnsupportedOperationException("Unsupported or duplicate nested member");
            }
            final String memberId = noteMemberId(edge);
            if (memberId == null || !members.add(memberId)) {
                throw new UnsupportedOperationException("Missing or duplicate nested member id");
            }
            // A quest made at the top level keeps its own id when it is moved below another.
            if (generated(id)) {
                if (!("member-" + id.substring(id.indexOf("quest-") + 6)).equals(memberId)) {
                    throw new UnsupportedOperationException("Unsupported or duplicate nested member");
                }
            } else if (key.getKeyType() == ModelKey.KEY_TYPE_STRING
                    && stableIdentifier(id)) {
                plan.imported.add(id);
            } else {
                throw new UnsupportedOperationException("Unsupported or duplicate nested member");
            }
            if (plan.imported.contains(definition.getKey().getId())) {
                plan.imported.add(id);
            }
            result.add(edge);
        }
        return result;
    }

    /// Match authored direct-member note addresses; never derive this identity from progress or position.
    private static String noteMemberId(final ChildRef child) {
        final ModelKey key = child.getKey();
        if (key == null || !"qchild".equals(key.getKind()) || key.getParent() != null || !"".equals(key.getNamespace())) {
            return null;
        }
        final String id = key.getId();
        // ModelList.ensureKey can mint an unscoped qchild local-<counter> when no ID was authored.
        // The durable key has no provenance bit; do not offer Notes for that ambiguous form.
        return stableIdentifier(id) ? id : null;
    }

    private static boolean generated(final String id) {
        return id.matches("(sub)?quest-[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");
    }

    /// Only a wholly stable imported tree can use the ordinary owner/day progress path.
    /// Its member paths identify notes, never permission to edit definitions.
    private static boolean stableImport(final ChecklistPlan plan) {
        final String namespace = plan.items.get(0).definition.getKey().getNamespace();
        for (final ChecklistPlanItem item : plan.items) {
            final ModelKey key = item.definition.getKey();
            if (key.getParent() != null || key.getKeyType() != ModelKey.KEY_TYPE_STRING
                    || !Objects.equals(namespace, key.getNamespace()) || !stableIdentifier(key.getId())
                    || generated(key.getId()) || (item.depth > 0 && item.memberId == null)) {
                return false;
            }
        }
        return true;
    }

    private static boolean stableIdentifier(final String id) {
        return id != null && id.matches("[A-Za-z0-9_-]{1,128}") && !id.matches("local--?[0-9]+");
    }

    private void loadProgress(final ChecklistPlan plan, final int index, final SuccessHandler<ChecklistPlan> done) {
        if (plan.day == null || index == plan.items.size()) {
            if (!plan.imported.isEmpty() && (plan.day == null || !stableImport(plan))) {
                plan.restrictImportedProgress();
            }
            done.onSuccess(plan);
            return;
        }
        final ChecklistPlanItem item = plan.items.get(index);
        QuestProgressKeys.optional(models, LiveQuest.class, item.key, QuestProgressKeys.then(done, live -> {
            if (live != null) {
                QuestProgressKeys.live(models, live, item.key, plan.day, plan.dayNum, item.definition.getKey());
                supported(live);
            }
            item.live = live;
            loadProgress(plan, index + 1, done);
        }));
    }

    private void fill(final ChecklistPlan plan, final int index, final BooleanSupplier current,
                      final ModelServiceWithCreateIfAbsent creator, final SuccessHandler<ChecklistSnapshot> done) {
        QuestProgressKeys.current(current);
        if (index == plan.items.size()) {
            done.onSuccess(plan.snapshot());
            return;
        }
        final ChecklistPlanItem item = plan.items.get(index);
        if (item.live != null) {
            fill(plan, index + 1, current, creator, done);
            return;
        }
        final ModelKey sourceDefinition = QuestProgressKeys.copy(models, item.definition.getKey());
        final LiveQuest live = models.create(LiveQuest.class);
        live.setKey(QuestProgressKeys.copy(models, item.key));
        live.setParentDayKey(QuestProgressKeys.copy(models, plan.day));
        live.setDayIndex(plan.dayNum);
        live.setLiveKey(item.key.getId());
        live.setSourceDefinitionKey(QuestProgressKeys.copy(models, sourceDefinition));
        live.setTitle(item.definition.getTitle());
        live.setDescription(item.definition.getDescription());
        live.setTags(item.tags == null ? null : item.tags.clone());
        live.setEffectivePriority(item.definition.getPriority());
        live.setDeadlineMillis(0L);
        live.setSkip(false);
        live.setStatus(QuestStatus.ACTIVE);
        final long now = X_Time.nowMillisLong();
        live.setCreatedAtMillis(now);
        live.setUpdatedAtMillis(now);
        QuestProgressKeys.createMissing(models, creator, live, QuestProgressKeys.then(done, saved -> {
            QuestProgressKeys.live(models, saved, item.key, plan.day, plan.dayNum, sourceDefinition);
            supported(saved);
            item.live = saved;
            final String failure = plan.startFailure();
            if (failure != null) {
                throw new IllegalStateException(failure);
            }
            fill(plan, index + 1, current, creator, done);
        }));
    }

    /// This MVP has no requirement/ACL evaluator; never silently ignore configured restrictions.
    void supported(final HasRequirements model) {
        // A declared empty ACL denies everyone under HasAcl; it is not unrestricted.
        if (model.getToSee() != null || model.getToStart() != null
                || model.getToComplete() != null || model.getToEdit() != null
                || model.getAllowedUsers() != null || model.getAllowedGroups() != null) {
            throw new UnsupportedOperationException("Checklist requirements and ACL rules need an evaluator");
        }
    }

    private static void addTags(final Set<String> tags, final String[] values) {
        if (values != null) {
            for (final String value : values) {
                if (value != null) {
                    tags.add(value);
                }
            }
        }
    }

}
