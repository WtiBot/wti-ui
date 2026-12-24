package net.wti.quest.api;

import net.wti.time.api.DurationUnit;
import net.wti.time.api.ModelDuration;
import net.wti.time.api.TimeAnchor;
import net.wti.time.api.TimeAnchorKind;
import xapi.model.X_Model;
import xapi.model.api.ModelKey;

import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Base64;

/// Manual authored rules. WEEK is local wall time, DAY an optional logical-day offset.
/// No clock, implicit zone or scheduler is involved.
public final class RecurrenceRules {
    private RecurrenceRules() {}

    /// Immutable projection of a single rule. No separate persisted schedule.
    public static final class Week {
        public final int intervalWeeks, weekdayMask, minuteOfDay;
        public final String anchorMonday, zoneId;

        private Week(final int weeks, final int mask, final String monday, final int minute, final String zone) {
            checkWeek(weeks, mask, monday, zone);
            if (minute < 0 || minute >= 1440) {
                throw new IllegalArgumentException("Expected a minute of day from 0 to 1439");
            }
            intervalWeeks = weeks;
            weekdayMask = mask;
            anchorMonday = monday;
            minuteOfDay = minute;
            zoneId = zone;
        }

        // Preserve the positional qrule and tanc layouts, including unmodified DAY bytes.
        // This rule's embedded anchor key identifies its calendar. No extra store or record.
        private String calendarId() {
            return "week1_" + anchorMonday + "_" + weekdayMask + "_" +
                    Base64.getUrlEncoder().withoutPadding().encodeToString(zoneId.getBytes(StandardCharsets.UTF_8));
        }

        private String element(final String ruleId) {
            checkId(ruleId);
            return "<RecurrenceRule ruleId = \"" + ruleId + "\" cadence = <ModelDuration amount = "
                    + intervalWeeks + " unit = \"WEEK\" />" + anchorText(TimeAnchorKind.WEEKLY, minuteOfDay)
                    + " anchorMonday = \"" + anchorMonday + "\" weekdayMask = " + weekdayMask
                    + " zoneId = \"" + zoneId + "\" />";
        }
    }

    /// Emit a single rules-array element without initializing a model service in the editor.
    public static String exportWeekly(final String ruleId, final int intervalWeeks, final int weekdayMask,
                                      final String anchorMonday, final int minuteOfDay, final String zoneId) {
        return new Week(intervalWeeks, weekdayMask, anchorMonday, minuteOfDay, zoneId).element(ruleId);
    }

    /// Scope a stable rule ID to a definition. Monday is bit zero, Sunday bit six.
    public static RecurrenceRule weekly(final ModelKey definitionKey, final String ruleId,
                                        final int intervalWeeks, final int weekdayMask,
                                        final String anchorMonday, final int minuteOfDay, final String zoneId) {
        if (definitionKey == null || !QuestDefinition.MODEL_QUEST_DEFINITION.equals(definitionKey.getKind())
                || definitionKey.getId() == null || definitionKey.getId().trim().isEmpty()) {
            throw new IllegalArgumentException("Expected a definition key");
        }
        checkId(ruleId);
        final Week week = new Week(intervalWeeks, weekdayMask, anchorMonday, minuteOfDay, zoneId);
        final ModelKey key = definitionKey.getChild(RecurrenceRule.MODEL_RECURRENCE_RULE, ruleId)
                .setKeyType(ModelKey.KEY_TYPE_STRING);
        final TimeAnchor time = X_Model.create(TimeAnchor.class);
        time.setKey(key.getChild(TimeAnchor.MODEL_TIME_ANCHOR, week.calendarId()).setKeyType(ModelKey.KEY_TYPE_STRING));
        time.setKind(TimeAnchorKind.WEEKLY);
        time.setHour(minuteOfDay / 60);
        time.setMinute(minuteOfDay % 60);
        final RecurrenceRule rule = X_Model.create(RecurrenceRule.class);
        rule.setKey(key);
        rule.setParentDefinitionKey(definitionKey);
        rule.setRuleId(ruleId);
        rule.setCadence(ModelDuration.duration(intervalWeeks, DurationUnit.WEEK));
        rule.setAnchor(time);
        rule.setActive(true);
        rule.setAutoMaterialize(false);
        return rule;
    }

    /// Recover the five authored fields after reopening the canonical model.
    public static Week week(final RecurrenceRule rule) {
        checkManual(rule);
        final ModelDuration cadence = rule.getCadence();
        final TimeAnchor time = rule.getAnchor();
        if (cadence.getUnit() != DurationUnit.WEEK || cadence.getAmount() == null || time == null
                || time.getKey() == null || !TimeAnchor.MODEL_TIME_ANCHOR.equals(time.getKey().getKind())
                || time.getKey().getId() == null || time.getKey().getParent() == null
                || !sameKey(rule.getKey(), time.getKey().getParent())
                || !rule.getRuleId().equals(rule.getKey().getId())
                || !RecurrenceRule.MODEL_RECURRENCE_RULE.equals(rule.getKey().getKind())
                || !sameKey(rule.getParentDefinitionKey(), rule.getKey().getParent())
                || !QuestDefinition.MODEL_QUEST_DEFINITION.equals(rule.getParentDefinitionKey().getKind())) {
            throw new IllegalArgumentException("Expected a weekly rule with its calendar key");
        }
        final String[] parts = time.getKey().getId().split("_", 4);
        if (parts.length != 4 || !"week1".equals(parts[0]) || !parts[2].matches("[0-9]{1,3}")) {
            throw new IllegalArgumentException("Unknown weekly calendar key");
        }
        final String zone = new String(Base64.getUrlDecoder().decode(parts[3]), StandardCharsets.UTF_8);
        final Week week = new Week(cadence.getAmount(), Integer.parseInt(parts[2]), parts[1],
                minute(time, TimeAnchorKind.WEEKLY), zone);
        if (!week.calendarId().equals(time.getKey().getId())) {
            throw new IllegalArgumentException("Noncanonical weekly calendar key");
        }
        return week;
    }

    // ModelKey.equals does not check ancestry or key type.
    private static boolean sameKey(final ModelKey key, final ModelKey expected) {
        return key != null && expected != null
                && X_Model.getService().keyToString(key).equals(X_Model.getService().keyToString(expected));
    }

    /// Emit one element. Refuse to silently drop unsupported policy.
    public static String exportRule(final RecurrenceRule rule) {
        if (rule.getCadence() != null && rule.getCadence().getUnit() == DurationUnit.WEEK) {
            return week(rule).element(rule.getRuleId());
        }
        checkManual(rule);
        final TimeAnchor time = rule.getAnchor();
        if (rule.getCadence().getUnit() != DurationUnit.DAY || !Integer.valueOf(1).equals(rule.getCadence().getAmount())
                || (time != null && time.getKey() != null)) {
            throw new IllegalArgumentException("Expected one DAY or a complete weekly rule");
        }
        return "<RecurrenceRule ruleId = \"" + rule.getRuleId() + "\" cadence = <ModelDuration amount = 1 unit = \"DAY\" />"
                + (time == null ? "" : anchorText(TimeAnchorKind.DAILY, minute(time, TimeAnchorKind.DAILY))) + " />";
    }

    private static String anchorText(final TimeAnchorKind kind, final int minute) {
        return " anchor = <TimeAnchor kind = \"" + kind.name() + "\" hour = " + minute / 60
                + " minute = " + minute % 60 + " />";
    }

    // The JRE codec reopens unset boxed numeric fields as zero.
    private static boolean present(final Number value) {
        return value != null && value.longValue() != 0;
    }

    private static void checkManual(final RecurrenceRule rule) {
        checkId(rule.getRuleId());
        if (rule.getCadence() == null || !Boolean.TRUE.equals(rule.getActive())
                || !Boolean.FALSE.equals(rule.getAutoMaterialize())
                || present(rule.getActiveRangeStartMillis()) || present(rule.getActiveRangeEndMillis())) {
            throw new IllegalArgumentException("Expected an active, manual rule without a date range");
        }
    }

    private static int minute(final TimeAnchor time, final TimeAnchorKind kind) {
        if (time.getKind() != kind || time.getHour() == null || time.getHour() < 0 || time.getHour() > 23
                || time.getMinute() == null || time.getMinute() < 0 || time.getMinute() > 59
                || present(time.getDayOfWeek()) || present(time.getDayOfMonth()) || present(time.getDayOfYear())) {
            throw new IllegalArgumentException("Expected an hour and minute for this cadence");
        }
        return time.getHour() * 60 + time.getMinute();
    }

    private static void checkId(final String id) {
        if (id == null || !id.matches("[A-Za-z0-9_-]{1,128}")) {
            throw new IllegalArgumentException("Invalid RecurrenceRule ruleId");
        }
    }

    private static void checkWeek(final int weeks, final int mask, final String monday, final String zone) {
        if (weeks < 1 || mask < 1 || mask > 127) {
            throw new IllegalArgumentException("Expected positive weeks and weekdayMask from 1 to 127");
        }
        try {
            if (monday == null || !monday.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}") || monday.startsWith("0000")
                    || LocalDate.parse(monday).getDayOfWeek() != DayOfWeek.MONDAY) {
                throw new IllegalArgumentException("Expected anchorMonday to be an ISO Monday");
            }
        } catch (final DateTimeException invalid) {
            throw new IllegalArgumentException("Invalid anchorMonday", invalid);
        }
        try {
            if (zone == null || !ZoneId.of(zone).getId().equals(zone)) {
                throw new IllegalArgumentException("Expected an explicit canonical zoneId");
            }
        } catch (final DateTimeException invalid) {
            throw new IllegalArgumentException("Invalid zoneId", invalid);
        }
    }
}
