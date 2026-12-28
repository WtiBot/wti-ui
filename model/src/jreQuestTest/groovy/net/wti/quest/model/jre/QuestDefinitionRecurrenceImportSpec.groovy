package net.wti.quest.model.jre

import net.wti.quest.api.QuestDefinition
import net.wti.quest.api.RecurrenceRule
import net.wti.quest.api.RecurrenceRules
import net.wti.quest.model.impl.QuestDefinitionSeeder
import net.wti.time.api.DurationUnit
import net.wti.time.api.ModelDuration
import net.wti.time.api.TimeAnchor
import net.wti.time.api.TimeAnchorKind
import spock.lang.Specification
import spock.lang.TempDir
import spock.lang.Unroll
import xapi.jre.model.ModelServiceJre
import xapi.util.api.SuccessHandler

import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

class QuestDefinitionRecurrenceImportSpec extends Specification {

    private static final String DAILY = '<ModelDuration amount = 1 unit = "DAY" />'
    private static final String DAY_START = '<TimeAnchor kind = "DAILY" hour = 0 minute = 0 />'
    private static final String LATER = '<TimeAnchor kind = "DAILY" hour = 22 minute = 35 />'
    private static final String NAMESPACE = 'synthetic-definitions'

    @TempDir File directory

    def "daily rule and optional deadline survive seeding a revision and reopening the actual model store"() {
        given:
        input(definition('routine-r1', [rule('daily', DAY_START), rule('no-deadline')]) +
                definition('legacy', null))

        when:
        def first = seed()
        def original = reopen('routine-r1')
        def legacy = reopen('legacy')
        def before = persisted('routine-r1').bytes

        then:
        first == 2
        !legacy.rules
        original.rules*.ruleId == ['daily', 'no-deadline']
        original.rules*.cadence*.amount == [1, 1]
        original.rules*.cadence*.unit == [DurationUnit.DAY, DurationUnit.DAY]
        original.rules*.active == [true, true]
        original.rules*.autoMaterialize == [false, false]
        original.rules[0].anchor.kind == TimeAnchorKind.DAILY
        original.rules[0].anchor.hour == 0
        original.rules[0].anchor.minute == 0
        original.rules[1].anchor == null
        original.rules.every {
            it.parentDefinitionKey.namespace == NAMESPACE && it.parentDefinitionKey.id == 'routine-r1' &&
                    it.key.namespace == NAMESPACE && it.key.id == it.ruleId &&
                    it.key.parent.namespace == NAMESPACE && it.key.parent.id == 'routine-r1'
        }

        when: 'a new revision changes the anchor and the original ID is offered with different bytes'
        input(definition('routine-r1', [rule('daily', LATER)]) +
                definition('routine-r2', [rule('daily', LATER)]))
        def second = seed()
        def revision = reopen('routine-r2')
        def retry = seed()

        then:
        second == 1
        retry == 0
        persisted('routine-r1').bytes == before
        revision.rules*.ruleId == ['daily']
        revision.rules[0].key.parent.id == 'routine-r2'
        revision.rules[0].parentDefinitionKey.id == 'routine-r2'
        revision.rules[0].anchor.hour == 22
        revision.rules[0].anchor.minute == 35
        new File(directory, "models/${NAMESPACE}").list().toList() == ['qdef']
    }

    def "private XApi file seeds canonical rules once and rejects an unresolved child before writing"() {
        given:
        def folder = new File(directory, 'personal').toPath()
        java.nio.file.Files.createDirectory(folder, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.nio.file.attribute.PosixFilePermissions.fromString('rwx------')))
        def file = folder.resolve('quests.xapi')
        java.nio.file.Files.createFile(file, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.nio.file.attribute.PosixFilePermissions.fromString('rw-------')))
        def args = ["--seed-file=${file}", "--model-dir=${new File(directory, 'models')}",
                    "--namespace=${NAMESPACE}", "--manifest-out=${new File(directory, 'lifequest-quests.rpc')}"] as String[]
        file.toFile().setText(definition('routine', [rule('daily')]) +
                '<QuestDefinition id = "with-child" children = [<ChildRef definitionKey = "missing" />] />', 'UTF-8')

        when:
        QuestDefinitionSeedMain.run(args, new ModelServiceJre())

        then:
        thrown(IllegalArgumentException)
        !persisted('routine').exists()
        !new File(directory, 'lifequest-quests.rpc').exists()

        when:
        file.toFile().setText(definition('routine', [rule('daily')]), 'UTF-8')

        then:
        QuestDefinitionSeedMain.run(args, new ModelServiceJre()) == 1
        QuestDefinitionSeedMain.run(args, new ModelServiceJre()) == 0
        reopen('routine').rules*.ruleId == ['daily']
    }

    @Unroll
    def "private seed rejects an interrupted second root (existing store: #existing)"() {
        given:
        def folder = new File(directory, 'personal').toPath()
        java.nio.file.Files.createDirectory(folder, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.nio.file.attribute.PosixFilePermissions.fromString('rwx------')))
        def file = folder.resolve('quests.xapi')
        java.nio.file.Files.createFile(file, java.nio.file.attribute.PosixFilePermissions.asFileAttribute(
                java.nio.file.attribute.PosixFilePermissions.fromString('rw-------')))
        def manifest = new File(directory, 'lifequest-quests.rpc')
        def args = ["--seed-file=${file}", "--model-dir=${new File(directory, 'models')}",
                    "--namespace=${NAMESPACE}", "--manifest-out=${manifest}"] as String[]
        if (existing) {
            file.toFile().setText(definition('pre-existing', null), 'UTF-8')
            assert QuestDefinitionSeedMain.run(args, new ModelServiceJre()) == 1
        }
        def beforeManifest = existing ? manifest.bytes.toList() : null
        def beforeDefinition = existing ? persisted('pre-existing').bytes.toList() : null
        def first = definition('valid-first', [rule('daily')])
        file.toFile().setText(first + '\n<QuestDefinition id = "unfinished"', 'UTF-8')

        when:
        QuestDefinitionSeedMain.run(args, new ModelServiceJre())

        then:
        def invalid = thrown(IllegalArgumentException)
        invalid.message == 'Invalid private quest seed document'
        !persisted('valid-first').exists()
        !persisted('unfinished').exists()
        (manifest.exists() ? manifest.bytes.toList() : null) == beforeManifest
        (persisted('pre-existing').exists() ? persisted('pre-existing').bytes.toList() : null) == beforeDefinition

        when:
        file.toFile().setText(first + '\n// trailing whitespace and comment\n' +
                definition('unfinished', null) + '\n', 'UTF-8')

        then:
        QuestDefinitionSeedMain.run(args, new ModelServiceJre()) == 2
        QuestDefinitionSeedMain.run(args, new ModelServiceJre()) == 0

        where:
        existing << [false, true]
    }

    @Unroll
    def "invalid recurrence fails before any definition is persisted: #reason"() {
        given:
        input(definition('valid-first', [rule('daily')]) + "<QuestDefinition ${attributes} />")

        when:
        seed()

        then:
        def error = thrown(IllegalStateException)
        error.cause instanceof IllegalArgumentException
        error.cause.message.contains('recurrence.xapi')
        error.cause.message.contains(reason)
        !persisted('valid-first').exists()
        !new File(directory, 'lifequest-quests.rpc').exists()

        where:
        attributes                                                         | reason
        'id = "bad" rules = true'                                           | 'rules must be an array'
        rulesAttrs('<ChildRef />')                                          | 'expected a RecurrenceRule'
        "rules = [${rule('daily')}]"                                         | 'requires an id'
        rulesAttrs(rule(' daily '))                                         | 'invalid or duplicate RecurrenceRule ruleId'
        rulesAttrs(rule('daily') + ', ' + rule('daily'))                     | 'invalid or duplicate RecurrenceRule ruleId'
        rulesAttrs('<RecurrenceRule ruleId = "daily" />')                    | 'expected a ModelDuration'
        rulesAttrs(rule('daily', null, DAILY.replace('1', '2')))             | 'cadence must be one DAY'
        rulesAttrs(rule('daily', DAY_START.replace('DAILY', 'WEEKLY')))      | 'kind must be DAILY'
        rulesAttrs(rule('daily', DAY_START.replace('hour = 0', 'hour = 24'))) | 'hour must be an integer'
        rulesAttrs(rule('daily', DAY_START.replace('minute = 0', 'minute = 60'))) | 'minute must be an integer'
        rulesAttrs(rule('daily', DAY_START.replace('minute = 0', '')))       | 'minute must be an integer'
        rulesAttrs(rule('daily').replace('ruleId', 'autoMaterialize = true ruleId')) |
                'unknown or duplicate RecurrenceRule attribute'
    }

    def "a typed DAILY anchor retains its authored key and bytes when its rule changes namespace"() {
        given:
        def models = new ModelServiceJre()
        models.setRootDir(new File(directory, 'models'))
        QuestModelModule.create(models)
        def source = models.create(QuestDefinition)
        source.key = models.newKey('authored', 'qdef', 'keyed-day')
        def daily = models.create(RecurrenceRule)
        daily.key = source.key.getChild('qrule', 'daily')
        daily.ruleId = 'daily'
        daily.parentDefinitionKey = source.key
        daily.active = true
        daily.autoMaterialize = false
        daily.cadence = ModelDuration.duration(1, DurationUnit.DAY)
        daily.anchor = models.create(TimeAnchor)
        daily.anchor.key = daily.key.getChild('tanc', 'morning')
        daily.anchor.kind = TimeAnchorKind.DAILY
        daily.anchor.hour = 7
        daily.anchor.minute = 45
        source.rules = [daily] as RecurrenceRule[]
        def authoredKey = models.keyToString(daily.anchor.key)
        def authoredBytes = models.serialize(TimeAnchor, daily.anchor).toSource().getBytes('UTF-8')
        def importDaily = {
            def result = new CompletableFuture<Integer>()
            new QuestDefinitionSeeder(models).seedMissing(NAMESPACE, [source], SuccessHandler.handler(
                    { result.complete(it) }, { result.completeExceptionally(it) }))
            result.get(10, TimeUnit.SECONDS)
        }

        when:
        def created = importDaily()
        def stored = reopen('keyed-day').rules[0]
        def beforeRetry = persisted('keyed-day').bytes

        then:
        created == 1
        stored.key.namespace == NAMESPACE
        stored.parentDefinitionKey.namespace == NAMESPACE
        models.keyToString(stored.anchor.key) == authoredKey
        models.serialize(TimeAnchor, stored.anchor).toSource().getBytes('UTF-8') == authoredBytes
        models.keyToString(daily.anchor.key) == authoredKey
        importDaily() == 0
        persisted('keyed-day').bytes == beforeRetry
    }

    def "the picker WEEK element and an unchanged DAY share a qdef and reopen through canonical model keys"() {
        given:
        def element = RecurrenceRules.exportWeekly('school', 2, 31, '2027-01-04', 465, 'America/Regina')
        input(definition('mixed', [rule('daily', DAY_START), element]))

        when:
        def saved = seed()
        def before = persisted('mixed').bytes.toList()
        def model = reopen('mixed')
        def week = RecurrenceRules.week(model.rules[1])

        then:
        saved == 1
        model.rules*.ruleId == ['daily', 'school']
        RecurrenceRules.exportRule(model.rules[0]) == rule('daily', DAY_START)
        [week.intervalWeeks, week.weekdayMask, week.anchorMonday, week.minuteOfDay, week.zoneId] ==
                [2, 31, '2027-01-04', 465, 'America/Regina']
        RecurrenceRules.exportRule(model.rules[1]) == element
        model.rules[1].key.parent.id == 'mixed'
        model.rules[1].anchor.key.parent.id == 'school'
        model.rules[1].anchor.key.namespace == NAMESPACE
        model.rules[1].anchor.key.parent.parent.namespace == NAMESPACE
        !model.rules[1].autoMaterialize
        seed() == 0
        persisted('mixed').bytes.toList() == before
    }

    @Unroll
    def "rejects incomplete or mixed weekly grammar before storing any qdef: #wrong"() {
        given:
        def element = RecurrenceRules.exportWeekly('school', 2, 31, '2027-01-04', 465, 'America/Regina')
        input(definition('valid-first', [rule('daily')]) + definition('invalid', [element.replace(from, to)]))

        when:
        seed()

        then:
        def failure = thrown(IllegalStateException)
        failure.cause instanceof IllegalArgumentException
        failure.cause.message.contains('recurrence.xapi')
        !persisted('valid-first').exists()
        !persisted('invalid').exists()

        where:
        from                           | to                                | wrong
        'weekdayMask = 31'             | ''                                | 'missing weekday mask'
        'weekdayMask = 31'             | 'weekdayMask = 128'               | 'invalid weekday mask'
        '2027-01-04'                   | '2027-01-05'                      | 'non-Monday anchor'
        'America/Regina'               | 'No/SuchZone'                     | 'invalid zone'
        'amount = 2'                   | 'amount = 2147483648'             | 'overflowed interval'
        'amount = 2'                   | 'amount = 0'                      | 'zero interval'
        'kind = "WEEKLY"'              | 'kind = "DAILY"'                  | 'mixed anchor'
        'amount = 2 unit = "WEEK"'      | 'amount = 1 unit = "DAY"'         | 'weekly fields on DAY'
        'weekdayMask = 31'             | 'weekdayMask = 31 weekdayMask=1'  | 'duplicate calendar field'
    }

    @Unroll
    def "a typed seed refuses a weekly anchor with #caseName without altering or storing the source"() {
        given:
        def models = new ModelServiceJre()
        models.setRootDir(new File(directory, 'models'))
        QuestModelModule.create(models)
        def owner = models.newKey('authored', 'qdef', 'typed')
        def definition = models.create(QuestDefinition)
        definition.key = owner
        def weekly = RecurrenceRules.weekly(owner, 'school', 2, 31, '2027-01-04', 465, 'America/Regina')
        def other = RecurrenceRules.weekly(models.newKey('different', 'qdef', 'other'),
                'school', 2, 31, '2027-01-04', 465, 'America/Regina')
        weekly.anchor.key.parent = orphan ? null : other.key
        definition.rules = [weekly] as net.wti.quest.api.RecurrenceRule[]
        def beforeRule = models.keyToString(weekly.key)
        def beforeAnchor = models.keyToString(weekly.anchor.key)
        def result = new CompletableFuture<Integer>()

        when:
        new QuestDefinitionSeeder(models).seedMissing(NAMESPACE, [definition], SuccessHandler.handler(
                { result.complete(it) }, { result.completeExceptionally(it) }))
        result.get(10, TimeUnit.SECONDS)

        then:
        def failure = thrown(ExecutionException)
        failure.cause instanceof IllegalArgumentException
        !persisted('typed').exists()
        models.keyToString(weekly.key) == beforeRule
        models.keyToString(weekly.anchor.key) == beforeAnchor

        where:
        orphan | caseName
        true   | 'no parent'
        false  | 'a different parent'
    }

    private static String rulesAttrs(String rules) {
        "id = \"bad\" rules = [${rules}]"
    }

    private static String rule(String id, String anchor = null, String cadence = DAILY) {
        "<RecurrenceRule ruleId = \"${id}\" cadence = ${cadence}" +
                (anchor == null ? ' />' : " anchor = ${anchor} />")
    }

    private static String definition(String id, List<String> rules) {
        "<QuestDefinition id = \"${id}\" title = \"Synthetic routine\" active = true auto = false" +
                (rules == null ? '' : " rules = [${rules.join(', ')}]") + ' />\n'
    }

    private void input(String source) {
        def file = new File(directory, 'source/META-INF/models/qdef/recurrence.xapi')
        file.parentFile.mkdirs()
        file.setText(source, 'UTF-8')
    }

    private int seed() {
        QuestDefinitionSeedMain.run([
                "--seed-root=${new File(directory, 'source')}",
                "--model-dir=${new File(directory, 'models')}",
                "--namespace=${NAMESPACE}",
                "--manifest-out=${new File(directory, 'lifequest-quests.rpc')}"
        ] as String[], new ModelServiceJre())
    }

    private QuestDefinition reopen(String id) {
        def models = new ModelServiceJre()
        models.setRootDir(new File(directory, 'models'))
        QuestModelModule.create(models)
        def result = new CompletableFuture<QuestDefinition>()
        models.load(QuestDefinition, models.newKey(NAMESPACE, 'qdef', id), SuccessHandler.handler(
                { result.complete(it) }, { result.completeExceptionally(it) }))
        result.get(10, TimeUnit.SECONDS)
    }

    private File persisted(String id) {
        new File(directory, "models/${NAMESPACE}/qdef/${id}")
    }
}
