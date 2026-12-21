package org.openimmunizationsoftware.pt.api.v1.mcp.tools;

import java.util.Map;

import org.dandeliondaily.mcp.service.McpProjectContextService;
import org.dandeliondaily.mcp.service.McpWebUserSupport;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpArgs;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpSchema;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpTool;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolContext;
import org.openimmunizationsoftware.pt.model.WebUser;

import com.fasterxml.jackson.databind.JsonNode;

public class GetProjectContextTool implements McpTool {

    private final McpProjectContextService service = new McpProjectContextService();

    @Override
    public String getName() {
        return "get_project_context";
    }

    @Override
    public String getDescription() {
        return "Reads a project's identity, description, current focus, outcome, success criteria, tags, "
                + "recent completed work, open actions, active recurring templates, open issues, and recent "
                + "narratives. Open actions include completionOrder, priorityLevel, timeSlot (part of day for personal "
                + "actions, else null), and the dashboardBucket they fall in on their scheduled day. Accepts projects in the client workspace and the authenticated user's "
                + "active shared-workspace memberships. Cross-workspace reads omit linked-meeting snapshots and "
                + "sibling-project identities; discovery grants no additional write permission. A private project "
                + "lists linkedProjects: each link to a shared workspace (linkType DIRECT_PROJECT, PATCH_TAG or "
                + "PATCH_ALL) with the open shared projects it currently resolves to (id, name, externalSourceKey, "
                + "externalProjectId, primaryFolder) and canShareActions; use those ids as apply_changes "
                + "linkedProjectIds. A shared project lists linkedPrivateProjects: your own private projects in "
                + "this workspace that link to it. "
                + "efforts lists your active, paused and queued Efforts in the project (goal, doneWhen, dueDate, "
                + "stepsToGoal, currentStep, nextSteps, budget); queued ones in queue order. An open action in an "
                + "Effort has effortId, effortStepId and effort. Read-only.";
    }

    @Override
    public Map<String, Object> getInputSchema() {
        return McpSchema.object(
                McpSchema.properties(
                        "projectId", McpSchema.integer("The Dandelion project id.")),
                "projectId");
    }

    @Override
    public Object call(JsonNode arguments, McpToolContext context) {
        int projectId = McpArgs.requireInt(arguments, "projectId");
        WebUser webUser = McpWebUserSupport.requireWebUser(context.getSession(), context.getUsername());
        return service.getProjectContext(context.getSession(), context.getWorkspaceId(), projectId, webUser);
    }
}
