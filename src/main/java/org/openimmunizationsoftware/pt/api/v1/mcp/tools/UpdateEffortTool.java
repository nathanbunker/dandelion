package org.openimmunizationsoftware.pt.api.v1.mcp.tools;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.dandeliondaily.efforts.service.EffortJson;
import org.dandeliondaily.efforts.service.EffortService;
import org.dandeliondaily.mcp.service.McpActionContextSupport;
import org.dandeliondaily.mcp.service.McpWebUserSupport;
import org.dandeliondaily.personal.service.PersonalUserSupport;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpArgs;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpSchema;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpTool;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolContext;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolException;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.WebUser;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Creates an Effort (optionally from an action's follow-on thread) or edits one with a list of
 * plan operations, applied together: if one is refused, none is.
 */
public class UpdateEffortTool implements McpTool {

    private final EffortService service = new EffortService();

    @Override
    public String getName() {
        return "update_effort";
    }

    @Override
    public String getDescription() {
        return GetEffortTool.EFFORT_INTRO + " Creates or changes an Effort. To create: give create (projectId, name, "
                + "goal, doneWhen, dueDate, budgetMinutes, referenceUrl, status ACTIVE or QUEUED, steps). The "
                + "Conclude step is added on its own. To make an Effort from an existing follow-on thread, give "
                + "create.fromActionNextId = the thread's open action: its earlier steps become DONE steps (cancelled "
                + "ones DROPPED) and that action becomes the CURRENT step; create.steps are added after it. To "
                + "change one: give effortId, its asOf (from get_effort or list_efforts) and operations, applied in "
                + "order as one change: "
                + "{op: set, name?, goal?, doneWhen?, dueDate? (\"\" clears), budgetMinutes? (0 clears), "
                + "referenceUrl?} | {op: set_status, status: ACTIVE|PAUSED|QUEUED|DROPPED} | {op: queue_position, "
                + "position} | {op: add_step, text, position?} | {op: split_step, stepId, texts: [..]} (the step keeps "
                + "its id and takes the first text; the rest follow it) | {op: reword_step, stepId, text} | {op: "
                + "move_step, stepId, position} | {op: drop_step, stepId, reason?} | {op: set_current, stepId, "
                + "actionNextId?} | {op: done_step, stepId, actionNextId?} | {op: add_follow_up, text} | {op: "
                + "settle_follow_up, followUpId, disposition: ACTION|EFFORT|CAPTURE|DROPPED|OPEN, targetId?} | {op: "
                + "link_action, actionNextId, stepId?} | {op: unlink_action, actionNextId} | {op: note, text}. "
                + "Positions are the step numbers people see (dropped steps have none); a step can never go after "
                + "Conclude. Steps are plain whole numbers: when a step turns out to be several, split it, never "
                + "number it 3a. Each step to goal must be needed to meet doneWhen; something that isn't belongs in "
                + "follow-ups. Conclude can't be moved, dropped or reworded, and an Effort is concluded through "
                + "close-out, not set_status. Every change writes a log line. An action belongs to at most one "
                + "Effort, in the Effort's own project. Budgets are the person's attention only; personal "
                + "(non-billable) Efforts have none. Returns the Effort (as get_effort) and the log lines written.";
    }

    @Override
    public Map<String, Object> getInputSchema() {
        Map<String, Object> create = McpSchema.object(McpSchema.properties(
                "projectId", McpSchema.integer("The project; optional with fromActionNextId."),
                "name", McpSchema.string("A short name for the goal, e.g. \"Funding Diversification topics\"."),
                "goal", McpSchema.string("What the Effort is for."),
                "doneWhen", McpSchema.string("A condition you can check that says the goal is met."),
                "dueDate", McpSchema.string("yyyy-MM-dd."),
                "budgetMinutes", McpSchema.integer("The person's attention it should take overall (work only)."),
                "referenceUrl", McpSchema.string("Optional link, e.g. a design note in a repo."),
                "status", McpSchema.stringEnum("ACTIVE (default) or QUEUED.", "ACTIVE", "QUEUED"),
                "steps", McpSchema.array("Plan steps, in order, before Conclude.", McpSchema.string("A step.")),
                "fromActionNextId", McpSchema.integer("Make it from this open action's follow-on thread.")),
                "name");
        Map<String, Object> operation = McpSchema.object(McpSchema.properties(
                "op", McpSchema.stringEnum("The edit.", EffortService.OPS.toArray(new String[0])),
                "stepId", McpSchema.integer("The step (its stepId, not its number)."),
                "text", McpSchema.string("add_step, reword_step, add_follow_up, settle_follow_up, note."),
                "texts", McpSchema.array("split_step: the texts the step becomes.", McpSchema.string("A step.")),
                "position", McpSchema.integer("add_step, move_step: the step number; queue_position: the place."),
                "reason", McpSchema.string("drop_step: why."),
                "actionNextId", McpSchema.integer("set_current, done_step, link_action, unlink_action."),
                "followUpId", McpSchema.integer("settle_follow_up."),
                "disposition", McpSchema.string("settle_follow_up: ACTION, EFFORT, CAPTURE, DROPPED or OPEN."),
                "targetId", McpSchema.integer("settle_follow_up: the action, Effort or capture it became."),
                "name", McpSchema.string("set."),
                "goal", McpSchema.string("set."),
                "doneWhen", McpSchema.string("set."),
                "dueDate", McpSchema.string("set: yyyy-MM-dd, or \"\" to clear."),
                "budgetMinutes", McpSchema.integer("set: minutes, 0 to clear."),
                "referenceUrl", McpSchema.string("set: \"\" to clear."),
                "status", McpSchema.string("set_status: ACTIVE, PAUSED, QUEUED or DROPPED.")), "op");
        return McpSchema.object(McpSchema.properties(
                "effortId", McpSchema.integer("The Effort to change; omit with create."),
                "asOf", McpSchema.string("The Effort's asOf from the last read; required with effortId."),
                "create", create,
                "operations", McpSchema.array("Plan edits, applied in order as one change.", operation)));
    }

    @Override
    public Object call(JsonNode arguments, McpToolContext context) {
        WebUser webUser = McpWebUserSupport.requireWebUser(context.getSession(), context.getUsername());
        LocalDate today = today(context, webUser);
        boolean creating = arguments != null && arguments.hasNonNull("create");
        Integer effortId = McpArgs.optInt(arguments, "effortId", null);
        if (creating == (effortId != null)) {
            throw new McpToolException("invalid_arguments", "Give either create or effortId (with asOf).");
        }
        List<EffortService.Operation> operations = new ArrayList<EffortService.Operation>();
        for (JsonNode node : McpArgs.optNodeList(arguments, "operations")) {
            operations.add(parseOperation(node));
        }
        java.util.Date now = McpActionContextSupport.truncatedNow();
        List<String> written = new ArrayList<String>();
        Effort effort;
        try {
            if (creating) {
                effort = service.create(context.getSession(), webUser, context.getWorkspaceId(),
                        parseCreate(arguments.get("create")), now);
                written.add("Created Effort " + effort.getEffortId());
                if (!operations.isEmpty()) {
                    written.addAll(service.apply(context.getSession(), webUser, context.getWorkspaceId(), effort,
                            operations, now));
                }
            } else {
                effort = service.find(context.getSession(), webUser, context.getWorkspaceId(), effortId.intValue());
                if (effort == null) {
                    throw new McpToolException("not_found", "Effort " + effortId + " not found.");
                }
                String asOf = McpArgs.requireString(arguments, "asOf");
                String current = McpActionContextSupport.toIso(effort.getChangedDate());
                if (!asOf.equals(current)) {
                    throw new McpToolException("stale", "Effort " + effortId + " changed since it was read (asOf "
                            + current + "). Read it again with get_effort, then retry.");
                }
                written.addAll(service.apply(context.getSession(), webUser, context.getWorkspaceId(), effort,
                        operations, now));
            }
            context.getSession().flush();
        } catch (EffortService.NotFound missing) {
            throw new McpToolException("not_found", missing.getMessage());
        } catch (IllegalArgumentException refused) {
            throw new McpToolException("invalid_arguments", refused.getMessage());
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("effort", EffortJson.detail(context.getSession(), service.read(context.getSession(), effort),
                today));
        result.put("written", written);
        return result;
    }

    static LocalDate today(McpToolContext context, WebUser webUser) {
        WebUser zoned = PersonalUserSupport.loadWebUser(context.getSession(), context.getUsername());
        return LocalDate.now((zoned == null ? webUser : zoned).getZoneId());
    }

    private EffortService.CreateRequest parseCreate(JsonNode node) {
        EffortService.CreateRequest request = new EffortService.CreateRequest();
        request.projectId = McpArgs.optInt(node, "projectId", null);
        request.name = McpArgs.optString(node, "name", null);
        request.goal = McpArgs.optString(node, "goal", null);
        request.doneWhen = McpArgs.optString(node, "doneWhen", null);
        String due = McpArgs.optString(node, "dueDate", null);
        request.dueDate = due == null || due.trim().isEmpty() ? null : parseDate(due, "create.dueDate");
        request.budgetMinutes = McpArgs.optInt(node, "budgetMinutes", null);
        request.referenceUrl = McpArgs.optString(node, "referenceUrl", null);
        request.status = McpArgs.optString(node, "status", null);
        request.steps = McpArgs.optStringList(node, "steps");
        request.fromActionNextId = McpArgs.optInt(node, "fromActionNextId", null);
        return request;
    }

    private EffortService.Operation parseOperation(JsonNode node) {
        if (node == null || !node.isObject()) {
            throw new McpToolException("invalid_arguments", "Each operation is an object with an op.");
        }
        EffortService.Operation operation = new EffortService.Operation();
        operation.op = McpArgs.requireString(node, "op");
        operation.stepId = McpArgs.optInt(node, "stepId", null);
        operation.text = McpArgs.optString(node, "text", null);
        operation.texts = node.has("texts") ? McpArgs.optStringList(node, "texts") : null;
        operation.position = McpArgs.optInt(node, "position", null);
        operation.reason = McpArgs.optString(node, "reason", null);
        operation.actionNextId = McpArgs.optInt(node, "actionNextId", null);
        operation.followUpId = McpArgs.optInt(node, "followUpId", null);
        operation.disposition = McpArgs.optString(node, "disposition", null);
        operation.targetId = McpArgs.optInt(node, "targetId", null);
        operation.name = McpArgs.optString(node, "name", null);
        operation.goal = McpArgs.optString(node, "goal", null);
        operation.doneWhen = McpArgs.optString(node, "doneWhen", null);
        if (node.has("dueDate")) {
            String due = node.get("dueDate").isNull() ? "" : node.get("dueDate").asText();
            if (due.trim().isEmpty()) {
                operation.clearDueDate = true;
            } else {
                operation.dueDate = parseDate(due, "dueDate");
            }
        }
        operation.budgetMinutes = McpArgs.optInt(node, "budgetMinutes", null);
        if (node.has("referenceUrl")) {
            operation.referenceUrl = node.get("referenceUrl").isNull() ? "" : node.get("referenceUrl").asText();
        }
        operation.status = McpArgs.optString(node, "status", null);
        return operation;
    }

    private static LocalDate parseDate(String value, String field) {
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new McpToolException("invalid_arguments", "\"" + field + "\" must be yyyy-MM-dd.");
        }
    }
}
