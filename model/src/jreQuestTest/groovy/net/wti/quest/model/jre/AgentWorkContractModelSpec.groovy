package net.wti.quest.model.jre

import net.wti.quest.api.AgentAssignment
import net.wti.quest.api.AgentWorkContract
import net.wti.quest.api.QuestDefinition
import spock.lang.Specification
import spock.lang.TempDir
import xapi.jre.model.FileModelTransactionStore
import xapi.jre.model.ModelMutation
import xapi.jre.model.ModelServiceJre
import xapi.jre.model.ModelTransaction
import xapi.model.api.Model
import xapi.model.api.ModelKey
import xapi.model.tools.ModelSerializerDefault

import java.nio.file.Path

class AgentWorkContractModelSpec extends Specification {
    private static final OWNER = 'sample/profile'
    private static final BOARD = 'sample/board + 水'
    private static final REF = 'refs/heads/topic/check-1.2'
    private static final CRITERIA = ['build:log', 'tests:log,report'] as String[]
    private final models = new ModelServiceJre()
    private final source = models.newKey(BOARD, QuestDefinition.MODEL_QUEST_DEFINITION, 'sample')
    @TempDir Path home

    private AgentWorkContract contract(int revision = 1) {
        def row = models.create(AgentWorkContract)
        row.key = AgentWorkContract.newKey(OWNER, source, revision)
        row.sourceDefinitionKey = source
        row.outcomeRev = revision
        row.expectedRef = REF
        row.criteria = CRITERIA.clone()
        row
    }

    def 'module registers the contract immediately after the assignment with stable field types'() {
        given:
        def registered = []
        def service = new ModelServiceJre() {
            @Override String register(Class<? extends Model> type) {
                registered.add(type)
                super.register(type)
            }
        }

        when:
        def module = QuestModelModule.create(service)
        def manifest = module.getManifest('qcontract')

        then:
        registered.contains(AgentAssignment)
        registered.indexOf(AgentWorkContract) == registered.indexOf(AgentAssignment) + 1
        manifest.modelType == AgentWorkContract
        manifest.propertyNames.toList() == ['sourceDefinitionKey', 'outcomeRev', 'expectedRef', 'criteria']
        manifest.propertyNames.collect { manifest.getMethodData(it).type } == [ModelKey, Integer, String, String[]]
    }

    def 'quest manifests retain registration order in memory and after serialization'() {
        given:
        def expected = ['list', 'qchild', 'dur', 'tanc', 'qrule', 'qreq', 'qdef', 'lv',
                        'qsnap', 'dn', 'day', 'qsched', 'qassign', 'qcontract']

        when:
        def module = QuestModelModule.create(models)
        def linked = module.manifests.collect { it.type }
        def decoded = ModelSerializerDefault.deserializeModule(ModelSerializerDefault.serialize(module))

        then:
        verifyAll {
            linked == expected
            decoded.manifests.collect { it.type } == expected
        }
    }

    def 'owner and both definition fields remain distinct in file and transaction keys'() {
        given:
        def store = new FileModelTransactionStore(home)
        models.attachTransactionStore(store)
        QuestModelModule.create(models)
        def key = AgentWorkContract.newKey(OWNER, source, 1)

        when:
        def keys = [
                key,
                AgentWorkContract.newKey('other', source, 1),
                AgentWorkContract.newKey(OWNER, models.newKey('other', 'qdef', 'sample'), 1),
                AgentWorkContract.newKey(OWNER, models.newKey(BOARD, 'qdef', 'other'), 1),
                AgentWorkContract.newKey(OWNER, models.newKey('a.b', 'qdef', 'c'), 1),
                AgentWorkContract.newKey(OWNER, models.newKey('a', 'qdef', 'b.c'), 1),
                source
        ].collect { models.transactionKey(it) }

        then:
        key.parent == null
        key.keyType == ModelKey.KEY_TYPE_STRING
        keys.first().relativePath() == "$OWNER/qcontract/${key.id}"
        keys*.relativePath().toSet().size() == keys.size()
        keys*.canonicalKey().toSet().size() == keys.size()
        AgentWorkContract.newKey(OWNER, models.newKey('a.b', 'qdef', 'c'), 1).id == 'c1.YS5i.Yw.1'

        cleanup:
        store?.close()
    }

    def 'the revision suffix counts toward the encoded key limit'() {
        given:
        def boundary = models.newKey('a', 'qdef', '水' * 58)

        expect:
        AgentWorkContract.newKey(OWNER, boundary, 9).id.size() == 240

        when:
        AgentWorkContract.newKey(OWNER, boundary, 10)

        then:
        thrown(IllegalArgumentException)
    }

    def 'key rejects nonpositive outcome revision #revision'() {
        when:
        AgentWorkContract.newKey(OWNER, source, revision)

        then:
        def error = thrown(IllegalArgumentException)
        error.message == 'Invalid outcome revision'

        where:
        revision << [0, -1]
    }

    def 'saving revision 4 with #mode proof overrides preserves revision 3 across a restart'() {
        given:
        def store = new FileModelTransactionStore(home)
        models.attachTransactionStore(store)
        def module = QuestModelModule.create(models)
        def wire = ModelSerializerDefault.serialize(module)
        def scope = ModelServiceJre.registerModule(module)
        def create = { AgentWorkContract row ->
            AgentWorkContract.requireIdentity(row, OWNER, source)
            def key = models.transactionKey(row.key)
            def image = models.encodeTransactionImage(module.getManifest('qcontract'), row)
            def mutation = new ModelMutation(key, ModelMutation.MUST_NOT_EXIST, image)
            store.commit(new ModelTransaction('test', module.uuid, 'fixture', "create-$row.outcomeRev".toString(), [mutation]))
        }
        def earlier = contract(3)
        earlier.criteria = ['build:note'] as String[]
        create(earlier)
        def before = store.read(models.transactionKey(earlier.key)).value()
        def later = contract(4)
        later.criteria = overrides

        when:
        create(later)
        scope.remove()
        store.close()

        def imported = ModelSerializerDefault.deserializeModule(wire)
        scope = ModelServiceJre.registerModule(imported)
        def reader = new ModelServiceJre()
        store = new FileModelTransactionStore(home)
        reader.attachTransactionStore(store)
        imported.manifests.each { reader.register(it.modelType); reader.registerManifest(it) }
        def previous = AgentWorkContract.newKey(OWNER, source, 3)
        def after = store.read(reader.transactionKey(previous)).value()
        def original = reader.decodeSnapshotImage(imported.getManifest('qcontract'), previous, after) as AgentWorkContract
        AgentWorkContract.requireIdentity(original, OWNER, source)
        def expected = AgentWorkContract.newKey(OWNER, source, 4)
        def snapshot = store.read(reader.transactionKey(expected))
        def saved = reader.decodeSnapshotImage(imported.getManifest('qcontract'), expected,
                snapshot.value()) as AgentWorkContract
        AgentWorkContract.requireIdentity(saved, OWNER, source)

        then:
        previous.id != expected.id
        Arrays.equals(before, after)
        original.outcomeRev == 3
        original.criteria.toList() == ['build:note']
        saved.sourceDefinitionKey.namespace == BOARD
        saved.sourceDefinitionKey.kind == 'qdef'
        saved.sourceDefinitionKey.id == source.id
        saved.sourceDefinitionKey.parent == null
        saved.sourceDefinitionKey.keyType == ModelKey.KEY_TYPE_STRING
        saved.outcomeRev == 4
        saved.expectedRef == REF
        AgentWorkContract.canonicalCriteria(saved.criteria).toList() == (overrides?.toList() ?: [])
        !store.read(reader.transactionKey(source)).exists()

        cleanup:
        scope?.remove()
        store?.close()

        where:
        mode       | overrides
        'absent'   | null
        'empty'    | new String[0]
        'explicit' | CRITERIA
    }

    def 'default proof kinds cannot be replaced'() {
        expect:
        AgentWorkContract.DEFAULT_PROOF_KINDS == ['note', 'pr']

        when:
        AgentWorkContract.DEFAULT_PROOF_KINDS.set(0, 'log')

        then:
        thrown(UnsupportedOperationException)
    }

    def 'absent and empty overrides leave the default proof kinds for every criterion'() {
        expect:
        AgentWorkContract.parseCriteria(overrides).isEmpty()
        AgentWorkContract.canonicalCriteria(overrides).length == 0

        where:
        overrides << [null, new String[0]]
    }

    def 'key rejects invalid scope or source for #reason'() {
        when:
        AgentWorkContract.newKey(owner, makeSource(models, source), 1)

        then:
        thrown(IllegalArgumentException)

        where:
        reason          | owner    | makeSource
        'owner'         | 'x/../y' | { m, k -> k }
        'missing'       | OWNER    | { m, k -> null }
        'nested'        | OWNER    | { m, k -> k.setParent(m.newKey(OWNER, 'day', '1')) }
        'numeric'       | OWNER    | { m, k -> k.setKeyType(ModelKey.KEY_TYPE_LONG) }
        'incomplete'    | OWNER    | { m, k -> k.setId('') }
        'kind'          | OWNER    | { m, k -> m.newKey(BOARD, 'qassign', 'sample') }
        'namespace'     | OWNER    | { m, k -> m.newKey('a//b', 'qdef', 'sample') }
        'UTF-8 size'    | OWNER    | { m, k -> m.newKey('abc', 'qdef', '水' * 58 + 'x') }
        'invalid UTF-8' | OWNER    | { m, k -> k.setId(String.valueOf((char) 0xd800)) }
    }

    def 'stored identity rejects a missing or mismatched #field'() {
        given:
        models.register(AgentWorkContract)
        def row = contract()
        row[field] = replacement(models, row)

        when:
        AgentWorkContract.requireIdentity(row, OWNER, source)

        then:
        thrown(IllegalArgumentException)

        where:
        field                 | replacement
        'key'                 | { m, r -> null }
        'key'                 | { m, r -> AgentWorkContract.newKey('other', r.sourceDefinitionKey, r.outcomeRev) }
        'key'                 | { m, r -> AgentWorkContract.newKey(OWNER, r.sourceDefinitionKey, 2) }
        'key'                 | { m, r -> m.newKey(OWNER, 'qassign', r.key.id) }
        'key'                 | { m, r -> r.key.setId('different') }
        'key'                 | { m, r -> r.key.setParent(r.sourceDefinitionKey) }
        'key'                 | { m, r -> r.key.setKeyType(ModelKey.KEY_TYPE_LONG) }
        'sourceDefinitionKey' | { m, r -> null }
        'sourceDefinitionKey' | { m, r -> m.newKey(BOARD, 'qdef', 'other') }
        'sourceDefinitionKey' | { m, r -> m.newKey('other', 'qdef', 'sample') }
        'outcomeRev'          | { m, r -> null }
        'outcomeRev'          | { m, r -> 0 }
        'outcomeRev'          | { m, r -> -1 }
        'criteria'            | { m, r -> ['bad:'] as String[] }
    }

    def 'a row is required'() {
        when:
        AgentWorkContract.requireIdentity(null, OWNER, source)

        then:
        thrown(IllegalArgumentException)
    }

    def 'invalid branch references invalidate the row'() {
        given:
        models.register(AgentWorkContract)
        def row = contract()
        row.expectedRef = ref

        when:
        AgentWorkContract.requireIdentity(row, OWNER, source)

        then:
        thrown(IllegalArgumentException)
        !AgentWorkContract.validRef(ref)

        where:
        ref << [null, '', 'refs/tags/v1', 'refs/heads/', 'refs/heads/a..b', 'refs/heads/a.lock',
                'refs/heads/a.lock/b', 'refs/heads/a.', 'refs/heads/a//b', 'refs/heads/a/',
                'refs/heads/.hidden', 'refs/heads/a b', 'refs/heads/' + 'a' * 245]
    }

    def 'only canonical criteria are valid in a stored contract (#reason)'() {
        given:
        models.register(AgentWorkContract)
        def row = contract()
        row.criteria = entries as String[]

        when:
        AgentWorkContract.requireIdentity(row, OWNER, source)

        then:
        thrown(IllegalArgumentException)
        row.criteria.toList() == entries

        when:
        row.criteria = AgentWorkContract.canonicalCriteria(row.criteria)
        AgentWorkContract.requireIdentity(row, OWNER, source)

        then:
        row.criteria.toList() == CRITERIA.toList()

        where:
        reason             | entries
        'criterion order'  | ['tests:log,report', 'build:log']
        'proof order'      | ['build:log', 'tests:report,log']
        'duplicate proof'  | ['build:log', 'tests:log,log,report']
    }

    def 'both representations sort IDs and distinct proof kinds without changing the input'() {
        given:
        def entries = ['tests:report,log,report', 'build:log', 'Build:z,A,z,a'] as String[]

        when:
        def parsed = AgentWorkContract.parseCriteria(entries)
        def canonical = AgentWorkContract.canonicalCriteria(entries)

        then:
        entries.toList() == ['tests:report,log,report', 'build:log', 'Build:z,A,z,a']
        canonical.toList() == ['Build:A,a,z', 'build:log', 'tests:log,report']
        AgentWorkContract.canonicalCriteria(canonical).toList() == canonical.toList()
        parsed.keySet().toList() == ['Build', 'build', 'tests']
        parsed['Build'] == ['A', 'a', 'z']
        parsed.tests == ['log', 'report']
        parsed.build == ['log']

        when:
        parsed.clear()

        then:
        thrown(UnsupportedOperationException)

        when:
        parsed.tests.add('other')

        then:
        thrown(UnsupportedOperationException)
    }

    def 'inclusive upper bounds and permitted punctuation are accepted'() {
        given:
        def proofs = (1..16).collect { it.toString().padRight(128, 'x') }
        def entries = (1..128).collect { it.toString().padRight(128, 'x') + ':' + proofs.join(',') }

        when:
        def parsed = AgentWorkContract.parseCriteria(entries as String[])

        then:
        parsed.size() == 128
        parsed.values().every { it == proofs.sort(false) }
        AgentWorkContract.parseCriteria(['A.b-c_1:0.X_y-z'] as String[])['A.b-c_1'] == ['0.X_y-z']
        AgentWorkContract.validRef('refs/heads/' + 'a' * 244)
        AgentWorkContract.validRef('refs/heads/_topic/-next.2')
    }

    def 'invalid criteria are rejected for #reason'() {
        when:
        AgentWorkContract.parseCriteria(entries as String[])

        then:
        thrown(IllegalArgumentException)

        when:
        AgentWorkContract.canonicalCriteria(entries as String[])

        then:
        thrown(IllegalArgumentException)

        where:
        reason              | entries
        'too many criteria' | (1..129).collect { "id$it:log".toString() }
        'null entry'        | [null]
        'duplicate id'      | ['a:log', 'a:test']
        'too many repeats'  | ['a:' + (['log'] * 17).join(',')]
        'too many proofs'   | ['a:' + (1..17).join(',')]
        'missing colon'     | ['a']
        'extra colon'       | ['a:b:c']
        'empty id'          | [':log']
        'blank id'          | [' :log']
        'invalid id'        | ['-a:log']
        'long id'           | ['a' * 129 + ':log']
        'empty proof'       | ['a:']
        'blank proof'       | ['a: ']
        'invalid proof'     | ['a:bad/proof']
        'long proof'        | ['a:' + 'b' * 129]
        'trailing comma'    | ['a:log,']
        'empty middle'      | ['a:log,,test']
    }
}
