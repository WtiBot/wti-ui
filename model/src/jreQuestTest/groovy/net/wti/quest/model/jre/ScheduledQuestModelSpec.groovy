package net.wti.quest.model.jre

import net.wti.quest.api.QuestDefinition
import net.wti.quest.api.ScheduledQuest
import spock.lang.Specification
import spock.lang.TempDir
import xapi.jre.model.FileModelTransactionStore
import xapi.jre.model.ModelServiceJre
import xapi.model.api.ModelKey
import xapi.model.tools.ModelSerializerDefault

import java.nio.charset.StandardCharsets
import java.nio.file.Path

class ScheduledQuestModelSpec extends Specification {
    private static final OWNER = 'synthetic/profile'
    private static final BOARD = 'synthetic/board + 水'
    private static final KIND = ScheduledQuest.MODEL_SCHEDULED_QUEST
    private static final FIRST = UUID.fromString('10000000-0000-0000-0000-000000000001')
    private static final SECOND = UUID.fromString('10000000-0000-0000-0000-000000000002')
    @TempDir Path home

    def 'the exported schedule manifest round trips a typed reference and due day'() {
        given:
        def models = new ModelServiceJre()
        def store = new FileModelTransactionStore(home)
        models.attachTransactionStore(store)
        def module = QuestModelModule.create(models)
        def manifest = module.getManifest(KIND)
        assert manifest?.modelType == ScheduledQuest
        def scope = ModelServiceJre.registerModule(module)
        def key = ScheduledQuest.newKey(OWNER, BOARD, FIRST)
        def model = models.create(ScheduledQuest)
        model.key = key
        model.sourceDefinitionKey = models.newKey(BOARD, QuestDefinition.MODEL_QUEST_DEFINITION, 'same-definition')
        model.dueDayIndex = 123

        when:
        ScheduledQuest.requireIdentity(model, OWNER, BOARD, FIRST)
        def image = models.encodeTransactionImage(manifest, model)
        def wire = ModelSerializerDefault.serialize(module)
        def imported = ModelSerializerDefault.deserializeModule(wire)
        def importedManifest = imported.getManifest(KIND)
        // Use the imported policy, just as the server does, rather than reflecting a replacement.
        scope.remove()
        scope = ModelServiceJre.registerModule(imported)
        imported.manifests.each { models.registerManifest(it) }
        def first = models.decodeSnapshotImage(importedManifest, key, image) as ScheduledQuest
        def unchanged = models.encodeTransactionImage(importedManifest, first)
        def firstStoreKey = models.transactionKey(first.key)
        first.dueDayIndex = 124
        def changed = models.encodeTransactionImage(importedManifest, first)
        def second = models.decodeSnapshotImage(importedManifest, key, changed) as ScheduledQuest
        ScheduledQuest.requireIdentity(second, OWNER, BOARD, FIRST)

        then:
        imported.moduleName == module.moduleName
        imported.uuid == module.uuid
        importedManifest.propertyNames.toList() == ['sourceDefinitionKey', 'dueDayIndex']
        importedManifest.getMethodData('sourceDefinitionKey').type == ModelKey
        importedManifest.getMethodData('dueDayIndex').type == Integer
        Arrays.equals(image, unchanged)
        QuestModelModule.create(new ModelServiceJre()).getManifest(KIND).modelType == ScheduledQuest
        second.sourceDefinitionKey.namespace == BOARD
        second.sourceDefinitionKey.kind == QuestDefinition.MODEL_QUEST_DEFINITION
        second.sourceDefinitionKey.id == 'same-definition'
        second.sourceDefinitionKey.parent == null
        second.sourceDefinitionKey.keyType == ModelKey.KEY_TYPE_STRING
        second.dueDayIndex == 124
        (models.decodeSnapshotImage(importedManifest, key, image) as ScheduledQuest).dueDayIndex == 123
        models.transactionKey(second.key).canonicalKey() == firstStoreKey.canonicalKey()
        models.transactionKey(second.key).relativePath() == firstStoreKey.relativePath()
        firstStoreKey.relativePath() == "$OWNER/$KIND/${key.id}"

        cleanup:
        scope?.remove()
        store?.close()
    }

    def 'fresh keys separate exact owners, boards, and occurrences without a day or ancestor'() {
        when:
        def first = ScheduledQuest.newKey(OWNER, BOARD, FIRST)
        def second = ScheduledQuest.newKey(OWNER, BOARD, FIRST)

        then:
        first.namespace == OWNER
        first.kind == KIND
        first.id == second.id
        first.id ==~ /b1\.[A-Za-z0-9_-]+\.[0-9a-f-]{36}/
        first.id.endsWith(FIRST.toString())
        new String(Base64.urlDecoder.decode(first.id.split('\\.')[1]), StandardCharsets.UTF_8) == BOARD
        first.keyType == ModelKey.KEY_TYPE_STRING
        first.parent == null
        ScheduledQuest.newKey('synthetic/other-profile', BOARD, FIRST).namespace != first.namespace
        ScheduledQuest.newKey(OWNER, 'synthetic/board - 水', FIRST).id != first.id
        ScheduledQuest.newKey(OWNER, BOARD.toUpperCase(Locale.ROOT), FIRST).id != first.id
        ScheduledQuest.newKey(OWNER, 'synthetic/é', FIRST).id != ScheduledQuest.newKey(OWNER, 'synthetic/e\u0301', FIRST).id
        ScheduledQuest.newKey(OWNER, BOARD, SECOND).id != first.id
        ScheduledQuest.newKey(OWNER, '水' * 50, FIRST).id.getBytes(StandardCharsets.UTF_8).length <= 240

        when:
        first.id = 'mutated-detached-key'

        then:
        ScheduledQuest.newKey(OWNER, BOARD, FIRST).id == second.id
    }

    def 'malformed or over-budget key scopes are rejected before model key allocation'() {
        when:
        ScheduledQuest.newKey(owner, board, FIRST)

        then:
        thrown(IllegalArgumentException)

        where:
        owner         | board
        ''            | BOARD
        'a/../b'      | BOARD
        OWNER         | 'a//b'
        OWNER         | 'a\\b'
        OWNER         | ('水' * 51)
    }

    def 'an image with another definition board, day ancestor or missing planned day is not a valid placement'() {
        given:
        def models = new ModelServiceJre()
        models.register(ScheduledQuest)
        def model = models.create(ScheduledQuest)
        model.key = ScheduledQuest.newKey(OWNER, BOARD, FIRST)
        model.sourceDefinitionKey = models.newKey('synthetic/other-board', 'qdef', 'same-definition')
        model.dueDayIndex = 123

        when:
        ScheduledQuest.requireIdentity(model, OWNER, BOARD, FIRST)

        then:
        thrown(IllegalArgumentException)

        when:
        model.sourceDefinitionKey = models.newKey(BOARD, 'qdef', 'same-definition')
        model.key = ScheduledQuest.newKey(OWNER, BOARD, FIRST).setParent(models.newKey(OWNER, 'day', '123'))
        ScheduledQuest.requireIdentity(model, OWNER, BOARD, FIRST)

        then:
        thrown(IllegalArgumentException)

        when:
        model.key = ScheduledQuest.newKey(OWNER, BOARD, FIRST)
        model.dueDayIndex = null
        ScheduledQuest.requireIdentity(model, OWNER, BOARD, FIRST)

        then:
        thrown(IllegalArgumentException)
    }
}
