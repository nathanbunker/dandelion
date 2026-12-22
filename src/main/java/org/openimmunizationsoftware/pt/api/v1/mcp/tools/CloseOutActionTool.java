package org.openimmunizationsoftware.pt.api.v1.mcp.tools;

import java.util.Map;

import org.dandeliondaily.mcp.service.McpActionContextSupport;
import org.dandeliondaily.mcp.service.McpWebUserSupport;
import org.dandeliondaily.personal.service.PersonalUserSupport;
import org.dandeliondaily.shared.service.ActionDescriptionGuide;
import org.dandeliondaily.sessions.service.CloseOutJson;
import org.dandeliondaily.sessions.service.CloseOutService;
import org.dandeliondaily.sessions.service.SessionException;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpArgs;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpSchema;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpTool;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolContext;
import org.openimmunizationsoftware.pt.api.v1.mcp.McpToolException;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.WebUser;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Close out an action in one atomic step (the same service as the web close-out view): complete
 * it, create its next action(s), and rewrite, reschedule, cancel or merge the project's other open
 * actions. Preview first; apply only what the person confirmed.
 */
public class CloseOutActionTool implements McpTool {

    private final CloseOutService service = new CloseOutService();

    @Override
    public String getName() {
        return "close_out_action";
    }

    /** When to create a next action at all; also used by apply_changes' complete_action followUp. */
    public static final String NEXT_ACTION_BALANCE = "Most actions end with no next action. When the "
            + "work continues as agent steps and reviews, the next action is the one next step, never several: "
            + "a start (about 5 minutes, CONCURRENT) or a review (10-15 minutes), scheduled today (Might if "
            + "today is full); where the sequence goes after that belongs in the plan or the outcomeNote. "
            + "Otherwise create one "
            + "only, and only when the person says yes, for a key thing that would otherwise be lost: something "
            + "they must do, by a date or for someone else, that no other open action or template already covers. "
            + "A template-generated (recurring) action already gets its next occurrence from its template, so "
            + "give it none unless the work turned up a new task. Ordinary next steps go in the outcomeNote, not "
            + "into new actions. For personal (non-billable) actions, keep the close-out quick: no changes to "
            + "the project's other actions.";

    @Override
    public String getDescription() {
        return "Closes out an action: records its completion (completionDescription + outcomeNote, what reports "
                + "read), creates next actions that follow it, or noSuccessor: true (which must be chosen "
                + "explicitly), and optionally changes other open actions on the same project: "
                + "{op: rewrite, description} | {op: reschedule, scheduledDate} | {op: cancel, reason?} | "
                + "{op: merge, survivorActionNextId, survivorAsOf, combinedDescription}. Each change needs that "
                + "action's asOf. mode=preview (default) writes nothing and returns every affected row before/after, "
                + "including actions this unblocks, plus confirmRows (send them back unchanged). Each before/after shows "
                + "nextActionType and dashboardBucket (null once closed); a new action with no type shows WILL "
                + "with nextActionTypeDefaulted: true. Show it to the person; after "
                + "they confirm, call again with mode=apply and the same fields plus confirmRows. Apply is one "
                + "transaction: if any listed row changed since the preview, nothing is applied. Apply returns "
                + "the ids plus rows: each written row's after-state read back (actionNextId, role, asOf, "
                + "description, nextActionType, dashboardBucket, scheduledDate, status, estimateMinutes, "
                + "attentionMode), so no separate read is needed to confirm it. Template roots "
                + "and template-generated actions other than the one being closed are read-only here. "
                + "durationMinutes is optional and normally omitted (agents record no time). "
                + NEXT_ACTION_BALANCE + " "
                + "Writing a next action (successors[].description, a rewrite's description, a merge's "
                + "combinedDescription): " + ActionDescriptionGuide.DESCRIPTION_HINT + " Give each work "
                + "(billable) successor an estimateMinutes (default " + ActionDescriptionGuide.DEFAULT_ESTIMATE_MINUTES
                + " when omitted): the person's attention time, separate from durationMinutes. Personal "
                + "(non-billable) successors have no estimate: omit it (0). Successors take the closed action's "
                + "attentionMode unless one is given: closing a CONCURRENT action (an attended agent session) "
                + "usually means its next step is concurrent too, and then estimateMinutes is only the time the "
                + "person spends starting it (about 5), not how long the agent works; the review is its own step. "
                + "The preview returns warnings for "
                + "descriptions over " + ActionDescriptionGuide.SHORT_DESCRIPTION + " characters or starting with "
                + "the project name; fix them or show them to the person before applying. " + EFFORT_GUIDE;
    }

    /** How a close-out moves an Effort along; shared with the guidance text. */
    public static final String EFFORT_GUIDE = "Efforts: when the action is a step of an Effort (its effortId and "
            + "effortStepId), the close-out moves the Effort along, and the preview's \"effort\" says how. For a "
            + "plan step, ask the person \"Is the goal met?\" (show the Effort's doneWhen) and give "
            + "effort.goalMet: false marks the step done and makes the next step current; true drops the steps "
            + "left (goal met) and makes Conclude current. Either way the next action is for that step: the "
            + "first successor, or, with no successors, one made from the step's text for today (MIGHT when "
            + "today is full); give a short successor description when the step's text is long. "
            + "effort.operations can edit the plan first (add_step, split_step, reword_step, move_step, "
            + "drop_step, add_follow_up, note; as update_effort). Closing the Conclude step's action concludes "
            + "the Effort: effort.outcome (default: the outcomeNote), effort.followUps settles every open "
            + "follow-up ({followUpId, disposition: ACTION | EFFORT | CAPTURE | DROPPED, description?, "
            + "scheduledDate?}; ACTION and CAPTURE become actions, EFFORT a new queued Effort), and "
            + "effort.startNextQueued: true starts the project's next queued Effort (the preview names it in "
            + "nextQueuedEffort; ask first). confirmRows then also carries {effortId, asOf}.";

    @Override
    public Map<String, Object> getInputSchema() {
        Map<String, Object> successor = McpSchema.object(McpSchema.properties(
                "description", McpSchema.string(ActionDescriptionGuide.DESCRIPTION_HINT),
                "scheduledDate", McpSchema.string("yyyy-MM-dd, today or later; omit for undated."),
                "notes", McpSchema.string("The brief for whoever does it."),
                "nextActionType", McpSchema.stringEnum("Sets the dashboard bucket: MIGHT for if-there's-room "
                        + "work, COMMITTED_TO for must-do-that-day. Omit for WILL (the preview then shows "
                        + "nextActionTypeDefaulted: true).", ProjectNextActionType.ALL),
                "estimateMinutes", McpSchema.integer(ActionDescriptionGuide.ESTIMATE_HINT),
                "attentionMode", McpSchema.stringEnum("FOCUS or CONCURRENT; omit to take the closed action's "
                        + "mode.", "FOCUS", "CONCURRENT")), "description");
        Map<String, Object> change = McpSchema.object(McpSchema.properties(
                "actionNextId", McpSchema.integer("Another open action on the same project."),
                "asOf", McpSchema.string("Its asOf from the last read."),
                "op", McpSchema.stringEnum("The change.", "rewrite", "reschedule", "cancel", "merge"),
                "description", McpSchema.string("rewrite: the new text. " + ActionDescriptionGuide.DESCRIPTION_HINT),
                "scheduledDate", McpSchema.string("reschedule: yyyy-MM-dd."),
                "reason", McpSchema.string("cancel: optional reason."),
                "survivorActionNextId", McpSchema.integer("merge: the open action that absorbs this one."),
                "survivorAsOf", McpSchema.string("merge: the survivor's asOf."),
                "combinedDescription", McpSchema.string("merge: the survivor's new text. "
                        + ActionDescriptionGuide.DESCRIPTION_HINT)), "actionNextId", "asOf",
                "op");
        Map<String, Object> rowRef = McpSchema.object(McpSchema.properties(
                "actionNextId", McpSchema.integer("A row id from the preview."),
                "asOf", McpSchema.string("Its asOf from the preview.")), "actionNextId", "asOf");
        return McpSchema.object(McpSchema.properties(
                "actionNextId", McpSchema.integer("The action to close out."),
                "asOf", McpSchema.string("Its asOf from the last read."),
                "mode", McpSchema.stringEnum("preview (default) or apply.", "preview", "apply"),
                "completionDescription", McpSchema.string("What was done (the record reports read)."),
                "outcomeNote", McpSchema.string("Optional detail: what happened, decisions, where it was left."),
                "durationMinutes", McpSchema.integer("Optional; omit for agents (no time is recorded)."),
                "successors", McpSchema.array("Next actions to create, each following this one.", successor),
                "noSuccessor", McpSchema.bool("True only when the person chose no next action."),
                "changes", McpSchema.array("Changes to other open actions on the project.", change),
                "confirmRows", McpSchema.array("apply only: the confirmRows the preview returned.", rowRef),
                "effort", effortSchema()),
                "actionNextId", "asOf", "completionDescription");
    }

    private static Map<String, Object> effortSchema() {
        Map<String, Object> operation = McpSchema.object(McpSchema.properties(
                "op", McpSchema.stringEnum("The plan edit.",
                        org.dandeliondaily.efforts.service.EffortCloseOut.OPS.toArray(new String[0])),
                "stepId", McpSchema.integer("The step (its stepId)."),
                "text", McpSchema.string("add_step, reword_step, add_follow_up, note."),
                "texts", McpSchema.array("split_step: the texts the step becomes.", McpSchema.string("A step.")),
                "position", McpSchema.integer("add_step, move_step: the step number."),
                "reason", McpSchema.string("drop_step: why.")), "op");
        Map<String, Object> followUp = McpSchema.object(McpSchema.properties(
                "followUpId", McpSchema.integer("An open follow-up of the Effort."),
                "disposition", McpSchema.stringEnum("What it becomes.",
                        org.dandeliondaily.efforts.service.EffortCloseOut.SETTLE.toArray(new String[0])),
                "description", McpSchema.string("ACTION / CAPTURE: the action's text; EFFORT: its name. "
                        + "Default: the follow-up's text."),
                "scheduledDate", McpSchema.string("ACTION: yyyy-MM-dd; omit for undated.")), "followUpId",
                "disposition");
        return McpSchema.object(McpSchema.properties(
                "goalMet", McpSchema.bool("Plan step: is the Effort's goal (doneWhen) met? Ask the person."),
                "operations", McpSchema.array("Plan edits applied first.", operation),
                "outcome", McpSchema.string("Conclude: the Effort's outcome (default: outcomeNote)."),
                "followUps", McpSchema.array("Conclude: how each open follow-up is settled.", followUp),
                "startNextQueued", McpSchema.bool("Conclude: start the project's next queued Effort.")));
    }

    @Override
    public Object call(JsonNode arguments, McpToolContext context) {
        int actionNextId = McpArgs.requireInt(arguments, "actionNextId");
        String mode = McpArgs.optString(arguments, "mode", "preview");
        if (!"preview".equals(mode) && !"apply".equals(mode)) {
            throw new McpToolException("invalid_arguments", "\"mode\" must be preview or apply.");
        }
        WebUser webUser = McpWebUserSupport.requireWebUser(context.getSession(), context.getUsername());
        WebUser zoned = PersonalUserSupport.loadWebUser(context.getSession(), context.getUsername());
        if (zoned != null) {
            webUser.setTimeZone(zoned.getTimeZone());
        }
        try {
            ObjectNode body = ((ObjectNode) arguments).deepCopy();
            body.remove("mode");
            CloseOutService.Request request = CloseOutJson.parse(body, actionNextId, "apply".equals(mode), true);
            if ("preview".equals(mode)) {
                return CloseOutJson.planMap(service.preview(context.getSession(), webUser, context.getWorkspaceId(),
                        request));
            }
            return service.apply(context.getSession(), webUser, context.getWorkspaceId(), request,
                    McpActionContextSupport.truncatedNow());
        } catch (SessionException refusal) {
            throw new McpToolException(refusal.getCode(), refusal.getMessage());
        }
    }
}
