package net.wti.quest.model.jre

import net.wti.quest.api.AgentAssignment
import net.wti.quest.api.QuestDefinition
import net.wti.quest.api.ScheduledQuest
import spock.lang.Specification
import spock.lang.TempDir
import xapi.jre.model.FileModelTransactionStore
import xapi.jre.model.ModelMutation
import xapi.jre.model.ModelReadCondition
import xapi.jre.model.ModelServiceJre
import xapi.jre.model.ModelTransaction
import xapi.model.api.ModelKey
import xapi.model.tools.ModelSerializerDefault

import java.nio.file.Path

class AgentAssignmentModelSpec extends Specification {
    private static final OWNER = 'synthetic/profile'
    private static final BOARD = 'synthetic/board + 水'
    private static final SEAT = 'seat.a'
    private static final ATTEMPT = 'try.1'
    private static final KIND = 'qassign'
    private static final REVISION = '0123abcd' * 5
    private final models = new ModelServiceJre()
    private final source = models.newKey(BOARD, QuestDefinition.MODEL_QUEST_DEFINITION, 'sample')
    @TempDir Path home

    private AgentAssignment assignment(String attempt = ATTEMPT) {
        def row = models.create(AgentAssignment)
        row.key = AgentAssignment.newKey(OWNER, source, SEAT, attempt)
        row.sourceDefinitionKey = source
        row.seatId = SEAT
        row.attemptId = attempt
        row.status = 'started'
        row.lastActivityAt = 1700000000000L
        row
    }

    def 'assignment store keys isolate owner, source, seat and attempt even with ambiguous delimiters'() {
        given:
        def store = new FileModelTransactionStore(home)
        models.attachTransactionStore(store)
        QuestModelModule.create(models)

        when:
        def key = AgentAssignment.newKey(OWNER, source, SEAT, ATTEMPT)
        def keys = [
            key,
            AgentAssignment.newKey('synthetic/other', source, SEAT, ATTEMPT),
            AgentAssignment.newKey(OWNER, models.newKey('other', 'qdef', 'sample'), SEAT, ATTEMPT),
            AgentAssignment.newKey(OWNER, models.newKey(BOARD, 'qdef', 'other'), SEAT, ATTEMPT),
            AgentAssignment.newKey(OWNER, source, 'seat.b', ATTEMPT),
            AgentAssignment.newKey(OWNER, source, SEAT, 'try.2'),
            AgentAssignment.newKey(OWNER, source, 'seat', 'a.try.1'),
            ScheduledQuest.newKey(OWNER, BOARD, new UUID(0L, 1L)),
            source
        ].collect { models.transactionKey(it) }

        then:
        key.kind == KIND
        key.parent == null
        key.keyType == ModelKey.KEY_TYPE_STRING
        key.id == AgentAssignment.newKey(OWNER, source, SEAT, ATTEMPT).id
        keys.first().relativePath() == "$OWNER/$KIND/${key.id}"
        keys.collect { it.relativePath() }.toSet().size() == keys.size()
        keys.collect { it.canonicalKey() }.toSet().size() == keys.size()

        cleanup:
        store?.close()
    }

    def 'invalid key input is rejected for #reason'() {
        when:
        AgentAssignment.newKey(owner, source, seat, attempt)

        then:
        thrown(IllegalArgumentException)

        where:
        reason             | owner     | seat  | attempt
        'traversal'        | 'a/../b'  | SEAT  | ATTEMPT
        'missing seat'     | OWNER     | null  | ATTEMPT
        'blank attempt'    | OWNER     | SEAT  | '  '
        'oversize in UTF8' | OWNER     | SEAT  | '水' * 80
    }

    def 'identity check rejects a mismatched or incomplete image with #field'() {
        given:
        models.register(AgentAssignment)
        def row = assignment()
        row[field] = replacement(models, row)

        when:
        AgentAssignment.requireIdentity(row, OWNER, source, SEAT, ATTEMPT)

        then:
        thrown(IllegalArgumentException)

        where:
        field                 | replacement
        'key'                 | { m, r -> AgentAssignment.newKey('other', r.sourceDefinitionKey, SEAT, ATTEMPT) }
        'key'                 | { m, r -> r.key.setParent(m.newKey(OWNER, 'day', '1')) }
        'key'                 | { m, r -> m.newKey(OWNER, 'qsched', r.key.id) }
        'sourceDefinitionKey' | { m, r -> m.newKey(BOARD, 'qdef', 'other') }
        'sourceDefinitionKey' | { m, r -> m.newKey(BOARD, 'qsched', 'sample') }
        'sourceDefinitionKey' | { m, r -> m.newKey('other', 'qdef', 'sample') }
        'seatId'              | { m, r -> 'other' }
        'attemptId'           | { m, r -> 'other' }
        'status'              | { m, r -> null }
        'lastActivityAt'      | { m, r -> null }
        'contractRev'         | { m, r -> -1 }
    }

    def 'definition pins reject a value that is not a full lowercase commit ID'() {
        given:
        models.register(AgentAssignment)
        def row = assignment()
        row.definitionRevision = invalid

        when:
        AgentAssignment.requireIdentity(row, OWNER, source, SEAT, ATTEMPT)

        then:
        thrown(IllegalArgumentException)

        where:
        invalid << ['', 'a' * 39, 'a' * 41, 'A' * 40, 'g' * 40, ' ' + 'a' * 39, 'refs/heads/main']
    }

    def 'an attempt without a contract accepts an absent revision'() {
        given:
        models.register(AgentAssignment)
        def row = assignment()

        when:
        AgentAssignment.requireIdentity(row, OWNER, source, SEAT, ATTEMPT)

        then:
        noExceptionThrown()
        row.contractRev == null
    }

    def 'absent and zero revisions share the same valid unpinned encoding'() {
        given:
        def store = new FileModelTransactionStore(home)
        models.attachTransactionStore(store)
        def module = QuestModelModule.create(models)
        ModelSerializerDefault.serialize(module)
        def scope = ModelServiceJre.registerModule(module)
        def manifest = module.getManifest(KIND)
        def row = assignment()
        def absent = models.encodeTransactionImage(manifest, row)
        row.contractRev = 0
        def zero = models.encodeTransactionImage(manifest, row)

        when:
        def decoded = models.decodeSnapshotImage(manifest, row.key, absent) as AgentAssignment
        AgentAssignment.requireIdentity(decoded, OWNER, source, SEAT, ATTEMPT)

        then:
        Arrays.equals(absent, zero)
        decoded.contractRev == 0
        decoded.definitionRevision == null

        cleanup:
        scope?.remove()
        store?.close()
    }

    def 'activity updates preserve contract and definition pins without writing the definition'() {
        given:
        def store = new FileModelTransactionStore(home)
        models.attachTransactionStore(store)
        def exported = QuestModelModule.create(models)
        def module = ModelSerializerDefault.deserializeModule(ModelSerializerDefault.serialize(exported))
        def scope = ModelServiceJre.registerModule(module)
        module.manifests.each { models.registerManifest(it) }
        def manifest = module.getManifest(KIND)
        def row = assignment()
        if (pinned != null) {
            row.contractRev = pinned
        }
        row.definitionRevision = revision
        AgentAssignment.requireIdentity(row, OWNER, source, SEAT, ATTEMPT)
        def key = models.transactionKey(row.key)
        def definition = models.transactionKey(source)
        def template = models.create(QuestDefinition)
        template.key = source
        template.priority = 1
        def definitionManifest = module.getManifest(source.kind)
        def original = models.encodeTransactionImage(definitionManifest, template)
        def seed = new ModelMutation(definition, ModelMutation.MUST_NOT_EXIST, original)
        store.commit(new ModelTransaction('test', module.uuid, 'fixture', 'seed', [seed]))
        def snapshot = store.read(definition)
        def initial = new ModelMutation(key, ModelMutation.MUST_NOT_EXIST, models.encodeTransactionImage(manifest, row))
        def create = new ModelTransaction('test', module.uuid, SEAT, 'create', [initial])
        store.commitIfUnchanged(create, [new ModelReadCondition(key, store.read(key))])
        def before = store.read(key)
        row = models.decodeSnapshotImage(manifest, row.key, before.value()) as AgentAssignment
        AgentAssignment.requireIdentity(row, OWNER, source, SEAT, ATTEMPT)
        assert row.contractRev == expected
        assert row.definitionRevision == revision
        def conditions = [new ModelReadCondition(key, before), new ModelReadCondition(definition, snapshot)]

        when:
        row.status = 'blocked'
        row.lastActivityAt = 1700000005000L
        row.evidenceRef = 'sample-result'
        row.replyState = 'pending'
        def update = new ModelMutation(key, before.revision(), models.encodeTransactionImage(manifest, row))
        def change = new ModelTransaction('test', module.uuid, SEAT, 'update', [update])
        def receipt = store.commitIfUnchanged(change, conditions)
        def after = store.read(key)
        def saved = models.decodeSnapshotImage(manifest, row.key, after.value()) as AgentAssignment
        AgentAssignment.requireIdentity(saved, OWNER, source, SEAT, ATTEMPT)

        then:
        manifest.modelType == AgentAssignment
        manifest.propertyNames.toList() == ['sourceDefinitionKey', 'seatId', 'attemptId', 'status',
                                            'lastActivityAt', 'evidenceRef', 'replyState', 'contractRev', 'definitionRevision']
        manifest.getMethodData('sourceDefinitionKey').type == ModelKey
        manifest.getMethodData('lastActivityAt').type == Long
        manifest.getMethodData('contractRev').type == Integer
        manifest.getMethodData('definitionRevision').type == String
        receipt.transaction().mutations().size() == 1
        conditions.size() == 2
        after.revision() == receipt.revision()
        saved.status == 'blocked'
        saved.lastActivityAt == 1700000005000L
        saved.evidenceRef == 'sample-result'
        saved.replyState == 'pending'
        saved.contractRev == expected
        saved.definitionRevision == revision
        store.read(definition).revision() == snapshot.revision()
        Arrays.equals(store.read(definition).value(), original)

        when: 'the definition changes while the assignment revision is still current'
        template.priority = 2
        def edit = new ModelMutation(definition, snapshot.revision(), models.encodeTransactionImage(definitionManifest, template))
        store.commit(new ModelTransaction('test', module.uuid, 'fixture', 'edit', [edit]))
        def next = new ModelMutation(key, after.revision(), before.value())
        def stale = new ModelTransaction('test', module.uuid, SEAT, 'stale', [next])
        store.commitIfUnchanged(stale, [new ModelReadCondition(key, after), new ModelReadCondition(definition, snapshot)])

        then:
        thrown(FileModelTransactionStore.Conflict)
        store.read(key).revision() == after.revision()
        Arrays.equals(store.read(key).value(), after.value())

        cleanup:
        scope?.remove()
        store?.close()

        where:
        pinned | revision | expected
        null   | null     | 0
        0      | null     | 0
        0      | REVISION | 0
        1      | null     | 1
        7      | REVISION | 7
    }

    def 'the store accepts 64 matched assignment writes and rejects a 65th mutation or read condition'() {
        given:
        def store = new FileModelTransactionStore(home)
        models.attachTransactionStore(store)
        def module = QuestModelModule.create(models)
        ModelSerializerDefault.serialize(module)
        def scope = ModelServiceJre.registerModule(module)
        def manifest = module.getManifest(KIND)
        def conditions = []
        def mutations = (1..65).collect { number ->
            def row = assignment("attempt-$number")
            def key = models.transactionKey(row.key)
            conditions << new ModelReadCondition(key, store.read(key))
            new ModelMutation(key, ModelMutation.MUST_NOT_EXIST, models.encodeTransactionImage(manifest, row))
        }

        when:
        new ModelTransaction('test', module.uuid, SEAT, 'too-many-writes', mutations)

        then:
        thrown(IllegalArgumentException)

        when:
        def batch = new ModelTransaction('test', module.uuid, SEAT, 'batch', mutations.take(64))
        store.commitIfUnchanged(batch, conditions)

        then:
        thrown(IOException)
        store.receipt(SEAT, 'batch') == null
        !store.read(mutations.first().key()).exists()

        when:
        def receipt = store.commitIfUnchanged(batch, conditions.take(64))

        then:
        FileModelTransactionStore.MAX_MUTATIONS == 64
        receipt.transaction().mutations().size() == 64
        mutations.take(64).every { store.read(it.key()).revision() == receipt.revision() }
        !store.read(mutations.last().key()).exists()

        cleanup:
        scope?.remove()
        store?.close()
    }
}
