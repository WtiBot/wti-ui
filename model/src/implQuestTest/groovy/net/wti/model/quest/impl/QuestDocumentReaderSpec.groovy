package net.wti.model.quest.impl

import net.wti.quest.api.*
import net.wti.quest.model.impl.QuestDefinitionLoaderImpl
import net.wti.quest.model.impl.QuestDocumentReader
import net.wti.quest.model.impl.QuestDocumentReader.Scope
import net.wti.time.api.ModelDay
import spock.lang.Specification
import xapi.jre.model.ModelServiceJre
import xapi.model.X_Model
import xapi.model.api.ModelKey
import xapi.source.lex.StringCharIterator

import java.nio.charset.StandardCharsets

class QuestDocumentReaderSpec extends Specification {
    final ModelServiceJre models = X_Model.service as ModelServiceJre
    final QuestDefinition definition = X_Model.create(QuestDefinition)
    final LiveQuest monday = X_Model.create(LiveQuest)
    final LiveQuest tuesday = X_Model.create(LiveQuest)
    final QuestDocumentRevision shared = ref('11111111-1111-4111-8111-111111111111', 'r1')
    final QuestDocumentRevision sharedSecond = ref('22222222-2222-4222-8222-222222222222', 'r4')
    final QuestDocumentRevision evidence = ref('33333333-3333-4333-8333-333333333333', 'r2')
    final byte[] exact = 'Line one\r\n\r\n猫 🐾\r\n'.getBytes(StandardCharsets.UTF_8)
    final Map<String, ModelQuest> board = [:]
    final List<String> questReads = []
    final List<QuestDocumentRevision> docReads = []
    final Set<String> questGrants = [] as Set
    final Map<String, Set<QuestDocumentRevision>> attachmentGrants = [:]
    boolean revokeDuringRead
    QuestDocumentRevision reportedRevision

    def setup() {
        models.register(QuestDefinition)
        models.getOrMakeModelManifest(QuestDefinition)
        models.register(LiveQuest)
        models.getOrMakeModelManifest(LiveQuest)
        definition.key = models.newKey('fixture', QuestDefinition.MODEL_QUEST_DEFINITION, 'def')
        monday.key = occurrence(-9)
        tuesday.key = occurrence(-8)
        [monday, tuesday].each { it.sourceDefinitionKey = definition.key }
        definition.sharedAttachmentKeys = [shared.toKey(models), sharedSecond.toKey(models)] as ModelKey[]
        monday.runAttachmentKeys = [evidence.toKey(models)] as ModelKey[]
        [definition, monday, tuesday].each {
            def key = encoded(it.key)
            board[key] = it
            questGrants.add(key)
        }
        attachmentGrants[encoded(definition.key)] = [shared, sharedSecond] as Set
        attachmentGrants[encoded(monday.key)] = [evidence] as Set
    }

    def 'ordered shared revisions are inherited for two authorized occurrences; run evidence never leaks across'() {
        when:
        def view = reader()
        then:
        view.list(monday.key, Scope.SHARED) == [shared, sharedSecond]
        view.list(tuesday.key, Scope.SHARED) == [shared, sharedSecond]
        view.list(monday.key, Scope.THIS_RUN) == [evidence]
        view.list(tuesday.key, Scope.THIS_RUN).empty
        docReads.empty

        when:
        view.open(tuesday.key, Scope.THIS_RUN, evidence)
        then:
        def denied66 = thrown(IOException)
        denied66.message == 'Quest attachment unavailable'
        docReads.empty
    }

    def 'requires quest grant before lookup and separate attachment grant before metadata or bytes'() {
        given:
        def view = reader()
        questGrants.remove(encoded(monday.key))
        when:
        view.list(monday.key, Scope.SHARED)
        then:
        def denied77 = thrown(IOException)
        denied77.message == 'Quest attachment unavailable'
        questReads.empty
        docReads.empty

        when:
        questGrants.add(encoded(monday.key))
        questGrants.remove(encoded(definition.key))
        view.open(monday.key, Scope.SHARED, shared)
        then:
        def denied86 = thrown(IOException)
        denied86.message == 'Quest attachment unavailable'
        questReads == [encoded(monday.key)]
        docReads.empty

        when:
        questGrants.add(encoded(definition.key))
        attachmentGrants.clear()
        view.list(monday.key, Scope.SHARED)
        then:
        def denied95 = thrown(IOException)
        denied95.message == 'Quest attachment unavailable'
        docReads.empty
    }

    def 'opens exact revision bytes unchanged and callers cannot overwrite the returned snapshot'() {
        when:
        def result = reader().open(monday.key, Scope.SHARED, shared)
        def copy = result.bytes()
        copy[0] = 0
        then:
        result.revision() == shared
        Arrays.equals(result.bytes(), exact)
        docReads == [shared]
    }

    def 'wrong store revision and revoked grants fail closed'() {
        given:
        reportedRevision = ref(shared.documentId(), 'wrong')
        when:
        reader().open(monday.key, Scope.SHARED, shared)
        then:
        def denied116 = thrown(IOException)
        denied116.message == 'Quest attachment unavailable'

        when:
        reportedRevision = null
        revokeDuringRead = true
        reader().open(monday.key, Scope.SHARED, shared)
        then:
        def denied123 = thrown(IOException)
        denied123.message == 'Quest attachment unavailable'
    }

    def 'duplicate document revisions and incomplete keys fail without looking up bytes'() {
        when:
        definition.sharedAttachmentKeys = [shared.toKey(models), ref(shared.documentId(), 'r2').toKey(models)] as ModelKey[]
        reader().list(monday.key, Scope.SHARED)
        then:
        def denied131 = thrown(IOException)
        denied131.message == 'Quest attachment unavailable'
        docReads.empty

        when:
        definition.sharedAttachmentKeys = [models.newKey('fixture', 'qdoc-rev', 'r1')] as ModelKey[]
        reader().list(monday.key, Scope.SHARED)
        then:
        def denied138 = thrown(IOException)
        denied138.message == 'Quest attachment unavailable'
        docReads.empty
    }

    def 'complete multiline XApi manifests read ordered refs and the current XApi wire preserves both scopes'() {
        given:
        def seed = """
            <QuestDefinition
                id="fixture"
                title="Shared slots"
                sharedAttachmentKeys=[
                    <QuestDocumentRevision
                        namespace="fixture"
                        documentId="${shared.documentId()}"
                        revision="${shared.revision()}" />,
                    <QuestDocumentRevision
                        namespace="fixture"
                        documentId="${sharedSecond.documentId()}"
                        revision="${sharedSecond.revision()}" />
                ]
            /QuestDefinition>
        """.stripIndent()
        def defs = []
        when:
        new QuestDefinitionLoaderImpl().loadCompleteDocument('fixture.xapi',
            new ByteArrayInputStream(seed.getBytes(StandardCharsets.UTF_8))) { resource, parsed -> defs << parsed }
        def fromWire = models.deserialize(QuestDefinition, new StringCharIterator(
                models.serialize(QuestDefinition, defs[0] as QuestDefinition).toSource()))
        def runFromWire = models.deserialize(LiveQuest, new StringCharIterator(
                models.serialize(LiveQuest, monday).toSource()))
        then:
        defs.size() == 1
        fromWire.sharedAttachmentKeys.collect { QuestDocumentRevision.from(it) } == [shared, sharedSecond]
        runFromWire.runAttachmentKeys.collect { QuestDocumentRevision.from(it) } == [evidence]
    }

    private QuestDocumentReader reader() {
        new QuestDocumentReader(models, [
            mayReadQuest: { String key -> questGrants.contains(key) },
            mayReadAttachment: { String key, QuestDocumentRevision revision ->
                attachmentGrants[key]?.contains(revision) ?: false
            },
        ] as QuestDocumentReader.Access, [
            quest: { String key -> questReads << key; board[key] },
            document: { String key, QuestDocumentRevision revision ->
                docReads << revision
                if (revokeDuringRead) attachmentGrants.remove(key)
                new QuestDocumentReader.Document(reportedRevision ?: revision, exact)
            }
        ] as QuestDocumentReader.Source)
    }

    private String encoded(ModelKey key) { models.keyToString(key) }

    private ModelKey occurrence(int day) {
        def parent = models.newKey('run-owner', ModelDay.MODEL_DAY, day.toString()).setKeyType(ModelKey.KEY_TYPE_LONG)
        models.newKey('run-owner', LiveQuest.MODEL_LIVE_QUEST, 'def').setParent(parent)
    }

    private static QuestDocumentRevision ref(String id, String revision) {
        new QuestDocumentRevision('fixture', id, revision)
    }
}
