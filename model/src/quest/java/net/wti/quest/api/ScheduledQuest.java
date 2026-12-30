package net.wti.quest.api;

import xapi.annotation.model.IsModel;
import xapi.annotation.model.PersistenceStrategy;
import xapi.annotation.model.Persistent;
import xapi.model.api.KeyBuilder;
import xapi.model.api.Model;
import xapi.model.api.ModelKey;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Objects;
import java.util.UUID;

/**
 * Placement of one not-yet-started quest occurrence on a logical day. This model neither creates
 * a day-scoped LiveQuest nor changes a definition or completion record. The server owns writes.
 */
@IsModel(
        modelType = ScheduledQuest.MODEL_SCHEDULED_QUEST,
        persistence = @Persistent(strategy = PersistenceStrategy.Remote),
        propertyOrder = {"sourceDefinitionKey", "dueDayIndex"}
)
public interface ScheduledQuest extends Model {

    String MODEL_SCHEDULED_QUEST = "qsched";

    /**
     * A fresh root key in the progress owner's namespace. Its id includes the exact definitions
     * namespace and occurrence UUID, never the current due date or definition id.
     */
    static ModelKey newKey(final String owner, final String definitions, final UUID occurrence) {
        if (!canonicalNamespace(owner) || !canonicalNamespace(definitions)) {
            throw new IllegalArgumentException("Invalid schedule scope");
        }
        final byte[] board = definitions.getBytes(StandardCharsets.UTF_8);
        // The versioned unpadded encoding plus delimiter and UUID gives one reversible filename
        // component. Cap it at 240 bytes, below the existing Linux model component limit of 255.
        if (board.length > 150) throw new IllegalArgumentException("Schedule board identity too long");
        final String id = "b1." + Base64.getUrlEncoder().withoutPadding().encodeToString(board)
                + "." + Objects.requireNonNull(occurrence, "occurrence");
        return KeyBuilder.build(owner, MODEL_SCHEDULED_QUEST).withType(ModelKey.KEY_TYPE_STRING).buildKey(id);
    }

    static boolean canonicalNamespace(final String value) {
        if (value == null || value.isEmpty() || value.indexOf('\\') >= 0 || value.indexOf('*') >= 0
                || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) return false;
        for (int i = 0; i < value.length(); i++) if (Character.isISOControl(value.charAt(i))) return false;
        for (final String segment : value.split("/", -1)) {
            if (segment.isEmpty() || ".".equals(segment) || "..".equals(segment)) return false;
        }
        return true;
    }

    /** Stable reference to the canonical qdef key within the expected definitions namespace. */
    ModelKey getSourceDefinitionKey();
    ScheduledQuest setSourceDefinitionKey(ModelKey key);

    /** Logical DayIndex from the server's configured day clock, not an epoch or part of the key. */
    Integer getDueDayIndex();
    ScheduledQuest setDueDayIndex(Integer day);

    /**
     * Validate a fully populated image before use in the supplied scope. Authorization, source
     * existence, the immutability of the source across revisions and allowable days remain server policy.
     */
    static void requireIdentity(final ScheduledQuest row, final String owner, final String definitions, final UUID occurrence) {
        Objects.requireNonNull(row, "row");
        final ModelKey expected = newKey(owner, definitions, occurrence);
        final ModelKey key = row.getKey();
        final ModelKey source = row.getSourceDefinitionKey();
        if (key == null || key.getParent() != null || key.getKeyType() != ModelKey.KEY_TYPE_STRING
                || !expected.getNamespace().equals(key.getNamespace()) || !expected.getKind().equals(key.getKind())
                || !expected.getId().equals(key.getId())
                || source == null || source.getParent() != null || source.getKeyType() != ModelKey.KEY_TYPE_STRING
                || !definitions.equals(source.getNamespace()) || !QuestDefinition.MODEL_QUEST_DEFINITION.equals(source.getKind())
                || !source.isComplete() || row.getDueDayIndex() == null) {
            throw new IllegalArgumentException("Invalid schedule identity");
        }
    }
}
