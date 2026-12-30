package net.wti.quest.impl

import net.wti.quest.api.*
import net.wti.time.api.ModelDay
import spock.lang.Specification
import xapi.jre.model.ModelServiceJre
import xapi.model.api.*
import xapi.util.api.ErrorHandler
import xapi.util.api.SuccessHandler
import xapi.fu.java.X_Jdk

class ChecklistProjectionServiceSpec extends Specification {
    Backend models = new Backend()
    ChecklistProjectionService service = new ChecklistProjectionService(models)
    ModelDay day
    QuestDefinition root

    def setup() {
        day = models.create(ModelDay)
        day.dayNum = 42
        day.key = models.newKey('child-a', ModelDay.MODEL_DAY, '42').setKeyType(ModelKey.KEY_TYPE_LONG)
        root = definition(models, 'packing', ['water', 'snack'])
    }

    def 'a generated grandchild belongs to its immediate parent and gates only its ancestors'() {
        given:
        def suffix = UUID.randomUUID().toString()
        def water = definition(models, 'water', ['subquest-' + suffix])
        water.children[0].key = models.newKey('', 'qchild', 'member-' + suffix)
        models.put(water)
        def intents = new ChecklistIntentService(models)

        when:
        def started = result { service.start(day, root.key, it) }
        then:
        !started.error
        started.value.children*.nestingLevel == [0, 1, 0]
        started.value.children*.waitingForChildren == [true, false, false]
        started.value.children[1].memberId == null
        started.value.children[2].canComplete()

        when:
        def leaf = models.keyFromString(started.value.children[1].liveKey)
        def parent = models.keyFromString(started.value.children.first().liveKey)
        then:
        models.keyToString(leaf.parent) == models.keyToString(parent)
        result { intents.complete(day, root.key, parent, { true }, it) }.error

        when:
        def saved = result { intents.complete(day, root.key, leaf, { true }, it) }
        def reopened = result { service.load(day, root.key, it) }
        then:
        !saved.error
        reopened.value.children*.liveKey == started.value.children*.liveKey
        reopened.value.children*.complete == [false, true, false]
        reopened.value.children.first().canComplete()
        !reopened.value.root.canComplete()
    }

    def 'nested notes use the full stable member path and reject ambiguous ancestors'() {
        given:
        def middle = UUID.randomUUID().toString()
        def leaf = UUID.randomUUID().toString()
        def water = definition(models, 'water', ['subquest-' + middle])
        def branch = definition(models, 'subquest-' + middle, ['subquest-' + leaf])
        root.children[0].key = models.newKey('', 'qchild', 'water-slot')
        water.children[0].key = models.newKey('', 'qchild', 'member-' + middle)
        branch.children[0].key = models.newKey('', 'qchild', 'member-' + leaf)
        [root, water, branch].each { models.put(it) }
        def path = 'water-slot/member-' + middle

        when:
        def loaded = result { service.load(day, root.key, it) }.value
        def started = result { service.start(day, root.key, it) }.value

        then:
        loaded.children*.memberId == ['water-slot', path, path + '/member-' + leaf, null]
        started.children*.memberId == loaded.children*.memberId

        when:
        root.children[1].key = models.newKey('', 'qchild', 'water-slot')
        models.put(root)

        then:
        result { service.load(day, root.key, it) }.value.children*.memberId == [null, null, null, null]
    }

    def 'definition browse has no owner or write and preserves member order and quantity'() {
        when:
        def answer = result { service.loadDefinition(root.key, it) }
        then:
        !answer.error
        answer.value.children*.title == ['water', 'snack']
        answer.value.children*.quantity == [1, 2]
        answer.value.root.liveKey == null
        !answer.value.canStart()
        !answer.value.root.canComplete()
        models.writes.empty
        when:
        answer.value.children.clear()
        then:
        thrown(UnsupportedOperationException)
    }

    def 'a revised definition is shown alongside an active occurrence without replacing its editable or historical text'() {
        given:
        root.description = 'Authored instructions'
        models.put(root)
        def initial = result { service.start(day, root.key, it) }.value
        def writes = models.writes.size()
        root.title = 'Revised packing list'
        root.description = 'Current instructions\nSecond line'
        models.put(root)
        def live = models.records[initial.root.liveKey]
        live.description = 'Edited for this run'

        when:
        def active = result { service.load(day, root.key, it) }.value
        def unchanged = active.children.first()
        def browsed = result { service.loadDefinition(root.key, it) }.value

        then:
        active.root.liveKey == initial.root.liveKey
        active.root.title == 'packing'
        active.root.description == 'Edited for this run'
        active.root.currentDefinitionText.title == 'Revised packing list'
        active.root.currentDefinitionText.description == 'Current instructions\nSecond line'
        unchanged.currentDefinitionText == null
        browsed.root.title == 'Revised packing list'
        browsed.root.currentDefinitionText == null
        models.writes.size() == writes

        when:
        live.status = QuestStatus.FINISHED
        def done = result { service.load(day, root.key, it) }.value

        then:
        done.root.description == 'Edited for this run'
        done.root.currentDefinitionText == null
        models.writes.size() == writes
    }

    def 'ordinary #scope browse of stable nested definitions loads without writing'() {
        given:
        def ids = ['travel', 'luggage', 'toiletries', 'toothbrush']
        def memberIds = ['pack', 'wash-bag', 'brush']
        def defs = ids.indices.reverse().collect { i ->
            def value = definition(models, ids[i], i == ids.size() - 1 ? [] : [ids[i + 1]])
            if (i < memberIds.size()) {
                value.children[0].key = models.newKey('', 'qchild', memberIds[i])
            }
            models.put(value)
            value
        }.reverse()
        def keys = defs.collect { models.keyToString(it.key) }
        def parent = day.key
        def progressKeys = ids.collect { id ->
            parent = parent.getChild('lv', id)
            models.keyToString(parent)
        }

        when:
        def answer = result { withDay ? service.load(day, defs[0].key, it) : service.loadDefinition(defs[0].key, it) }

        then:
        !answer.error
        def rows = [answer.value.root] + answer.value.children
        rows*.definitionKey == keys
        rows*.title == ids
        rows*.nestingLevel == [0, 0, 1, 2]
        answer.value.canStart() == withDay
        rows*.liveKey == (withDay ? progressKeys : [null, null, null, null])
        rows*.memberId == (withDay ? [null, 'pack', 'pack/wash-bag', 'pack/wash-bag/brush'] : [null, null, null, null])
        rows.every { !it.started && !it.canComplete() && !it.canUncheck() }
        models.loads == (withDay ? keys + progressKeys : keys)
        models.writes.empty

        where:
        scope      | withDay
        'no owner' | false
        'owner/day' | true
    }

    def 'stable imported membership supports #action, nested ticking and reload without editing definitions'() {
        given:
        def section = definition(models, 'section', ['first', 'second'])
        section.children[0].key = models.newKey('', 'qchild', 'check-a')
        section.children[1].key = models.newKey('', 'qchild', 'check-b')
        section.children[1].quantity = 1
        models.put(section)
        def list = definition(models, 'inspection', ['section'])
        list.children[0].key = models.newKey('', 'qchild', 'group')
        models.put(list)
        def paths = ['group', 'group/check-a', 'group/check-b']
        def intents = new ChecklistIntentService(models)

        when:
        def initial = result { service.load(day, list.key, it) }.value

        then:
        initial.canStart()
        initial.children*.memberId == paths
        models.writes.empty

        when:
        def ready = explicitStart ? result { service.start(day, list.key, it) }.value : initial
        def leaf = models.keyFromString(ready.children[1].liveKey)

        then:
        ready.children*.memberId == paths
        ready.children[1].canComplete() == explicitStart
        models.writes*.key*.kind == (explicitStart ? ['lv', 'lv', 'lv', 'lv'] : [])
        models.keyToString(leaf.parent.parent.parent) == models.keyToString(day.key)

        when:
        def saved = result { intents.complete(day, list.key, leaf, { true }, it) }
        def reopened = result { service.load(day, list.key, it) }.value

        then:
        !saved.error
        reopened.children*.liveKey == initial.children*.liveKey
        reopened.children*.memberId == paths
        reopened.children*.complete == [false, true, false]
        !reopened.root.complete && !reopened.children.first().canComplete()
        reopened.children.last().canComplete()
        models.writes*.key*.kind == ['lv', 'lv', 'lv', 'lv', 'dn', 'lv']
        models.writes*.key*.id == ['inspection', 'section', 'first', 'second', 'first', 'first']
        models.records[models.keyToString(section.key)].children().iterator().collect { it.key.id } == ['check-a', 'check-b']
        models.records[models.keyToString(list.key)].children[0].definitionKey.id == 'section'

        when: 'the next day reads the same definitions without inheriting progress'
        def tomorrow = models.create(ModelDay)
        tomorrow.dayNum = 43
        tomorrow.key = models.newKey('child-a', ModelDay.MODEL_DAY, '43').setKeyType(ModelKey.KEY_TYPE_LONG)
        models.writes.clear()
        def next = result { service.load(tomorrow, list.key, it) }.value

        then:
        next.canStart()
        next.children.every { !it.started && !it.complete }
        next.children*.memberId == paths
        models.writes.empty

        where:
        action           | explicitStart
        'explicit Start' | true
        'first tick'     | false
    }

    def 'stable imported membership still refuses #problem before writing progress'() {
        given:
        def section = definition(models, 'section', ['first'])
        section.children[0].key = models.newKey('', 'qchild', 'check-a')
        models.put(section)
        def list = definition(models, 'inspection', ['section'])
        list.children[0].key = models.newKey('', 'qchild', 'group')
        models.put(list)
        def leaf = models.records[models.keyToString(section.children[0].definitionKey)]
        if (problem == 'restricted leaf') {
            restrict(models, leaf, 'users-empty')
        }
        if (problem == 'inactive leaf') {
            leaf.active = false
        }
        if (problem == 'mismatched day') {
            day.dayNum = 43
        }

        when:
        def answer = result { service.start(problem == 'no owner/day' ? null : day, list.key, it) }

        then:
        answer.error
        models.writes.empty

        where:
        problem << ['no owner/day', 'mismatched day', 'restricted leaf', 'inactive leaf']
    }

    def 'mixed reads retain a generated completion and isolate the imported branch'() {
        given:
        def suffix = UUID.randomUUID().toString()
        def generated = 'subquest-' + suffix
        def snack = definition(models, 'snack', [generated])
        snack.children[0].key = models.newKey('', 'qchild', 'member-' + suffix)
        root.children[0].key = models.newKey('', 'qchild', 'water-slot')
        root.children[1].key = models.newKey('', 'qchild', 'snack-slot')
        [root, snack].each { models.put(it) }
        def prior = result { service.start(day, root.key, it) }.value
        def generatedRow = prior.children.last()
        def generatedProgress = models.records[generatedRow.liveKey]
        generatedProgress.title = 'Existing occurrence title'
        generatedProgress.description = 'Existing occurrence detail'
        generatedProgress.status = QuestStatus.FINISHED
        generatedProgress.finishedAtMillis = 120L
        models.put(generatedProgress)
        def water = definition(models, 'water', ['imported-child'])
        water.children[0].key = models.newKey('', 'qchild', 'imported-member')
        models.put(water)
        models.loads.clear()
        models.writes.clear()

        when:
        def answer = result { service.load(day, root.key, it) }

        then:
        !answer.error
        def snapshot = answer.value
        def rows = [snapshot.root] + snapshot.children
        rows*.definitionKey == [prior.root.definitionKey, prior.children[0].definitionKey,
                models.keyToString(water.children[0].definitionKey), prior.children[1].definitionKey, generatedRow.definitionKey]
        rows*.nestingLevel == [0, 0, 1, 0, 1]
        rows*.started == [true, true, false, true, true]
        rows*.complete == [false, false, false, false, true]
        rows.last().title == 'Existing occurrence title'
        rows.last().description == 'Existing occurrence detail'
        rows.last().finishedAtMillis == 120L
        !snapshot.canStart()
        rows.last().liveKey == generatedRow.liveKey
        rows.last().canUncheck()
        rows[2].liveKey == null && rows[2].memberId == null
        !rows[2].canComplete() && !rows[2].canUncheck()
        models.loads.containsAll([prior.root.liveKey, prior.children[0].liveKey,
                prior.children[1].liveKey, generatedRow.liveKey])
        models.writes.empty

        when:
        def attempted = result { service.start(day, root.key, it) }

        then:
        attempted.error instanceof UnsupportedOperationException
        models.writes.empty
    }

    def 'an imported occurrence with an unverified ancestor is readable but cannot become a completion target'() {
        given:
        def started = result { service.start(day, root.key, it) }.value
        def water = definition(models, 'water', ['imported-child'])
        water.children[0].key = models.newKey('', 'qchild', 'imported-member')
        models.put(water)
        def parent = models.records[started.children.first().liveKey]
        def occurrence = models.copy(parent)
        occurrence.key = parent.key.getChild('lv', 'imported-child')
        occurrence.liveKey = 'imported-child'
        occurrence.sourceDefinitionKey = water.children[0].definitionKey
        models.put(occurrence)
        models.writes.clear()

        when:
        def snapshot = result { service.load(day, root.key, it) }.value
        def intents = new ChecklistIntentService(models)
        def denied = result { intents.complete(day, root.key, occurrence.key, { true }, it) }
        def planner = new QuestCompletionPlanner(models, { 200L })
        def direct = result { planner.prepare(day, occurrence.key, it) }

        then:
        snapshot.children[1].started
        snapshot.children[1].liveKey == null
        snapshot.children[1].memberId == null
        !snapshot.children[1].canComplete()
        denied.error && direct.error
        models.writes.empty
    }

    def 'browse does not fall back through unsupported nested composition'() {
        given:
        def parent = definition(models, 'water', ['imported-nested'])
        parent.children[0].key = models.newKey('', 'qchild', 'imported-member')
        parent.children[0].role = ChildRole.OPTIONAL
        models.put(parent)

        expect:
        result { service.loadDefinition(root.key, it) }.error instanceof UnsupportedOperationException
        models.writes.empty
    }

    def 'an explicit tick on a flat imported checklist survives reload without definition writes'() {
        given:
        def checks = (1..12).collect { 'item-' + it }
        def list = definition(models, 'inspection', checks)
        checks.eachWithIndex { id, i ->
            list.children[i].key = models.newKey('', 'qchild', 'check-' + id)
            list.children[i].quantity = 1
        }
        models.put(list)
        def intents = new ChecklistIntentService(models)

        when:
        def browse = result { service.loadDefinition(list.key, it) }.value
        def before = result { service.load(day, list.key, it) }.value

        then:
        !browse.canStart()
        browse.children.every { !it.liveKey && !it.canComplete() && !it.canUncheck() }
        before.canStart()
        models.writes.empty

        when:
        def selected = models.keyFromString(before.children[4].liveKey)
        def saved = result { intents.complete(day, list.key, selected, { true }, it) }
        def reopened = result { service.load(day, list.key, it) }.value

        then:
        !saved.error
        reopened.children.findAll { it.complete }*.memberId == ['check-item-5']
        !reopened.root.complete
        reopened.children.count { it.canComplete() } == 11
        models.writes.every { it instanceof LiveQuest || it instanceof QuestCompleted }
        models.writes.findAll { it instanceof QuestCompleted }*.key*.id == ['item-5']
    }

    def 'a live generated sibling can finish without starting or acting on an imported branch'() {
        given:
        def suffix = UUID.randomUUID().toString()
        def snack = definition(models, 'snack', ['subquest-' + suffix])
        snack.children[0].key = models.newKey('', 'qchild', 'member-' + suffix)
        models.put(snack)
        def started = result { service.start(day, root.key, it) }.value
        def target = models.keyFromString(started.children.last().liveKey)
        def water = definition(models, 'water', ['imported-child'])
        water.children[0].key = models.newKey('', 'qchild', 'imported-member')
        models.put(water)
        def imported = models.keyFromString(started.children.first().liveKey).getChild('lv', 'imported-child')
        def intents = new ChecklistIntentService(models)
        models.writes.clear()

        when:
        def denied = result { intents.complete(day, root.key, imported, { true }, it) }
        def before = result { service.load(day, root.key, it) }.value

        then:
        denied.error
        !before.canStart()
        before.children.last().canComplete()
        before.children[1].liveKey == null
        models.writes.empty

        when:
        def saved = result { intents.complete(day, root.key, target, { true }, it) }
        def after = result { service.load(day, root.key, it) }.value

        then:
        !saved.error
        after.children*.complete == [false, false, false, true]
        !after.root.complete
        models.writes*.key*.kind.sort() == ['dn', 'lv']
        models.writes.every { it.key.id == target.id }
    }

    def 'load is read only and explicit start fills once with complete nested ownership'() {
        expect:
        result { service.load(day, root.key, it) }.value.canStart()
        models.writes.empty
        when:
        def first = result { service.start(day, root.key, it) }
        def second = result { service.start(day, root.key, it) }
        then:
        !first.error && !second.error
        models.writes.size() == 3
        first.value.children.every { it.started && it.canComplete() }
        !first.value.root.canComplete()
        def child = models.keyFromString(first.value.children[0].liveKey)
        child.namespace == 'child-a'
        child.parent.id == 'packing'
        child.parent.parent.keyType == ModelKey.KEY_TYPE_LONG
        models.keyToString(child.parent.parent) == models.keyToString(day.key)
    }

    def 'shared child definitions have independent list progress and immutable render values'() {
        given:
        def other = definition(models, 'outing', ['water'])
        def first = result { service.start(day, root.key, it) }.value
        def second = result { service.start(day, other.key, it) }.value
        when:
        def stored = models.records[first.children[0].liveKey]
        stored.title = 'changed later'
        then:
        first.children[0].title == 'water'
        first.children[0].liveKey != second.children[0].liveKey
    }

    def 'same definition in separate checklists retains distinct authored member identity'() {
        given:
        def other = definition(models, 'outing', ['water'])
        root.children().iterator().next().key = models.newKey('', 'qchild', 'packing-water-slot')
        other.children().iterator().next().key = models.newKey('', 'qchild', 'outing-water-slot')
        models.put(root)
        models.put(other)

        when:
        def browse = result { service.loadDefinition(root.key, it) }.value
        def first = result { service.start(day, root.key, it) }.value
        def second = result { service.start(day, other.key, it) }.value
        def reread = result { service.load(day, root.key, it) }.value

        then:
        browse.root.memberId == null && first.root.memberId == null
        browse.children*.memberId == ['packing-water-slot', null]
        first.children.first().definitionKey == second.children.first().definitionKey
        first.children.first().memberId == 'packing-water-slot'
        second.children.first().memberId == 'outing-water-slot'
        reread.children*.memberId == first.children*.memberId
    }

    def 'noncanonical and duplicate authored IDs are absent without changing checklist order'() {
        given:
        def edges = root.children().iterator().collect { it }
        edges[0].key = models.newKey('not-empty', 'qchild', 'water-slot')
        edges[1].key = models.newKey('', 'qchild', 'snack-slot')
        models.put(root)

        when:
        def malformed = result { service.loadDefinition(root.key, it) }.value

        then:
        malformed.children*.memberId == [null, 'snack-slot']

        when:
        edges[0].key = models.newKey('', 'qchild', 'snack-slot')
        models.put(root)
        def ambiguous = result { service.loadDefinition(root.key, it) }.value

        then:
        ambiguous.children*.title == ['water', 'snack']
        ambiguous.children*.memberId == [null, null]
        models.writes.empty
    }

    def 'existing terminal progress is preserved by start'() {
        given:
        def started = result { service.start(day, root.key, it) }.value
        def child = models.records[started.children[0].liveKey]
        child.status = QuestStatus.FINISHED
        child.finishedAtMillis = 123L
        models.writes.clear()
        when:
        def again = result { service.start(day, root.key, it) }
        then:
        !again.error
        again.value.children[0].complete
        child.finishedAtMillis == 123L
        models.writes.empty
    }

    def 'explicit inheritance and additional tags are copied without mutating definitions'() {
        given:
        root.tags = ['family'] as String[]
        def reference = root.children().iterator().next()
        reference.inheritTags = true
        reference.additionalTags = ['bag', 'family'] as String[]
        def water = models.records.values().find { it instanceof QuestDefinition && it.key.id == 'water' }
        water.tags = ['item'] as String[]
        models.put(root)
        when:
        def answer = result { service.start(day, root.key, it) }
        then:
        !answer.error
        models.records[answer.value.children[0].liveKey].tags as List == ['family', 'item', 'bag']
        water.tags as List == ['item']
    }

    def 'partial start failure stays visible and retry fills only missing records'() {
        given:
        models.failPersistId = 'snack'
        when:
        def failed = result { service.start(day, root.key, it) }
        def loaded = result { service.load(day, root.key, it) }.value
        then:
        failed.error
        loaded.root.started
        loaded.children*.started == [true, false]
        loaded.canStart()
        when:
        models.failPersistId = null
        models.writes.clear()
        def retry = result { service.start(day, root.key, it) }
        then:
        !retry.error
        models.writes*.key*.id == ['snack']
    }

    def 'existing restricted progress rejects load and start before filling missing siblings'() {
        given:
        def started = result { service.start(day, root.key, it) }.value
        def restricted = models.records[target == 'root' ? started.root.liveKey : started.children[0].liveKey]
        restrict(models, restricted, restriction)
        models.records.remove(started.children[1].liveKey)
        models.writes.clear()
        when:
        def loaded = result { service.load(day, root.key, it) }
        def attempted = result { service.start(day, root.key, it) }
        then:
        loaded.error
        attempted.error
        models.writes.empty
        where:
        target | restriction
        'root' | 'requirement'
        'child' | 'requirement'
        'root' | 'users-empty'
        'child' | 'users-empty'
        'root' | 'groups-empty'
        'child' | 'groups-empty'
        'root' | 'users-nonempty'
        'child' | 'users-nonempty'
        'root' | 'groups-nonempty'
        'child' | 'groups-nonempty'
    }

    def 'inactive definitions keep missing membership visible without advertising start'() {
        given:
        def inactive = target == 'root' ? root : models.records.values().find { it instanceof QuestDefinition && it.key.id == 'water' }
        inactive.active = false
        models.put(inactive)
        when:
        def loaded = result { service.load(day, root.key, it) }
        def attempted = result { service.start(day, root.key, it) }
        then:
        !loaded.error
        !loaded.value.canStart()
        loaded.value.children*.title == ['water', 'snack']
        loaded.value.children.every { !it.started }
        attempted.error
        models.writes.empty
        where:
        target << ['root', 'child']
    }

    def 'finished root with missing child stays complete and cannot offer finish starting'() {
        given:
        def started = result { service.start(day, root.key, it) }.value
        models.records[started.root.liveKey].status = QuestStatus.FINISHED
        models.records.remove(started.children[1].liveKey)
        models.writes.clear()
        when:
        def loaded = result { service.load(day, root.key, it) }
        def attempted = result { service.start(day, root.key, it) }
        then:
        !loaded.error
        loaded.value.root.complete
        !loaded.value.canStart()
        !loaded.value.children[1].started
        attempted.error
        models.writes.empty
    }

    def 'all unsupported composition validates before any progress writes'() {
        given:
        if (invalid == 'policy') root.completionPolicy = CompletionPolicy.ANY_OF
        if (invalid == 'role') root.children().iterator().next().role = ChildRole.OPTIONAL
        if (invalid == 'duplicate') {
            ChildRef duplicate = models.create(ChildRef)
            duplicate.definitionKey = root.children().iterator().next().definitionKey
            duplicate.quantity = 7
            root.children().add(duplicate)
        }
        if (invalid == 'cycle') root.children().iterator().next().definitionKey = root.key
        if (invalid == 'nested') definition(models, 'water', ['more'])
        if (invalid == 'requirements') root.toComplete = models.create(QuestRequirements)
        if (invalid == 'users-empty' || invalid == 'groups-empty') restrict(models, root, invalid)
        models.put(root)
        when:
        def answer = result { service.start(day, root.key, it) }
        then:
        answer.error
        models.writes.empty
        where:
        invalid << ['policy', 'role', 'duplicate', 'cycle', 'nested', 'requirements', 'users-empty', 'groups-empty']
    }

    def 'read errors and mismatched missing identities never become replacement writes'() {
        given:
        def liveKey = day.key.getChild('lv', root.key.id)
        models.loadErrors[models.keyToString(liveKey)] = errorKind == 'caused' ?
                new ModelNotFoundException(liveKey, new IOException('corrupt')) :
                new ModelNotFoundException(day.key.getChild('lv', 'different'))
        when:
        def answer = result { service.start(day, root.key, it) }
        then:
        answer.error
        models.writes.empty
        where:
        errorKind << ['caused', 'identity']
    }

    def 'same-id definition collision fails without altering existing progress'() {
        given:
        result { service.start(day, root.key, it) }
        def rival = definition(models, 'packing', ['water'], 'different-definition-owner')
        models.writes.clear()
        when:
        def answer = result { service.start(day, rival.key, it) }
        then:
        answer.error
        models.writes.empty
    }

    def 'start waits for each acknowledgment before reporting success'() {
        given:
        models.defer = true
        when:
        def answer = result { service.start(day, root.key, it) }
        then:
        answer.isEmpty()
        models.queued.size() == 1
        when:
        models.ack()
        models.ack()
        then:
        answer.isEmpty()
        when:
        models.ack()
        then:
        answer.value.children.every { it.started }
    }

    def 'incorrect day key type fails before model IO'() {
        given:
        day.key.keyType = ModelKey.KEY_TYPE_STRING
        when:
        def answer = result { service.start(day, root.key, it) }
        then:
        answer.error
        models.loads.empty
        models.writes.empty
    }

    static Map result(Closure action) {
        Map answer = [:]
        action(SuccessHandler.handler({ value -> answer.value = value }, { error -> answer.error = error }))
        answer
    }

    static void restrict(Backend models, HasRequirements model, String restriction) {
        if (restriction == 'requirement') model.toComplete = models.create(QuestRequirements)
        if (restriction.startsWith('users-')) {
            // Existing XApi setAll-prefix parsing misroutes setAllowedUsers to owedUsers.
            // Exercise the canonical persisted field rather than that unrelated setter defect.
            model.setProperty('allowedUsers', X_Jdk.setLinked())
            assert model.getAllowedUsers() != null
            if (restriction.endsWith('nonempty')) model.getAllowedUsers().add('different-owner')
        }
        if (restriction.startsWith('groups-')) {
            model.setProperty('allowedGroups', X_Jdk.setLinked())
            assert model.getAllowedGroups() != null
            if (restriction.endsWith('nonempty')) model.getAllowedGroups().add('different-group')
        }
    }

    static QuestDefinition definition(Backend models, String id, List<String> children = [], String namespace = 'definitions') {
        QuestDefinition value = models.create(QuestDefinition)
        value.key = models.newKey(namespace, 'qdef', id)
        value.title = id
        value.active = true
        value.completionPolicy = CompletionPolicy.ALL_OF
        children.eachWithIndex { childId, i ->
            QuestDefinition child = models.records.values().find { it instanceof QuestDefinition && it.key.namespace == namespace && it.key.id == childId }
            if (child == null) child = definition(models, childId, [], namespace)
            ChildRef ref = models.create(ChildRef)
            ref.definitionKey = child.key
            ref.role = ChildRole.PARALLEL
            ref.startPolicy = ChildStartPolicy.AFTER_PARENT_START
            ref.quantity = i + 1
            value.children().add(ref)
        }
        models.put(value)
        value
    }

    /// Real X_Model values with deterministic callback scheduling/fault injection; no disk/network.
    static class Backend extends ModelServiceJre {
        Map<String, Model> records = [:]
        Map<String, Throwable> loadErrors = [:]
        List<Model> writes = []
        List<String> loads = []
        List<Map> queued = []
        boolean defer
        boolean writeThenFail
        String failPersistId
        String failPersistKind

        Backend() { [QuestDefinition, ChildRef, ModelList, LiveQuest, QuestCompleted, QuestSnapshot, ModelDay].each { register(it) } }
        void put(Model model) { records[keyToString(model.key)] = copy(model) }
        Model copy(Model model) {
            Model copy = create(typeToClass(model.type))
            copy.absorb(model)
            copy.key = keyFromString(keyToString(model.key))
            copy
        }
        @Override void load(Class type, ModelKey key, SuccessHandler callback) {
            String encoded = keyToString(key)
            loads << encoded
            if (loadErrors.containsKey(encoded)) (callback as ErrorHandler).onError(loadErrors[encoded])
            else if (records.containsKey(encoded)) callback.onSuccess(copy(records[encoded]))
            else (callback as ErrorHandler).onError(new ModelNotFoundException(key))
        }
        @Override void persist(Model model, SuccessHandler callback) {
            writes << copy(model)
            if (defer) queued << [model: copy(model), callback: callback]
            else commit(model, callback)
        }
        void ack() {
            def next = queued.remove(0)
            commit(next.model as Model, next.callback as SuccessHandler)
        }
        void commit(Model model, SuccessHandler callback) {
            boolean fails = model.key.id == failPersistId || model.key.kind == failPersistKind
            if (!fails || writeThenFail) put(model)
            if (fails) (callback as ErrorHandler).onError(new IOException('injected write failure'))
            else callback.onSuccess(copy(model))
        }
    }
}
