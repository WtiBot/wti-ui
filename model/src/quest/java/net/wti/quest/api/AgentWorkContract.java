package net.wti.quest.api;

import xapi.annotation.model.IsModel;
import xapi.annotation.model.PersistenceStrategy;
import xapi.annotation.model.Persistent;
import xapi.model.api.KeyBuilder;
import xapi.model.api.Model;
import xapi.model.api.ModelKey;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

/// Expected outcome and proof requirements for one owner's use of a quest definition.
/// The contract and its verification proofs apply to a fully qualified Git branch reference
/// such as `refs/heads/main`, never a tag, pull-request number, or bare commit SHA.
/// The definition and its access requirements remain independent of this contract.
@IsModel(
        modelType = AgentWorkContract.MODEL_AGENT_WORK_CONTRACT,
        persistence = @Persistent(strategy = PersistenceStrategy.Remote),
        propertyOrder = {"sourceDefinitionKey", "outcomeRev", "expectedRef", "criteria"}
)
public interface AgentWorkContract extends Model {
    String MODEL_AGENT_WORK_CONTRACT = "qcontract";

    /// Revisions share a stable root key. Encode the two source fields separately
    /// so punctuation in either field cannot move the boundary.
    static ModelKey newKey(final String owner, final ModelKey source) {
        if (!ScheduledQuest.canonicalNamespace(owner) || source == null || source.getParent() != null
                || source.getKeyType() != ModelKey.KEY_TYPE_STRING || !source.isComplete()
                || !QuestDefinition.MODEL_QUEST_DEFINITION.equals(source.getKind())
                || !ScheduledQuest.canonicalNamespace(source.getNamespace())
                || source.getId() == null || !StandardCharsets.UTF_8.newEncoder().canEncode(source.getId())) {
            throw new IllegalArgumentException("Invalid contract scope");
        }
        final Base64.Encoder encoder = Base64.getUrlEncoder().withoutPadding();
        final String id = "c1." + encoder.encodeToString(source.getNamespace().getBytes(StandardCharsets.UTF_8))
                + "." + encoder.encodeToString(source.getId().getBytes(StandardCharsets.UTF_8));
        if (id.length() > 240) {
            throw new IllegalArgumentException("Contract identity too long");
        }
        return KeyBuilder.build(owner, MODEL_AGENT_WORK_CONTRACT).withType(ModelKey.KEY_TYPE_STRING).buildKey(id);
    }

    /// Encode the validated criteria in canonical order without changing the input.
    static String[] canonicalCriteria(final String[] criteria) {
        final Map<String, List<String>> parsed = parseCriteria(criteria);
        final String[] canonical = new String[parsed.size()];
        int index = 0;
        for (final Map.Entry<String, List<String>> entry : parsed.entrySet()) {
            canonical[index++] = entry.getKey() + ":" + String.join(",", entry.getValue());
        }
        return canonical;
    }

    /// Sort criterion IDs and distinct proof kinds lexicographically in an immutable snapshot.
    static Map<String, List<String>> parseCriteria(final String[] criteria) {
        if (criteria == null || criteria.length == 0 || criteria.length > 128) {
            throw new IllegalArgumentException("Invalid criterion count");
        }
        final Pattern name = Pattern.compile("[a-zA-Z0-9][a-zA-Z0-9._-]{0,127}");
        final Map<String, List<String>> result = new TreeMap<>();
        for (final String entry : criteria) {
            final int colon = entry == null ? -1 : entry.indexOf(':');
            if (colon <= 0 || colon != entry.lastIndexOf(':') || entry.length() > 128 + 16 * (1 + 128)) {
                throw new IllegalArgumentException("Invalid criterion");
            }
            final String id = entry.substring(0, colon);
            if (!name.matcher(id).matches() || result.containsKey(id)) {
                throw new IllegalArgumentException("Invalid or duplicate criterion identifier");
            }
            final String[] kinds = entry.substring(colon + 1).split(",", -1);
            if (kinds.length > 16) {
                throw new IllegalArgumentException("Too many proof kinds");
            }
            final TreeSet<String> proofs = new TreeSet<>();
            for (final String kind : kinds) {
                if (!name.matcher(kind).matches()) {
                    throw new IllegalArgumentException("Invalid proof kind");
                }
                proofs.add(kind);
            }
            result.put(id, Collections.unmodifiableList(new ArrayList<>(proofs)));
        }
        return Collections.unmodifiableMap(result);
    }

    /// Accept only fully qualified branch references in the contract's portable alphabet.
    static boolean validRef(final String ref) {
        if (ref == null || ref.length() > 255 || !ref.startsWith("refs/heads/")
                || ref.contains("..") || ref.endsWith(".")) {
            return false;
        }
        for (final String segment : ref.split("/", -1)) {
            if (!segment.matches("[a-zA-Z0-9_-][a-zA-Z0-9._-]*") || segment.endsWith(".lock")) {
                return false;
            }
        }
        return true;
    }

    /// Validate one stored revision against its owner and source. The writer must
    /// compare with the previous revision to enforce increasing outcome revisions.
    static void requireIdentity(final AgentWorkContract row, final String owner, final ModelKey source) {
        final ModelKey expected = newKey(owner, source);
        final ModelKey key = row == null ? null : row.getKey();
        if (key == null || key.getParent() != null || key.getKeyType() != ModelKey.KEY_TYPE_STRING
                || !owner.equals(key.getNamespace()) || !MODEL_AGENT_WORK_CONTRACT.equals(key.getKind())
                || !expected.getId().equals(key.getId())
                || !expected.getId().equals(newKey(owner, row.getSourceDefinitionKey()).getId())
                || row.getOutcomeRev() == null || row.getOutcomeRev() < 1 || !validRef(row.getExpectedRef())) {
            throw new IllegalArgumentException("Invalid work contract");
        }
        final String[] criteria = row.getCriteria();
        if (!Arrays.equals(criteria, canonicalCriteria(criteria))) {
            throw new IllegalArgumentException("Noncanonical contract criteria");
        }
    }

    ModelKey getSourceDefinitionKey();
    AgentWorkContract setSourceDefinitionKey(ModelKey key);

    Integer getOutcomeRev();
    AgentWorkContract setOutcomeRev(Integer outcomeRev);

    /// Fully qualified Git branch reference (for example, `refs/heads/main`) that this work
    /// contract and its verification proofs apply to. Never a tag, pull-request number, or bare commit SHA.
    String getExpectedRef();
    AgentWorkContract setExpectedRef(String expectedRef);

    String[] getCriteria();
    AgentWorkContract setCriteria(String[] criteria);
}
