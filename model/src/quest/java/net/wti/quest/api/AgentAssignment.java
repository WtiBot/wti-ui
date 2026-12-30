package net.wti.quest.api;

import xapi.annotation.model.IsModel;
import xapi.annotation.model.PersistenceStrategy;
import xapi.annotation.model.Persistent;
import xapi.model.api.KeyBuilder;
import xapi.model.api.Model;
import xapi.model.api.ModelKey;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/// Server-owned progress for one seat's attempt. Activity and replies can change
/// independently of the referenced definition and without moving the assignment.
@IsModel(
        modelType = AgentAssignment.MODEL_AGENT_ASSIGNMENT,
        persistence = @Persistent(strategy = PersistenceStrategy.Remote),
        propertyOrder = {"sourceDefinitionKey", "seatId", "attemptId", "status",
                "lastActivityAt", "evidenceRef", "replyState", "contractRev", "definitionRevision"}
)
public interface AgentAssignment extends Model {

    String MODEL_AGENT_ASSIGNMENT = "qassign";

    /// A fresh root key scoped to the progress owner and exact definition, seat and attempt.
    static ModelKey newKey(final String owner, final ModelKey source, final String seatId, final String attemptId) {
        if (!ScheduledQuest.canonicalNamespace(owner) || source == null || source.getParent() != null
                || source.getKeyType() != ModelKey.KEY_TYPE_STRING || !source.isComplete()
                || !QuestDefinition.MODEL_QUEST_DEFINITION.equals(source.getKind())
                || !ScheduledQuest.canonicalNamespace(source.getNamespace())) {
            throw new IllegalArgumentException("Invalid assignment scope");
        }
        // Encode each field separately so punctuation cannot change field boundaries.
        // Keep the resulting ASCII filename within the same budget as a schedule key.
        final Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        final StringBuilder id = new StringBuilder("a1");
        for (final String part : new String[]{source.getNamespace(), source.getId(), seatId, attemptId}) {
            if (part == null || part.trim().isEmpty() || !StandardCharsets.UTF_8.newEncoder().canEncode(part)) {
                throw new IllegalArgumentException("Invalid assignment identifier");
            }
            id.append('.').append(encoder.encodeToString(part.getBytes(StandardCharsets.UTF_8)));
            if (id.length() > 240) {
                throw new IllegalArgumentException("Assignment identity too long");
            }
        }
        return KeyBuilder.build(owner, MODEL_AGENT_ASSIGNMENT).withType(ModelKey.KEY_TYPE_STRING).buildKey(id.toString());
    }

    /// Check a stored image against the caller's expected identity. The server checks
    /// access, source existence and permitted state transitions separately.
    static void requireIdentity(final AgentAssignment row, final String owner, final ModelKey source,
                                final String seatId, final String attemptId) {
        final ModelKey expected = newKey(owner, source, seatId, attemptId);
        final ModelKey key = row == null ? null : row.getKey();
        if (key == null || key.getParent() != null || key.getKeyType() != ModelKey.KEY_TYPE_STRING
                || !owner.equals(key.getNamespace()) || !MODEL_AGENT_ASSIGNMENT.equals(key.getKind())
                || !expected.getId().equals(key.getId())
                || !expected.getId().equals(newKey(owner, row.getSourceDefinitionKey(),
                        row.getSeatId(), row.getAttemptId()).getId())
                || row.getStatus() == null || row.getStatus().trim().isEmpty() || row.getLastActivityAt() == null
                || (row.getContractRev() != null && row.getContractRev() < 0)
                || (row.getDefinitionRevision() != null && !row.getDefinitionRevision().matches("[0-9a-f]{40}"))) {
            throw new IllegalArgumentException("Invalid assignment identity");
        }
    }

    /// Canonical root definition for this attempt.
    ModelKey getSourceDefinitionKey();
    AgentAssignment setSourceDefinitionKey(ModelKey key);

    String getSeatId();
    AgentAssignment setSeatId(String seatId);

    String getAttemptId();
    AgentAssignment setAttemptId(String attemptId);

    String getStatus();
    AgentAssignment setStatus(String status);

    /// Server timestamp in epoch milliseconds.
    Long getLastActivityAt();
    AgentAssignment setLastActivityAt(Long lastActivityAt);

    String getEvidenceRef();
    AgentAssignment setEvidenceRef(String evidenceRef);

    String getReplyState();
    AgentAssignment setReplyState(String replyState);

    /// A positive value pins the contract `outcomeRev` at creation. Later contract edits
    /// do not alter existing attempts. Null and zero both mean unpinned because the
    /// numeric codec reloads a missing revision as zero.
    Integer getContractRev();
    AgentAssignment setContractRev(Integer contractRev);

    /// Full lowercase Git commit SHA for the definition that supplies the criterion keys,
    /// or null when the definition revision is unpinned.
    String getDefinitionRevision();
    AgentAssignment setDefinitionRevision(String revision);
}
