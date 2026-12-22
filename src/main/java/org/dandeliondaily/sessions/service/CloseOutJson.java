package org.dandeliondaily.sessions.service;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The JSON form of a close-out, shared by MCP close_out_action and the /close-out session
 * command, so both read and answer it the same way.
 *
 * <pre>
 * { "asOf": "...", "completionDescription": "...", "outcomeNote": "...",
 *   "successors": [ {"description": "...", "scheduledDate": "2026-11-24", "notes": "...", "nextActionType": "WILL",
 *                    "estimateMinutes": 20} ],
 *   "noSuccessor": false,
 *   "changes": [ {"actionNextId": 1, "asOf": "...", "op": "rewrite|reschedule|cancel|merge",
 *                 "description": "...", "scheduledDate": "...", "reason": "...",
 *                 "survivorActionNextId": 2, "survivorAsOf": "...", "combinedDescription": "..."} ],
 *   "effort": {"goalMet": false, "operations": [ {"op": "add_step", "text": "...", "position": 3} ],
 *              "outcome": "...", "followUps": [ {"followUpId": 4, "disposition": "ACTION|EFFORT|CAPTURE|DROPPED",
 *                                               "description": "...", "scheduledDate": "..."} ],
 *              "startNextQueued": false},
 *   "confirmRows": [ {"actionNextId": 1, "asOf": "..."}, {"effortId": 7, "asOf": "..."} ] }
 * </pre>
 */
public final class CloseOutJson {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Set<String> TOP = new HashSet<String>(Arrays.asList("actionNextId", "asOf",
            "completionDescription", "outcomeNote", "durationMinutes", "successors", "noSuccessor", "changes",
            "confirmRows", "mode", "effort"));
    private static final Set<String> EFFORT = new HashSet<String>(Arrays.asList("goalMet", "operations", "outcome",
            "followUps", "startNextQueued"));
    private static final Set<String> EFFORT_OP = new HashSet<String>(Arrays.asList("op", "stepId", "text", "texts",
            "position", "reason"));
    private static final Set<String> FOLLOW_UP = new HashSet<String>(Arrays.asList("followUpId", "disposition",
            "description", "scheduledDate"));
    private static final Set<String> SUCCESSOR = new HashSet<String>(Arrays.asList("description", "scheduledDate",
            "notes", "nextActionType", "estimateMinutes", "attentionMode"));
    private static final Set<String> CHANGE = new HashSet<String>(Arrays.asList("actionNextId", "asOf", "op",
            "description", "scheduledDate", "reason", "survivorActionNextId", "survivorAsOf",
            "combinedDescription"));

    private CloseOutJson() {
    }

    public static CloseOutService.Request parse(String body, int actionNextId, boolean apply, boolean allowDuration) {
        JsonNode node;
        try {
            node = MAPPER.readTree(body == null || body.trim().length() == 0 ? "{}" : body);
        } catch (Exception e) {
            throw SessionException.bad("The close-out must be a JSON object.");
        }
        return parse(node, actionNextId, apply, allowDuration);
    }

    public static CloseOutService.Request parse(JsonNode node, int actionNextId, boolean apply, boolean allowDuration) {
        if (node == null || !node.isObject()) {
            throw SessionException.bad("The close-out must be a JSON object.");
        }
        rejectUnknown(node, TOP, "close-out");
        if (node.hasNonNull("actionNextId") && node.get("actionNextId").asInt() != actionNextId) {
            throw SessionException.bad("This close-out is for action #" + actionNextId + ".");
        }
        CloseOutService.Request request = new CloseOutService.Request();
        request.actionNextId = actionNextId;
        request.asOf = text(node, "asOf");
        request.completionDescription = text(node, "completionDescription");
        request.outcomeNote = text(node, "outcomeNote");
        if (node.hasNonNull("durationMinutes")) {
            if (!allowDuration) {
                throw SessionException.bad("Agents don't record time; leave out \"durationMinutes\".");
            }
            request.durationMinutes = node.get("durationMinutes").asInt();
        }
        request.noSuccessor = node.hasNonNull("noSuccessor") && node.get("noSuccessor").asBoolean();
        if (node.has("successors")) {
            if (!node.get("successors").isArray()) {
                throw SessionException.bad("\"successors\" must be an array.");
            }
            for (JsonNode item : node.get("successors")) {
                rejectUnknown(item, SUCCESSOR, "successor");
                CloseOutService.SuccessorSpec spec = new CloseOutService.SuccessorSpec();
                spec.description = text(item, "description");
                spec.scheduledDate = date(item, "scheduledDate");
                spec.notes = text(item, "notes");
                spec.actionType = text(item, "nextActionType");
                if (item.hasNonNull("estimateMinutes")) {
                    if (!item.get("estimateMinutes").canConvertToInt()) {
                        throw SessionException.bad("\"estimateMinutes\" must be a whole number of minutes.");
                    }
                    spec.estimateMinutes = Integer.valueOf(item.get("estimateMinutes").asInt());
                }
                if (item.hasNonNull("attentionMode")) {
                    try {
                        spec.attentionMode = org.openimmunizationsoftware.pt.model.ActionAttentionMode.parse(item.get("attentionMode").asText());
                    } catch (IllegalArgumentException invalid) {
                        throw SessionException.bad(invalid.getMessage());
                    }
                }
                request.successors.add(spec);
            }
        }
        if (node.has("changes")) {
            if (!node.get("changes").isArray()) {
                throw SessionException.bad("\"changes\" must be an array.");
            }
            for (JsonNode item : node.get("changes")) {
                rejectUnknown(item, CHANGE, "change");
                CloseOutService.ChangeSpec spec = new CloseOutService.ChangeSpec();
                if (!item.hasNonNull("actionNextId") || item.get("actionNextId").asInt() <= 0) {
                    throw SessionException.bad("Each change needs \"actionNextId\".");
                }
                spec.actionNextId = item.get("actionNextId").asInt();
                spec.asOf = text(item, "asOf");
                spec.op = text(item, "op");
                spec.description = text(item, "description");
                spec.scheduledDate = date(item, "scheduledDate");
                spec.reason = text(item, "reason");
                spec.survivorActionNextId = item.hasNonNull("survivorActionNextId")
                        ? Integer.valueOf(item.get("survivorActionNextId").asInt()) : null;
                spec.survivorAsOf = text(item, "survivorAsOf");
                spec.combinedDescription = text(item, "combinedDescription");
                request.changes.add(spec);
            }
        }
        if (node.hasNonNull("effort")) {
            request.effort = parseEffort(node.get("effort"));
        }
        if (apply) {
            if (!node.has("confirmRows") || !node.get("confirmRows").isArray()) {
                throw SessionException.bad("Preview first, then send the rows it listed as \"confirmRows\".");
            }
            request.confirmRows = new ArrayList<CloseOutService.RowRef>();
            for (JsonNode item : node.get("confirmRows")) {
                CloseOutService.RowRef ref = new CloseOutService.RowRef(item.path("actionNextId").asInt(),
                        text(item, "asOf"));
                if (item.hasNonNull("effortId")) {
                    ref.effortId = Integer.valueOf(item.get("effortId").asInt());
                }
                request.confirmRows.add(ref);
            }
        }
        return request;
    }

    private static org.dandeliondaily.efforts.service.EffortCloseOut.Request parseEffort(JsonNode node) {
        rejectUnknown(node, EFFORT, "effort");
        org.dandeliondaily.efforts.service.EffortCloseOut.Request effort =
                new org.dandeliondaily.efforts.service.EffortCloseOut.Request();
        if (node.hasNonNull("goalMet")) {
            if (!node.get("goalMet").isBoolean()) {
                throw SessionException.bad("\"effort.goalMet\" must be true or false.");
            }
            effort.goalMet = Boolean.valueOf(node.get("goalMet").asBoolean());
        }
        effort.outcome = text(node, "outcome");
        effort.startNextQueued = node.hasNonNull("startNextQueued") && node.get("startNextQueued").asBoolean();
        if (node.has("operations")) {
            if (!node.get("operations").isArray()) {
                throw SessionException.bad("\"effort.operations\" must be an array.");
            }
            for (JsonNode item : node.get("operations")) {
                rejectUnknown(item, EFFORT_OP, "effort operation");
                org.dandeliondaily.efforts.service.EffortService.Operation op =
                        new org.dandeliondaily.efforts.service.EffortService.Operation();
                op.op = text(item, "op");
                op.stepId = item.hasNonNull("stepId") ? Integer.valueOf(item.get("stepId").asInt()) : null;
                op.text = text(item, "text");
                if (item.has("texts")) {
                    if (!item.get("texts").isArray()) {
                        throw SessionException.bad("\"texts\" must be an array.");
                    }
                    op.texts = new ArrayList<String>();
                    for (JsonNode text : item.get("texts")) {
                        op.texts.add(text.asText());
                    }
                }
                op.position = item.hasNonNull("position") ? Integer.valueOf(item.get("position").asInt()) : null;
                op.reason = text(item, "reason");
                effort.operations.add(op);
            }
        }
        if (node.has("followUps")) {
            if (!node.get("followUps").isArray()) {
                throw SessionException.bad("\"effort.followUps\" must be an array.");
            }
            for (JsonNode item : node.get("followUps")) {
                rejectUnknown(item, FOLLOW_UP, "effort follow-up");
                org.dandeliondaily.efforts.service.EffortCloseOut.FollowUpChoice choice =
                        new org.dandeliondaily.efforts.service.EffortCloseOut.FollowUpChoice();
                choice.followUpId = item.hasNonNull("followUpId") ? Integer.valueOf(item.get("followUpId").asInt())
                        : null;
                choice.disposition = text(item, "disposition");
                choice.description = text(item, "description");
                choice.scheduledDate = date(item, "scheduledDate");
                effort.followUps.add(choice);
            }
        }
        return effort;
    }

    public static Map<String, Object> planMap(CloseOutService.Plan plan) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("ok", Boolean.valueOf(plan.isOk()));
        map.put("errors", plan.errors);
        map.put("warnings", plan.warnings);
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> confirm = new ArrayList<Map<String, Object>>();
        for (CloseOutService.Row row : plan.rows) {
            rows.add(CloseOutService.rowMap(row));
            if (row.actionNextId > 0) {
                Map<String, Object> ref = new LinkedHashMap<String, Object>();
                ref.put("actionNextId", Integer.valueOf(row.actionNextId));
                ref.put("asOf", row.confirmAsOf());
                confirm.add(ref);
            }
        }
        map.put("rows", rows);
        if (plan.effort != null) {
            map.put("effort", org.dandeliondaily.efforts.service.EffortCloseOut.toMap(plan.effort));
            if (plan.isOk() && plan.effort.effort != null) {
                Map<String, Object> ref = new LinkedHashMap<String, Object>();
                ref.put("effortId", Integer.valueOf(plan.effort.effort.getEffortId()));
                ref.put("asOf", plan.effort.asOf);
                confirm.add(ref);
            }
        }
        map.put("confirmRows", confirm);
        map.put("message", plan.isOk() ? "Nothing has been changed yet. Show these rows to the person, "
                + "with any warnings (fix them first if you can); "
                + "after they confirm, apply with the same request plus \"confirmRows\"." : "Fix the errors and preview again.");
        return map;
    }

    private static void rejectUnknown(JsonNode node, Set<String> allowed, String what) {
        if (node == null || !node.isObject()) {
            throw SessionException.bad("Each " + what + " must be an object.");
        }
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            if (!allowed.contains(name)) {
                throw SessionException.bad("Unknown " + what + " field \"" + name + "\".");
            }
        }
    }

    private static String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }

    private static LocalDate date(JsonNode node, String field) {
        if (!node.hasNonNull(field)) {
            return null;
        }
        try {
            return LocalDate.parse(node.get(field).asText());
        } catch (DateTimeParseException e) {
            throw SessionException.bad("\"" + field + "\" must be yyyy-MM-dd.");
        }
    }
}
