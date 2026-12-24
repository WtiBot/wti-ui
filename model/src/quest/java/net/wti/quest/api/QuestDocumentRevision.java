package net.wti.quest.api;

import java.util.Objects;
import xapi.model.api.ModelKey;
import xapi.model.service.ModelService;

/// Exact detached .wti content reference: revision is a child key of the stable document key.
/// A key is not a permission. Neither the quest model nor this value embeds the document bytes.
public final class QuestDocumentRevision {
    public static final String DOCUMENT = "qdoc", REVISION = "qdoc-rev";
    private final String namespace, documentId, revision;

    public QuestDocumentRevision(final String namespace, final String documentId, final String revision) {
        if (namespace == null || !namespace.matches("[A-Za-z0-9_-]{1,128}")
                || documentId == null || !documentId.matches("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}")
                || revision == null || !revision.matches("[A-Za-z0-9_-]{1,96}")) {
            throw new IllegalArgumentException("Invalid quest document revision");
        }
        this.namespace = namespace;
        this.documentId = documentId;
        this.revision = revision;
    }

    public static QuestDocumentRevision from(final ModelKey leaf) {
        final ModelKey parent = leaf == null ? null : leaf.getParent();
        if (parent == null || parent.getParent() != null || !REVISION.equals(leaf.getKind())
                || !DOCUMENT.equals(parent.getKind()) || !Objects.equals(parent.getNamespace(), leaf.getNamespace())
                || parent.getKeyType() != ModelKey.KEY_TYPE_STRING || leaf.getKeyType() != ModelKey.KEY_TYPE_STRING) {
            throw new IllegalArgumentException("Invalid quest document revision key");
        }
        return new QuestDocumentRevision(parent.getNamespace(), parent.getId(), leaf.getId());
    }

    public ModelKey toKey(final ModelService models) {
        final ModelKey parent = models.newKey(namespace, DOCUMENT, documentId).setKeyType(ModelKey.KEY_TYPE_STRING);
        return models.newKey(namespace, REVISION, revision).setKeyType(ModelKey.KEY_TYPE_STRING).setParent(parent);
    }

    public String namespace() { return namespace; }
    public String documentId() { return documentId; }
    public String revision() { return revision; }

    @Override public boolean equals(final Object value) {
        if (!(value instanceof QuestDocumentRevision)) return false;
        final QuestDocumentRevision other = (QuestDocumentRevision) value;
        return namespace.equals(other.namespace) && documentId.equals(other.documentId) && revision.equals(other.revision);
    }

    @Override public int hashCode() {
        return Objects.hash(namespace, documentId, revision);
    }
}
