package org.openimmunizationsoftware.pt.api.v1.mcp.tools;

import java.util.Map;

import org.dandeliondaily.efforts.service.EffortJson;
import org.dandeliondaily.efforts.service.EffortService;
import org.dandeliondaily.mcp.service.McpWebUserSupport;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpArgs;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpSchema;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpTool;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolContext;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolException;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.WebUser;

import com.fasterxml.jackson.databind.JsonNode;

/** Reads one Effort whole: goal, numbers, every step, follow-ups, actions and the recent log. */
public class GetEffortTool implements McpTool {

    static final String EFFORT_INTRO = "An Effort is a goal of a handful to a few dozen steps over days or weeks, "
            + "inside one project: a goal, a checkable doneWhen, a due date, a budget of the person's attention "
            + "(minutes; none for personal Efforts) and a plan of numbered steps that changes as the work goes. "
            + "Only the current step is ever a real action. The plan ends with one fixed Conclude step. "
            + "Follow-ups are a separate list that doesn't count toward the goal.";

    private final EffortService service = new EffortService();

    @Override
    public String getName() {
        return "get_effort";
    }

    @Override
    public String getDescription() {
        return EFFORT_INTRO + " Reads one Effort: stepsToGoal, stepCount, currentStep, dueDate and daysToDue, "
                + "budgetMinutes, minutesUsed (time logged on its actions), budgetLeftMinutes and budgetWarning (past "
                + "80%), every step (stepId, number, text, state TODO/CURRENT/DONE/DROPPED, kind STEP/CONCLUDE, "
                + "actionNextId), followUps, its actions, and the latest log lines. Dropped steps have no number. "
                + "Pass asOf to update_effort. Read-only.";
    }

    @Override
    public Map<String, Object> getInputSchema() {
        return McpSchema.object(McpSchema.properties("effortId", McpSchema.integer("The Effort id.")), "effortId");
    }

    @Override
    public Object call(JsonNode arguments, McpToolContext context) {
        int effortId = McpArgs.requireInt(arguments, "effortId");
        WebUser webUser = McpWebUserSupport.requireWebUser(context.getSession(), context.getUsername());
        Effort effort = service.find(context.getSession(), webUser, context.getWorkspaceId(), effortId);
        if (effort == null) {
            throw new McpToolException("not_found", "Effort " + effortId + " not found.");
        }
        return EffortJson.detail(context.getSession(), service.read(context.getSession(), effort),
                UpdateEffortTool.today(context, webUser));
    }
}
