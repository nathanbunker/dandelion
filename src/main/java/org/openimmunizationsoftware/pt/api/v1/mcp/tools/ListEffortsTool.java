package org.openimmunizationsoftware.pt.api.v1.mcp.tools;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.dandeliondaily.efforts.service.EffortJson;
import org.dandeliondaily.efforts.service.EffortService;
import org.dandeliondaily.mcp.service.McpWebUserSupport;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpArgs;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpSchema;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpTool;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolContext;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolException;
import org.openimmunizationsoftware.pt.model.WebUser;

import com.fasterxml.jackson.databind.JsonNode;

/** Lists the caller's Efforts, by project and status. */
public class ListEffortsTool implements McpTool {

    private final EffortService service = new EffortService();

    @Override
    public String getName() {
        return "list_efforts";
    }

    @Override
    public String getDescription() {
        return GetEffortTool.EFFORT_INTRO + " Lists your Efforts in this workspace, active first, then paused, "
                + "queued (in each project's queue order), concluded and dropped. Each has its goal, doneWhen, "
                + "stepsToGoal, currentStep, the next few steps, due date and budget. Filter by projectIds and "
                + "statuses (default ACTIVE, PAUSED, QUEUED). Use get_effort for the whole plan. Read-only.";
    }

    @Override
    public Map<String, Object> getInputSchema() {
        Map<String, Object> idItems = McpSchema.integer("A project id.");
        Map<String, Object> statusItems = McpSchema.stringEnum("A status.", "QUEUED", "ACTIVE", "PAUSED",
                "CONCLUDED", "DROPPED");
        return McpSchema.object(McpSchema.properties(
                "projectIds", McpSchema.array("Only these projects.", idItems),
                "statuses", McpSchema.array("Only these statuses (default ACTIVE, PAUSED, QUEUED).", statusItems)));
    }

    @Override
    public Object call(JsonNode arguments, McpToolContext context) {
        List<Integer> projectIds = McpArgs.optIntList(arguments, "projectIds");
        List<String> statuses = new ArrayList<String>();
        for (String status : McpArgs.optStringList(arguments, "statuses")) {
            String value = status.trim().toUpperCase();
            if (!EffortService.STATUSES.contains(value)) {
                throw new McpToolException("invalid_arguments", "Unknown status \"" + status + "\".");
            }
            statuses.add(value);
        }
        if (statuses.isEmpty()) {
            statuses.addAll(EffortService.OPEN_STATUSES);
        }
        WebUser webUser = McpWebUserSupport.requireWebUser(context.getSession(), context.getUsername());
        List<Map<String, Object>> efforts = new ArrayList<Map<String, Object>>();
        for (EffortService.View view : service.list(context.getSession(), webUser, context.getWorkspaceId(),
                projectIds, statuses)) {
            efforts.add(EffortJson.summary(view, UpdateEffortTool.today(context, webUser)));
        }
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("efforts", efforts);
        return result;
    }
}
