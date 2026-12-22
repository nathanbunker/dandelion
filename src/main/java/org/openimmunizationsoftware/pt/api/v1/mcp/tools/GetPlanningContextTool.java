package org.openimmunizationsoftware.pt.api.v1.mcp.tools;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

import org.dandeliondaily.mcp.service.McpPlanningContextService;
import org.dandeliondaily.mcp.service.McpWebUserSupport;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpArgs;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpSchema;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpTool;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolContext;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolException;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.WebUser;

import com.fasterxml.jackson.databind.JsonNode;

public class GetPlanningContextTool implements McpTool {

    private final McpPlanningContextService service = new McpPlanningContextService();

    @Override
    public String getName() {
        return "get_planning_context";
    }

    @Override
    public String getDescription() {
        return "Reads scheduled and overdue actions across all projects in a date range (inclusive), optionally "
                + "filtered by action type (e.g. WILL_MEET for meetings only) or project. Covers 'all meetings "
                + "this week' and 'everything scheduled Thursday' as narrower calls of the same tool. Each day's "
                + "actions are sorted the way the dashboard Today column shows them: grouped by dashboardBucket "
                + "(Start of Work Day, Overdue, Committed, Will, Personal (Morning), Might, Waiting, Will Meet, "
                + "End of Work Day, Personal (Afternoon), Other), then by completionOrder within the bucket. "
                + "\"dayOrder\" lists each day's buckets with their action ids in that order. Each action has "
                + "timeSlot (WAKE, MORNING, AFTERNOON, EVENING or null): MORNING and AFTERNOON personal actions "
                + "are in the Today column; WAKE, EVENING and no-part personal actions report dashboardBucket \"Not on Dashboard\" and show on the personal day page. "
                + "\"efforts\" lists your active, paused and queued Efforts (in the projects filtered, if any), each with "
                + "goal, doneWhen, dueDate, stepsToGoal, currentStep, nextSteps and budget (budgetMinutes, minutesUsed, "
                + "budgetLeftMinutes, budgetWarning past 80%), so an Effort that is behind or has nothing scheduled "
                + "shows. An action in an Effort has effortId, effortStepId and effort (name, stepNumber of "
                + "stepCount, stepText, stepsToGoal). "
                + "An action that continues an earlier one (its thread) also has followsActionNextId and history: up to 3 "
                + "earlier steps, newest first, each with description, status, date, done (what was recorded), "
                + "outcomeNotes, notes and minutes; historyContinues is true when the thread goes back further. "
                + "Unfiltered reads also return dayLoad, one entry per day: availableMinutes, plannedMinutes "
                + "(remaining estimates of open work actions that count toward the day: Committed, Will and meetings; "
                + "overdue ones on today; personal actions and time already logged are not included) split into "
                + "meetingMinutes, focusMinutes and concurrentMinutes (attentionMode CONCURRENT: the person's check-in "
                + "time on work that runs alongside, such as agent sessions, which can overlap meetings), openMinutes "
                + "(available minus planned, negative when overbooked), mightMinutes and otherMinutes (shown, not "
                + "counted), unestimatedCount, and complete (false when the 200-action cap cut the read short). "
                + "Each action also has processStage (FIRST, SECOND, PENULTIMATE, LAST or null), set on its template: "
                + "those actions keep their place at the start or end of the day and are not reprioritized. "
                + "Plan by days: use dayLoad to fit each day to its total, choose each action's day and bucket "
                + "(Committed = must be done that day, Will, Might), and push the rest to named days. Don't "
                + "plan by time of day or around meetings: availableMinutes is a daily total, not a schedule. "
                + "When the range includes today and nothing is filtered, \"lanes\" is today's lanes from the Focused "
                + "page: lane 1 Work hygiene (work actions made from templates; doneToday of total), lanes 2-4 the "
                + "work projects picked for the day (projectId, projectName, runningEffort, queuedEfforts, and "
                + "nothingToday true when the picked project has nothing scheduled today: schedule a step there), lane "
                + "5 Other (everything else, including personal Morning and Afternoon items); picksFrom is the day "
                + "the picks were made (an earlier day when today's haven't been changed). Each lane lists its open "
                + "actionIds (agents that need the person first, then working agents) and counts (needsYou, "
                + "working, ready). Every action of the day is in exactly one lane; meetings are in none. "
                + "Read-only.";
    }

    @Override
    public Map<String, Object> getInputSchema() {
        return McpSchema.object(
                McpSchema.properties(
                        "startDate", McpSchema.string("Inclusive start date, yyyy-MM-dd."),
                        "endDate", McpSchema.string("Inclusive end date, yyyy-MM-dd. Max 62 days after startDate."),
                        "actionTypes", McpSchema.array("Optional filter on ActionNext's action type.",
                                McpSchema.stringEnum(null,
                                        ProjectNextActionType.WILL, ProjectNextActionType.WILL_CONTACT,
                                        ProjectNextActionType.WILL_MEET, ProjectNextActionType.WILL_REVIEW,
                                        ProjectNextActionType.WILL_DOCUMENT, ProjectNextActionType.WILL_FOLLOW_UP,
                                        ProjectNextActionType.MIGHT, ProjectNextActionType.WOULD_LIKE_TO,
                                        ProjectNextActionType.COMMITTED_TO, ProjectNextActionType.GOAL,
                                        ProjectNextActionType.WAITING, ProjectNextActionType.OVERDUE_TO)),
                        "projectIds", McpSchema.array("Optional filter to only these project ids.",
                                McpSchema.integer(null))),
                "startDate", "endDate");
    }

    @Override
    public Object call(JsonNode arguments, McpToolContext context) {
        LocalDate startDate = parseDate(McpArgs.requireString(arguments, "startDate"), "startDate");
        LocalDate endDate = parseDate(McpArgs.requireString(arguments, "endDate"), "endDate");
        List<String> actionTypes = McpArgs.optStringList(arguments, "actionTypes");
        List<Integer> projectIds = McpArgs.optIntList(arguments, "projectIds");
        WebUser webUser = McpWebUserSupport.requireWebUser(context.getSession(), context.getUsername());
        return service.getPlanningContext(context.getSession(), context.getWorkspaceId(), startDate, endDate,
                actionTypes, projectIds, webUser);
    }

    private LocalDate parseDate(String value, String field) {
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new McpToolException("invalid_arguments", "\"" + field + "\" must be yyyy-MM-dd.");
        }
    }
}
