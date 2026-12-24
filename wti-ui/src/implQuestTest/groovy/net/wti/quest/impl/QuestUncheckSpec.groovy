package net.wti.quest.impl

import net.wti.quest.api.ChecklistSnapshot
import net.wti.quest.api.LiveQuest
import net.wti.quest.api.QuestAtomicCompletion
import net.wti.quest.api.QuestCompletionCodec
import net.wti.quest.api.QuestCompletionCommand
import net.wti.quest.api.QuestCompletionResult
import net.wti.quest.api.QuestDefinition
import net.wti.quest.api.QuestStatus
import net.wti.time.api.ModelDay
import spock.lang.Specification
import xapi.model.api.ModelKey
import xapi.model.tools.PrimitiveSerializerDefault
import xapi.util.api.ErrorHandler
import xapi.util.api.SuccessHandler

import static net.wti.quest.impl.ChecklistProjectionServiceSpec.definition
import static net.wti.quest.impl.ChecklistProjectionServiceSpec.result

class QuestUncheckSpec extends Specification {
    Provider models = new Provider()
    ModelDay day
    QuestDefinition root
    ModelKey rootKey, water, snack
    ChecklistIntentService intents

    def setup() {
        day = models.create(ModelDay); day.dayNum = 42
        day.key = models.newKey('child-a','day','42').setKeyType(ModelKey.KEY_TYPE_LONG)
        root = definition(models,'packing',['water','snack'])
        def started = result { new ChecklistProjectionService(models).start(day,root.key,it) }.value
        rootKey = models.keyFromString(started.root.liveKey)
        water = models.keyFromString(started.children[0].liveKey)
        snack = models.keyFromString(started.children[1].liveKey)
        models.writes.clear()
        intents = new ChecklistIntentService(models)
    }

    LiveQuest stored(ModelKey key) { models.records[models.keyToString(key)] as LiveQuest }
    Map check(ModelKey key) { result { intents.complete(day,root.key,key,{ true },it) } }
    Map uncheck(ModelKey key, long at) { result { intents.uncheck(day,root.key,key,at,{ true },it) } }

    def 'unchecking a child reopens its finished parent and leaves the sibling checked'() {
        given:
        check(water); ChecklistSnapshot full = check(snack).value
        def sibling = stored(snack).finishedAtMillis
        expect:
        full.root.complete && full.children.every { it.canUncheck() }
        when:
        def answer = uncheck(water, full.children[0].finishedAtMillis)
        then:
        !answer.error
        !answer.value.root.complete && !answer.value.root.canComplete()
        !answer.value.children[0].complete && answer.value.children[0].canComplete()
        answer.value.children[1].complete && stored(snack).finishedAtMillis == sibling
        models.writes.empty
        when: 'checking it again closes the parent again, both at new times'
        def before = [stored(water).finishedAtMillis, stored(rootKey).finishedAtMillis]
        def again = check(water)
        then:
        !again.error && again.value.root.complete
        stored(water).finishedAtMillis > before[0] && stored(rootKey).finishedAtMillis > before[1]
        stored(water).status == QuestStatus.FINISHED
    }

    def 'unchecking a parent keeps its children checked and does not complete it again'() {
        given:
        check(water); ChecklistSnapshot full = check(snack).value
        int requests = models.requests
        when:
        def answer = uncheck(rootKey, full.root.finishedAtMillis)
        then:
        !answer.error && models.requests == requests
        !answer.value.root.complete && answer.value.root.canComplete()
        answer.value.children.every { it.complete }
    }

    def 'an uncheck of another completion, or of an open quest, changes nothing'() {
        given:
        def at = check(water).value.children[0].finishedAtMillis
        when:
        def wrong = uncheck(water, at + 1)
        def open = uncheck(snack, at)
        then:
        wrong.error instanceof IllegalStateException && open.error instanceof IllegalStateException
        stored(water).status == QuestStatus.FINISHED && stored(snack).status == QuestStatus.ACTIVE
        when: 'a repeated uncheck whose first reply was lost still succeeds'
        def first = uncheck(water, at), repeat = uncheck(water, at)
        then:
        !first.error && !repeat.error && !repeat.value.children[0].complete
    }

    def 'an old queued completion is refused, and its replayed receipt never repaints'() {
        given:
        def at = check(water).value.children[0].finishedAtMillis
        def receipt = models.last
        uncheck(water, at)
        when: 'unseen v1 command from before the uncheck'
        def stale = result { new AsyncQuestCompletionService(models).complete(day,water,it) }
        then:
        stale.error instanceof IllegalStateException && stored(water).status == QuestStatus.ACTIVE
        when: 'the original acknowledgment arrives again'
        models.replay = receipt
        def replayed = result { new AsyncQuestCompletionService(models).complete(day,water,it) }
        then:
        !replayed.error && !replayed.value.children[0].complete
    }

    def 'providers without uncheck refuse before any request'() {
        given:
        def plain = new QuestAtomicCompletionSpec.Atomic()
        when:
        def answer = result { new ChecklistIntentService(plain).uncheck(day,root.key,water,5L,{ true },it) }
        then:
        answer.error instanceof UnsupportedOperationException && plain.requests == 0
    }

    def 'v1 commands stay byte-identical and later protocols carry their generation'() {
        given:
        def codec = new PrimitiveSerializerDefault()
        def fields = [QuestCompletionCommand.PROTOCOL,'op','day','live'].collect { codec.serializeString(it) }.join('')
        expect:
        QuestCompletionCodec.encodeCommand(codec, QuestCompletionCommand.complete('op','day','live',null)) == fields
        [QuestCompletionCommand.AGAIN, QuestCompletionCommand.UNCHECK].every {
            def command = new QuestCompletionCommand(it,'op','day','live',77L)
            QuestCompletionCodec.decodeCommand(codec, QuestCompletionCodec.encodeCommand(codec, command)) == command
        }
        when:
        new QuestCompletionCommand(protocol,'op','day','live',generation)
        then:
        thrown(IllegalArgumentException)
        where:
        protocol                        | generation
        QuestCompletionCommand.PROTOCOL | 5L
        QuestCompletionCommand.AGAIN    | null
        QuestCompletionCommand.UNCHECK  | 0L
    }

    static class Provider extends ChecklistProjectionServiceSpec.Backend implements QuestAtomicCompletion {
        int requests
        long now = 456L
        QuestCompletionResult last, replay
        boolean supportsAtomicCompletion() { true }
        boolean supportsUncheck() { true }
        ModelDay copy(ModelKey dayKey) {
            def captured = create(ModelDay); captured.key = keyFromString(keyToString(dayKey)); captured.dayNum = dayKey.id as int
            captured
        }
        void complete(ModelKey dayKey, ModelKey live, SuccessHandler<QuestCompletionResult> callback) {
            complete(dayKey, live, null, callback)
        }
        void complete(ModelKey dayKey, ModelKey live, Long reopenedFrom, SuccessHandler<QuestCompletionResult> callback) {
            requests++
            if (replay != null) { callback.onSuccess(replay); return }
            def plan = result { new QuestCompletionPlanner(this,{ now }).prepare(copy(dayKey),live,it) }
            if (plan.error) { (callback as ErrorHandler).onError(plan.error); return }
            // The server applies this same rule before it commits.
            if (plan.value.reopenedFrom != reopenedFrom) {
                (callback as ErrorHandler).onError(new IllegalStateException('older generation')); return
            }
            put(plan.value.live); put(plan.value.history)
            last = new QuestCompletionResult(QuestCompletionCommand.complete('operation',keyToString(dayKey),keyToString(live),reopenedFrom),
                    plan.value.live, plan.value.history)
            callback.onSuccess(last)
        }
        void uncheck(ModelKey dayKey, ModelKey live, long completedAt, SuccessHandler<QuestCompletionResult> callback) {
            def plan = result { new QuestUncheckPlanner(this,{ now }).prepare(copy(dayKey),live,completedAt,it) }
            if (plan.error) { (callback as ErrorHandler).onError(plan.error); return }
            put(plan.value.live); plan.value.ancestors.each { put(it) }
            callback.onSuccess(new QuestCompletionResult(new QuestCompletionCommand(QuestCompletionCommand.UNCHECK,'undo',
                    keyToString(dayKey),keyToString(live),completedAt), plan.value.live, plan.value.history))
        }
    }
}
