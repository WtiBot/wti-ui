package net.wti.quest.model.impl;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.wti.quest.api.LiveQuest;
import net.wti.quest.api.ModelQuest;
import net.wti.quest.api.QuestDefinition;
import net.wti.quest.api.QuestDocumentRevision;
import xapi.model.api.ModelKey;
import xapi.model.service.ModelService;

/// Access-checked read boundary for attached WTI documents. A trusted server adapter must supply
/// grants from the authenticated actor and read models from an authorized, pinned board snapshot.
/// This class neither exposes a route nor authorizes any existing notes/progress credential.
public final class QuestDocumentReader {
    public static final int MAX_ATTACHMENTS = 32, MAX_DOCUMENT_BYTES = 65536;
    public enum Scope { SHARED, THIS_RUN }

    public interface Access {
        boolean mayReadQuest(String exactQuestKey);
        /// Verify this attachment revision is readable through this exact owning quest, not merely by ID.
        boolean mayReadAttachment(String exactOwningQuestKey, QuestDocumentRevision revision);
    }

    public interface Source {
        ModelQuest<?> quest(String exactQuestKey) throws IOException;
        Document document(String exactOwningQuestKey, QuestDocumentRevision revision) throws IOException;
    }

    public static final class Document {
        private final QuestDocumentRevision revision;
        private final byte[] bytes;

        public Document(final QuestDocumentRevision revision, final byte[] bytes) {
            this.revision = Objects.requireNonNull(revision);
            if (bytes == null || bytes.length > MAX_DOCUMENT_BYTES) throw new IllegalArgumentException("Invalid document");
            this.bytes = bytes.clone();
        }

        public QuestDocumentRevision revision() { return revision; }
        public byte[] bytes() { return bytes.clone(); }
    }

    private final ModelService modelKeys;
    private final Access access;
    private final Source source;

    public QuestDocumentReader(final ModelService modelKeys, final Access access, final Source source) {
        this.modelKeys = Objects.requireNonNull(modelKeys);
        this.access = Objects.requireNonNull(access);
        this.source = Objects.requireNonNull(source);
    }

    public List<QuestDocumentRevision> list(final ModelKey quest, final Scope scope) throws IOException {
        final Selection selection = select(quest, scope);
        check(selection);
        return selection.refs;
    }

    public Document open(final ModelKey quest, final Scope scope, final QuestDocumentRevision wanted) throws IOException {
        final Selection selection = select(quest, scope);
        if (wanted == null || !selection.refs.contains(wanted)) throw unavailable();
        check(selection);
        final Document result;
        try {
            result = source.document(selection.owner, wanted);
        } catch (IOException unavailable) {
            throw unavailable();
        }
        if (result == null || !wanted.equals(result.revision())) throw unavailable();
        check(selection);
        return result;
    }

    private Selection select(final ModelKey request, final Scope scope) throws IOException {
        if (scope == null || request == null || !request.isComplete()
                || !(QuestDefinition.MODEL_QUEST_DEFINITION.equals(request.getKind())
                     || LiveQuest.MODEL_LIVE_QUEST.equals(request.getKind()))) throw unavailable();
        final String requested = modelKeys.keyToString(request);
        final ModelQuest<?> model = read(requested);
        final String owner;
        final ModelKey[] keys;
        if (model instanceof QuestDefinition && QuestDefinition.MODEL_QUEST_DEFINITION.equals(request.getKind())
                && request.getParent() == null && scope == Scope.SHARED) {
            owner = requested;
            keys = ((QuestDefinition) model).getSharedAttachmentKeys();
        } else if (model instanceof LiveQuest && LiveQuest.MODEL_LIVE_QUEST.equals(request.getKind())) {
            final LiveQuest live = (LiveQuest) model;
            if (scope == Scope.THIS_RUN) {
                owner = requested;
                keys = live.getRunAttachmentKeys();
            } else {
                // This is the loaded occurrence's authoritative source, never supplied by the caller.
                final ModelKey definition = live.getSourceDefinitionKey();
                if (definition == null || !definition.isComplete() || definition.getParent() != null
                        || !QuestDefinition.MODEL_QUEST_DEFINITION.equals(definition.getKind())) throw unavailable();
                owner = modelKeys.keyToString(definition);
                final ModelQuest<?> shared = read(owner);
                if (!(shared instanceof QuestDefinition)) throw unavailable();
                keys = ((QuestDefinition) shared).getSharedAttachmentKeys();
            }
        } else {
            throw unavailable();
        }
        final List<QuestDocumentRevision> refs = new ArrayList<>();
        final Set<List<String>> docs = new HashSet<>();
        if (keys != null) {
            if (keys.length > MAX_ATTACHMENTS) throw unavailable();
            for (final ModelKey ref : keys) {
                final QuestDocumentRevision revision;
                try {
                    revision = QuestDocumentRevision.from(ref);
                } catch (IllegalArgumentException invalid) {
                    throw unavailable();
                }
                if (!docs.add(java.util.Arrays.asList(revision.namespace(), revision.documentId()))) throw unavailable();
                refs.add(revision);
            }
        }
        return new Selection(requested, owner, Collections.unmodifiableList(refs));
    }

    private ModelQuest<?> read(final String id) throws IOException {
        if (!access.mayReadQuest(id)) throw unavailable();
        final ModelQuest<?> model;
        try {
            model = source.quest(id);
        } catch (IOException unavailable) {
            throw unavailable();
        }
        if (model == null || model.getKey() == null || !id.equals(modelKeys.keyToString(model.getKey()))) throw unavailable();
        return model;
    }

    private void check(final Selection selection) throws IOException {
        if (!access.mayReadQuest(selection.requested) ||
                !selection.requested.equals(selection.owner) && !access.mayReadQuest(selection.owner)) throw unavailable();
        for (final QuestDocumentRevision ref : selection.refs) {
            if (!access.mayReadAttachment(selection.owner, ref)) throw unavailable();
        }
    }

    private static IOException unavailable() {
        return new IOException("Quest attachment unavailable");
    }

    private static final class Selection {
        private final String requested, owner;
        private final List<QuestDocumentRevision> refs;
        private Selection(final String requested, final String owner, final List<QuestDocumentRevision> refs) {
            this.requested = requested;
            this.owner = owner;
            this.refs = refs;
        }
    }
}
