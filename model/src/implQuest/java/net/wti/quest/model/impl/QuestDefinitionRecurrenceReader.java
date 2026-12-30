package net.wti.quest.model.impl;

import net.wti.lang.parser.ast.expr.Expression;
import net.wti.lang.parser.ast.expr.JsonContainerExpr;
import net.wti.lang.parser.ast.expr.UiAttrExpr;
import net.wti.lang.parser.ast.expr.UiContainerExpr;
import net.wti.quest.api.RecurrenceRule;
import net.wti.quest.api.RecurrenceRules;
import net.wti.time.api.DurationUnit;
import net.wti.time.api.ModelDuration;
import net.wti.time.api.TimeAnchor;
import net.wti.time.api.TimeAnchorKind;
import xapi.model.X_Model;
import xapi.model.api.ModelKey;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/// Reads manual recurrence from an authored definition revision.
/// DAILY is an elapsed offset from logical-day start; WEEKLY is authored local wall time.
final class QuestDefinitionRecurrenceReader {

    private final String resourceName;

    QuestDefinitionRecurrenceReader(final String resourceName) {
        this.resourceName = resourceName;
    }

    RecurrenceRule[] read(final Expression expression, final ModelKey definitionKey) {
        if (!(expression instanceof JsonContainerExpr) || !((JsonContainerExpr) expression).isArray()) {
            throw invalid("rules must be an array of RecurrenceRule elements");
        }
        final List<RecurrenceRule> rules = new ArrayList<>();
        final Set<String> ruleIds = new HashSet<>();
        for (final Expression item : ((JsonContainerExpr) expression).getValues()) {
            if (definitionKey == null) {
                throw invalid("a definition with recurrence rules requires an id");
            }
            final Map<String, Expression> fields = fields(item, "RecurrenceRule", "ruleId", "cadence", "anchor",
                    "anchorMonday", "weekdayMask", "zoneId");
            final String id = text(fields.get("ruleId"));
            if (!id.matches("[A-Za-z0-9_-]{1,128}") || !ruleIds.add(id)) {
                throw invalid("invalid or duplicate RecurrenceRule ruleId");
            }
            final Map<String, Expression> cadence = fields(fields.get("cadence"), "ModelDuration", "amount", "unit");
            final String unit = text(cadence.get("unit"));
            if ("WEEK".equals(unit)) {
                rules.add(weekly(definitionKey, id, fields, cadence.get("amount")));
                continue;
            }
            if (!"DAY".equals(unit) || !"1".equals(text(cadence.get("amount")))) {
                throw invalid("RecurrenceRule cadence must be one DAY or a canonical WEEK");
            }
            if (fields.containsKey("anchorMonday") || fields.containsKey("weekdayMask") || fields.containsKey("zoneId")) {
                throw invalid("Weekly calendar fields require WEEK cadence");
            }
            final RecurrenceRule rule = X_Model.create(RecurrenceRule.class);
            rule.setKey(RecurrenceRule.newKey(id).setParent(definitionKey));
            rule.setRuleId(id);
            rule.setParentDefinitionKey(definitionKey);
            rule.setCadence(ModelDuration.duration(1, DurationUnit.DAY));
            if (fields.containsKey("anchor")) {
                rule.setAnchor(anchor(fields.get("anchor")));
            }
            // Imported rules are eligible for future explicit assignment, without enabling the generic planner.
            rule.setActive(true);
            rule.setAutoMaterialize(false);
            rules.add(rule);
        }
        return rules.toArray(new RecurrenceRule[0]);
    }

    private RecurrenceRule weekly(final ModelKey definition, final String id,
                                  final Map<String, Expression> rule, final Expression amount) {
        final Map<String, Expression> anchor = fields(rule.get("anchor"), "TimeAnchor", "kind", "hour", "minute");
        if (!"WEEKLY".equals(text(anchor.get("kind")))) {
            throw invalid("TimeAnchor kind must be WEEKLY for WEEK cadence");
        }
        final int hour = clockField(anchor.get("hour"), "hour", 23);
        final int minute = clockField(anchor.get("minute"), "minute", 59);
        try {
            return RecurrenceRules.weekly(definition, id, positive(amount), positive(rule.get("weekdayMask")),
                    text(rule.get("anchorMonday")), hour * 60 + minute, text(rule.get("zoneId")));
        } catch (final IllegalArgumentException invalid) {
            // Keep the stable seed filename context without including authored field values.
            throw invalid("Invalid WEEK calendar (amount, anchorMonday, weekdayMask or zoneId)");
        }
    }

    private static int positive(final Expression expression) {
        final String value = text(expression);
        if (!value.matches("[1-9][0-9]{0,9}")) {
            throw new IllegalArgumentException("Expected a positive canonical integer");
        }
        return Integer.parseInt(value);
    }

    private TimeAnchor anchor(final Expression expression) {
        final Map<String, Expression> fields = fields(expression, "TimeAnchor", "kind", "hour", "minute");
        if (!"DAILY".equals(text(fields.get("kind")))) {
            throw invalid("TimeAnchor kind must be DAILY");
        }
        final TimeAnchor anchor = X_Model.create(TimeAnchor.class);
        anchor.setKind(TimeAnchorKind.DAILY);
        anchor.setHour(clockField(fields.get("hour"), "hour", 23));
        anchor.setMinute(clockField(fields.get("minute"), "minute", 59));
        return anchor;
    }

    private int clockField(final Expression expression, final String name, final int max) {
        final String value = text(expression);
        if (value.matches("[0-9]{1,2}")) {
            final int number = Integer.parseInt(value);
            if (number <= max) {
                return number;
            }
        }
        throw invalid("TimeAnchor " + name + " must be an integer from 0 to " + max);
    }

    private Map<String, Expression> fields(
            final Expression expression, final String kind, final String... allowed
    ) {
        if (!(expression instanceof UiContainerExpr) || !kind.equals(((UiContainerExpr) expression).getName())
                || hasBody((UiContainerExpr) expression)) {
            throw invalid("expected a " + kind + " element with attributes only");
        }
        final Map<String, Expression> fields = new HashMap<>();
        final List<String> names = Arrays.asList(allowed);
        for (final UiAttrExpr attr : ((UiContainerExpr) expression).getAttributes()) {
            final String name = attr.getNameString();
            if (!names.contains(name) || fields.put(name, attr.getExpression()) != null) {
                throw invalid("unknown or duplicate " + kind + " attribute " + name);
            }
        }
        return fields;
    }

    private static boolean hasBody(final UiContainerExpr element) {
        return element.getBody() != null && !element.getBody().isEmpty();
    }

    private static String text(final Expression expression) {
        if (expression == null) {
            return "";
        }
        final String raw = expression.toSource();
        if (raw.length() >= 2 && raw.startsWith("\"") && raw.endsWith("\"")) {
            return raw.substring(1, raw.length() - 1);
        }
        return raw;
    }

    private IllegalArgumentException invalid(final String detail) {
        return new IllegalArgumentException(resourceName + ": " + detail);
    }
}
