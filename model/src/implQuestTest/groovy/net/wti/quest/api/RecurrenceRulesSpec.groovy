package net.wti.quest.api

import net.wti.time.api.DurationUnit
import net.wti.time.api.ModelDuration
import spock.lang.Specification
import xapi.model.X_Model

class RecurrenceRulesSpec extends Specification {
    def "the existing qrule model retains an anchored fortnight across serialization"() {
        given:
        def owner = X_Model.newKey("calendar", QuestDefinition.MODEL_QUEST_DEFINITION, "school")
        def rule = RecurrenceRules.weekly(owner, "morning", 2, 17, "2027-01-04", 465, "America/Regina")

        when:
        def reopened = X_Model.deserialize(RecurrenceRule, X_Model.serialize(RecurrenceRule, rule))
        def week = RecurrenceRules.week(reopened)

        then:
        [week.intervalWeeks, week.weekdayMask, week.anchorMonday, week.minuteOfDay, week.zoneId] ==
                [2, 17, "2027-01-04", 465, "America/Regina"]
        !reopened.autoMaterialize
        RecurrenceRules.exportRule(reopened) ==
                RecurrenceRules.exportWeekly("morning", 2, 17, "2027-01-04", 465, "America/Regina")
    }

    def "the exported weekly rule requires an actual Monday, explicit zone, interval, mask and minute"() {
        when:
        RecurrenceRules.exportWeekly("morning", interval, mask, monday, minute, zone)

        then:
        thrown(IllegalArgumentException)

        where:
        interval | mask | monday       | minute | zone
        0        | 1    | "2027-01-04" | 0      | "UTC"
        1        | 0    | "2027-01-04" | 0      | "UTC"
        1        | 128  | "2027-01-04" | 0      | "UTC"
        2        | 1    | "2027-01-05" | 0      | "UTC"
        2        | 1    | "2027-01-04" | 1440   | "UTC"
        1        | 1    | "2027-01-04" | 360    | "MadeUp/Zone"
    }

    def "weekly ownership is scoped to the definition and manual DAY export stays compatible"() {
        given:
        def rule = RecurrenceRules.weekly(QuestDefinition.newKey("first"), "same", 1, 64, "2027-01-04", 0, "UTC")
        def day = X_Model.create(RecurrenceRule)
        day.ruleId = "daily"
        day.active = true
        day.autoMaterialize = false
        day.cadence = ModelDuration.duration(1, DurationUnit.DAY)

        expect:
        RecurrenceRules.exportRule(day) == '<RecurrenceRule ruleId = "daily" cadence = <ModelDuration amount = 1 unit = "DAY" /> />'

        when:
        rule.parentDefinitionKey = QuestDefinition.newKey("second")
        RecurrenceRules.week(rule)

        then:
        thrown(IllegalArgumentException)
    }
}
