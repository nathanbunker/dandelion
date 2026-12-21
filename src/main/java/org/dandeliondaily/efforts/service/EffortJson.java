package org.dandeliondaily.efforts.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.EffortFollowUp;
import org.openimmunizationsoftware.pt.model.EffortLog;
import org.openimmunizationsoftware.pt.model.EffortStep;

/**
 * Efforts as JSON maps, the same shape everywhere (MCP get_effort / list_efforts / update_effort,
 * the context reads, actions and the dsession brief).
 */
public final class EffortJson {

    /** Upcoming steps a summary lists. */
    public static final int SUMMARY_NEXT_STEPS = 3;
    /** Upcoming steps the dsession brief lists. */
    public static final int BRIEF_NEXT_STEPS = 5;
    public static final int LOG_LINES = 30;

    private static final EffortService SERVICE = new EffortService();

    private EffortJson() {
    }

    /** The short form: identity, goal, numbers, current step and the next few. */
    public static Map<String, Object> summary(EffortService.View view, LocalDate today) {
        Effort effort = view.getEffort();
        EffortPlan plan = view.getPlan();
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("effortId", Integer.valueOf(effort.getEffortId()));
        map.put("name", effort.getEffortName());
        map.put("projectId", Integer.valueOf(effort.getProjectId()));
        map.put("projectName", view.getProject() == null ? null : view.getProject().getProjectName());
        map.put("status", effort.getEffortStatus());
        if (effort.getQueuePosition() != null) {
            map.put("queuePosition", effort.getQueuePosition());
        }
        map.put("asOf", toIso(effort.getChangedDate()));
        map.put("goal", effort.getGoalText());
        map.put("doneWhen", effort.getDoneWhenText());
        putDue(map, effort, today);
        map.put("stepsToGoal", Integer.valueOf(plan.stepsToGoal()));
        map.put("stepCount", Integer.valueOf(plan.visible().size()));
        EffortStep current = plan.current();
        map.put("currentStep", current == null ? null : stepMap(plan, current, false));
        map.put("nextSteps", stepTexts(plan, plan.upcoming(SUMMARY_NEXT_STEPS)));
        putBudget(map, view);
        map.put("openFollowUps", Integer.valueOf(view.getOpenFollowUps()));
        return map;
    }

    /** Everything: the summary plus every step, the follow-ups, the actions and the recent log. */
    public static Map<String, Object> detail(Session session, EffortService.View view, LocalDate today) {
        Effort effort = view.getEffort();
        EffortPlan plan = view.getPlan();
        Map<String, Object> map = summary(view, today);
        map.remove("nextSteps");
        map.put("referenceUrl", effort.getReferenceUrl());
        map.put("outcome", effort.getOutcomeText());
        map.put("createdAt", toIso(effort.getCreatedDate()));
        map.put("concludedAt", toIso(effort.getConcludedDate()));
        List<Map<String, Object>> steps = new ArrayList<Map<String, Object>>();
        for (EffortStep step : plan.getSteps()) {
            steps.add(stepMap(plan, step, true));
        }
        map.put("steps", steps);
        List<Map<String, Object>> followUps = new ArrayList<Map<String, Object>>();
        for (EffortFollowUp followUp : view.getFollowUps()) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("followUpId", Integer.valueOf(followUp.getEffortFollowUpId()));
            item.put("text", followUp.getFollowUpText());
            item.put("disposition", followUp.getDisposition());
            item.put("targetId", followUp.getTargetId());
            followUps.add(item);
        }
        map.put("followUps", followUps);
        List<Map<String, Object>> actions = new ArrayList<Map<String, Object>>();
        for (ActionNext action : new org.openimmunizationsoftware.pt.doa.EffortDao(session)
                .actions(effort.getEffortId())) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("actionNextId", Integer.valueOf(action.getActionNextId()));
            item.put("description", action.getNextDescription());
            item.put("status", action.getNextActionStatusString());
            item.put("effortStepId", action.getEffortStepId());
            actions.add(item);
        }
        map.put("actions", actions);
        List<Map<String, Object>> log = new ArrayList<Map<String, Object>>();
        for (EffortLog line : SERVICE.log(session, effort, LOG_LINES)) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("date", toIso(line.getEntryDate()));
            item.put("kind", line.getLogKind());
            item.put("text", line.getLogText());
            log.add(item);
        }
        map.put("log", log);
        return map;
    }

    /**
     * What an agent starting a step needs (dsession brief): the goal and "done when", which step
     * this action is, the current step, the next steps and the budget.
     */
    public static Map<String, Object> brief(EffortService.View view, ActionNext action, LocalDate today) {
        Map<String, Object> map = summary(view, today);
        EffortPlan plan = view.getPlan();
        map.put("nextSteps", stepTexts(plan, plan.upcoming(BRIEF_NEXT_STEPS)));
        EffortStep mine = action.getEffortStepId() == null ? null : plan.find(action.getEffortStepId().intValue());
        map.put("thisActionStep", mine == null ? null : stepMap(plan, mine, false));
        map.put("referenceUrl", view.getEffort().getReferenceUrl());
        map.put("howToEdit", "Read the whole plan with the MCP get_effort; change it with update_effort "
                + "(asOf from this brief). Steps keep plain numbers; split, add, reword, move or drop them as the "
                + "work changes, and keep Conclude last.");
        map.put("howToClose", mine != null && EffortPlan.KIND_CONCLUDE.equals(mine.getStepKind())
                ? "This is the Conclude step: closing it out concludes the Effort. Confirm doneWhen is met, "
                        + "give effort.outcome, settle each open follow-up (effort.followUps) and ask whether to "
                        + "start the project's next queued Effort (effort.startNextQueued)."
                : "At close-out, ask the person \"Is the goal met?\" and give effort.goalMet. Not met: this step "
                        + "is done and the next one becomes current, with its action today. Met: the steps left "
                        + "are dropped and Conclude comes next.");
        return map;
    }

    /** The few fields an action carries about its Effort. */
    public static Map<String, Object> forAction(Session session, ActionNext action) {
        Effort effort = SERVICE.forAction(session, action);
        if (effort == null) {
            return null;
        }
        EffortPlan plan = new EffortPlan(effort.getEffortId(),
                new org.openimmunizationsoftware.pt.doa.EffortDao(session).steps(effort.getEffortId()));
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("effortId", Integer.valueOf(effort.getEffortId()));
        map.put("name", effort.getEffortName());
        map.put("status", effort.getEffortStatus());
        map.put("stepsToGoal", Integer.valueOf(plan.stepsToGoal()));
        EffortStep step = action.getEffortStepId() == null ? null : plan.find(action.getEffortStepId().intValue());
        if (step != null) {
            map.put("stepId", Integer.valueOf(step.getEffortStepId()));
            map.put("stepNumber", plan.number(step));
            map.put("stepCount", Integer.valueOf(plan.visible().size()));
            map.put("stepText", step.getStepText());
            map.put("stepState", step.getStepState());
        }
        return map;
    }

    // ---- parts ----

    private static Map<String, Object> stepMap(EffortPlan plan, EffortStep step, boolean full) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("stepId", Integer.valueOf(step.getEffortStepId()));
        map.put("number", plan.number(step));
        map.put("text", step.getStepText());
        map.put("state", step.getStepState());
        if (full || step.getActionNextId() != null) {
            map.put("actionNextId", step.getActionNextId());
        }
        if (full) {
            map.put("kind", step.getStepKind());
            map.put("doneAt", toIso(step.getDoneDate()));
            if (step.getDropReason() != null) {
                map.put("dropReason", step.getDropReason());
            }
        }
        return map;
    }

    private static List<String> stepTexts(EffortPlan plan, List<EffortStep> steps) {
        List<String> list = new ArrayList<String>();
        for (EffortStep step : steps) {
            list.add(plan.number(step) + ". " + step.getStepText());
        }
        return list;
    }

    private static void putDue(Map<String, Object> map, Effort effort, LocalDate today) {
        LocalDate due = toLocalDate(effort.getDueDate());
        map.put("dueDate", due == null ? null : due.toString());
        if (due != null && today != null) {
            map.put("daysToDue", Long.valueOf(ChronoUnit.DAYS.between(today, due)));
        }
    }

    private static void putBudget(Map<String, Object> map, EffortService.View view) {
        map.put("budgetMinutes", view.getEffort().getBudgetMinutes());
        map.put("minutesUsed", Integer.valueOf(view.getMinutesUsed()));
        map.put("budgetLeftMinutes", view.getBudgetLeft());
        map.put("budgetWarning", Boolean.valueOf(view.isBudgetWarning()));
        map.put("budgetText", budgetText(view));
    }

    /** "3h 10m of 6h" (or "3h 10m used" with no budget). */
    public static String budgetText(EffortService.View view) {
        String used = EffortService.minutesText(Integer.valueOf(view.getMinutesUsed()));
        Integer budget = view.getEffort().getBudgetMinutes();
        return budget == null ? used + " used" : used + " of " + EffortService.minutesText(budget);
    }

    public static LocalDate toLocalDate(Date date) {
        if (date == null) {
            return null;
        }
        if (date instanceof java.sql.Date) {
            return ((java.sql.Date) date).toLocalDate();
        }
        return new java.sql.Date(date.getTime()).toLocalDate();
    }

    /** The Effort's asOf: what a writer sends back to show it saw the Effort as it is now. */
    public static String asOf(Effort effort) {
        return toIso(effort.getChangedDate());
    }

    static String toIso(Date date) {
        return date == null ? null : Instant.ofEpochMilli(date.getTime()).toString();
    }
}
