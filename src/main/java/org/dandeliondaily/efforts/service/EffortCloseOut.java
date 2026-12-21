package org.dandeliondaily.efforts.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;
import org.openimmunizationsoftware.pt.doa.EffortDao;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.EffortFollowUp;
import org.openimmunizationsoftware.pt.model.EffortStep;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * What a close-out does to the Effort the closed action is a step of (docs/plans/Efforts and
 * Lanes.md, Phase 2). Used only by CloseOutService, so the web close-out, MCP close_out_action and
 * the /close-out session command all move an Effort along the same way.
 * <ul>
 * <li><b>A plan step, goal not met:</b> the step is done and the next to-do step becomes current;
 * the close-out's next action is that step's action.</li>
 * <li><b>A plan step, goal met:</b> the step is done, the remaining steps are dropped ("goal met")
 * and Conclude becomes current; the next action is the Conclude action.</li>
 * <li><b>Conclude:</b> any steps left are dropped, the outcome is recorded, each open follow-up is
 * settled (a new action, a new queued Effort, a capture or dropped), the Effort is concluded, and
 * the project's next queued Effort can be started (its first step's action is the next action).</li>
 * </ul>
 * Plan edits (add, split, reword, move, drop a step; add a follow-up; a note) can come with the
 * close-out and are applied first. {@link #preview} works on a copy and writes nothing;
 * {@link #apply} does the same on the saved rows, inside the close-out's transaction.
 */
public class EffortCloseOut {

    public static final String KIND_STEP = "STEP";
    public static final String KIND_CONCLUDE = "CONCLUDE";

    /** The plan edits a close-out may carry; others go through update_effort. */
    public static final List<String> OPS = Collections.unmodifiableList(Arrays.asList("add_step", "split_step",
            "reword_step", "move_step", "drop_step", "add_follow_up", "note"));
    /** How a follow-up can be settled at Conclude. */
    public static final List<String> SETTLE = Collections.unmodifiableList(Arrays.asList("ACTION", "EFFORT",
            "CAPTURE", "DROPPED"));

    public static final String DROP_GOAL_MET = "goal met";
    public static final String DROP_CONCLUDED = "concluded";

    private final EffortService effortService = new EffortService();

    /** The close-out's "effort" part. */
    public static class Request {
        /** Required when closing a plan step: is the Effort's goal ("done when") met? */
        public Boolean goalMet;
        public List<EffortService.Operation> operations = new ArrayList<EffortService.Operation>();
        /** Conclude: the outcome; blank takes the close-out's outcome note, then its completion text. */
        public String outcome;
        /** Conclude: how each open follow-up is settled. */
        public List<FollowUpChoice> followUps = new ArrayList<FollowUpChoice>();
        /** Conclude: start the project's next queued Effort. */
        public boolean startNextQueued;
    }

    public static class FollowUpChoice {
        public Integer followUpId;
        /** ACTION, EFFORT, CAPTURE or DROPPED. */
        public String disposition;
        /** ACTION / CAPTURE: the new action's description (default: the follow-up's text). */
        public String description;
        /** ACTION: its date (default: undated). */
        public LocalDate scheduledDate;
    }

    /** A follow-up that becomes a new action of the project. */
    public static class FollowUpAction {
        public final EffortFollowUp followUp;
        public final String description;
        public final LocalDate scheduledDate;
        public final String actionType;

        FollowUpAction(EffortFollowUp followUp, String description, LocalDate scheduledDate, String actionType) {
            this.followUp = followUp;
            this.description = description;
            this.scheduledDate = scheduledDate;
            this.actionType = actionType;
        }
    }

    /** What the close-out does to the Effort. */
    public static class Plan {
        public Effort effort;
        public String kind;
        public String asOf;
        public Boolean goalMet;
        public final List<String> errors = new ArrayList<String>();
        /** Plain lines saying what will change (the log lines it writes). */
        public final List<String> changes = new ArrayList<String>();
        EffortPlan steps;
        EffortStep closedStep;
        Integer closedNumber;
        String closedText;
        /** The Effort and step the close-out's next action is for; null when none. */
        Effort linkEffort;
        EffortStep linkStep;
        String linkLabel;
        String goalMetLine;
        /** The text and brief of the next action when the close-out doesn't give one. */
        public String nextDescription;
        public String nextNotes;
        public Effort nextQueued;
        public boolean startsNextQueued;
        public String outcome;
        public final List<FollowUpAction> followUpActions = new ArrayList<FollowUpAction>();
        final List<FollowUpChoice> otherSettles = new ArrayList<FollowUpChoice>();
        final List<EffortFollowUp> followUps = new ArrayList<EffortFollowUp>();

        public boolean hasNextStep() {
            return linkStep != null;
        }

        /** "step 3 of 7" style label of the step the next action is for. */
        public String getLinkLabel() {
            return linkLabel;
        }
    }

    /** The Effort the action is a step of, if any (and the user can see it), else null. */
    public Effort effortOf(Session session, WebUser webUser, int workspaceId, ActionNext action) {
        if (action == null || action.getEffortId() == null) {
            return null;
        }
        return effortService.find(session, webUser, workspaceId, action.getEffortId().intValue());
    }

    /**
     * Works out the close-out's effect on the Effort without writing anything. Null when the action
     * isn't a step of a running Effort and no effort part was given.
     */
    public Plan preview(Session session, WebUser webUser, int workspaceId, ActionNext closed, Request request,
            String outcomeFallback, Date now) {
        return build(session, webUser, workspaceId, closed, request, outcomeFallback, false, now);
    }

    /**
     * Applies it to the saved Effort inside the caller's transaction: plan edits, the step done, the
     * next step current (or goal met, or Conclude). The next action is linked afterwards with
     * {@link #linkNextAction}, and Conclude's follow-ups settled with {@link #settle}.
     */
    public Plan apply(Session session, WebUser webUser, int workspaceId, ActionNext closed, Request request,
            String outcomeFallback, Date now) {
        Plan plan = build(session, webUser, workspaceId, closed, request, outcomeFallback, true, now);
        if (plan != null && !plan.errors.isEmpty()) {
            throw new IllegalArgumentException(String.join(" ", plan.errors));
        }
        return plan;
    }

    private Plan build(Session session, WebUser webUser, int workspaceId, ActionNext closed, Request request,
            String outcomeFallback, boolean write, Date now) {
        Effort effort = effortOf(session, webUser, workspaceId, closed);
        boolean running = effort != null && (EffortService.STATUS_ACTIVE.equals(effort.getEffortStatus())
                || EffortService.STATUS_PAUSED.equals(effort.getEffortStatus()));
        EffortDao dao = new EffortDao(session);
        EffortStep savedStep = null;
        if (running && closed.getEffortStepId() != null) {
            for (EffortStep step : dao.steps(effort.getEffortId())) {
                if (step.getEffortStepId() == closed.getEffortStepId().intValue()) {
                    savedStep = step;
                }
            }
        }
        if (savedStep == null || EffortPlan.STATE_DROPPED.equals(savedStep.getStepState())
                || EffortPlan.STATE_DONE.equals(savedStep.getStepState())) {
            if (request == null) {
                return null;
            }
            Plan refused = new Plan();
            refused.effort = effort;
            refused.errors.add(effort == null ? "This action isn't a step of an Effort; leave out \"effort\"."
                    : "This action isn't an open step of a running Effort (\"" + effort.getEffortName()
                            + "\"); leave out \"effort\" and change the plan with update_effort.");
            return refused;
        }
        Request req = request == null ? new Request() : request;
        Plan plan = new Plan();
        plan.effort = effort;
        plan.asOf = EffortJson.toIso(effort.getChangedDate());
        plan.goalMet = req.goalMet;
        plan.kind = EffortPlan.KIND_CONCLUDE.equals(savedStep.getStepKind()) ? KIND_CONCLUDE : KIND_STEP;

        // 1. Plan edits that come with the close-out.
        for (EffortService.Operation operation : req.operations) {
            String op = operation.op == null ? "" : operation.op.trim();
            if (!OPS.contains(op)) {
                plan.errors.add("A close-out's plan edits are " + OPS + "; use update_effort for \"" + op + "\".");
            }
        }
        if (!plan.errors.isEmpty()) {
            return plan;
        }
        List<EffortFollowUp> followUps;
        if (write) {
            if (!req.operations.isEmpty()) {
                plan.changes.addAll(effortService.apply(session, webUser, workspaceId, effort, req.operations, now));
            }
            plan.steps = new EffortPlan(effort.getEffortId(), dao.steps(effort.getEffortId()));
            followUps = dao.followUps(effort.getEffortId());
        } else {
            plan.steps = EffortPlan.copyOf(effort.getEffortId(), dao.steps(effort.getEffortId()));
            followUps = new ArrayList<EffortFollowUp>(dao.followUps(effort.getEffortId()));
            try {
                simulate(plan, followUps, req.operations);
            } catch (IllegalArgumentException refused) {
                plan.errors.add(refused.getMessage());
                return plan;
            }
        }
        plan.followUps.addAll(followUps);
        plan.closedStep = plan.steps.find(savedStep.getEffortStepId());
        if (plan.closedStep == null || EffortPlan.STATE_DROPPED.equals(plan.closedStep.getStepState())) {
            plan.errors.add("The step this action is for is dropped by the plan edits; don't drop it here.");
            return plan;
        }
        plan.closedNumber = plan.steps.number(plan.closedStep);
        plan.closedText = plan.closedStep.getStepText();

        // 2. Move the Effort along.
        try {
            if (KIND_STEP.equals(plan.kind)) {
                advanceStep(plan, closed, now);
            } else {
                conclude(session, webUser, plan, closed, req, outcomeFallback, now);
            }
        } catch (IllegalArgumentException refused) {
            plan.errors.add(refused.getMessage());
        }
        for (EffortPlan.LogLine line : plan.steps.getLog()) {
            plan.changes.add(line.getText());
        }
        if (plan.goalMetLine != null) {
            plan.changes.add(plan.goalMetLine);
        }
        if (write && plan.errors.isEmpty()) {
            for (EffortStep step : plan.steps.getAdded()) {
                dao.save(step);
            }
            for (EffortPlan.LogLine line : plan.steps.getLog()) {
                EffortService.writeLog(dao, effort, line.getKind(), line.getText(), line.getStep() == null ? null
                        : Integer.valueOf(line.getStep().getEffortStepId()), now);
            }
            finishWrite(session, webUser, workspaceId, dao, plan, closed, now);
        }
        plan.steps.getLog().clear();
        return plan;
    }

    /** Runs the close-out's plan edits on the copy, as EffortService would. */
    private static void simulate(Plan plan, List<EffortFollowUp> followUps, List<EffortService.Operation> operations) {
        int index = 0;
        for (EffortService.Operation operation : operations) {
            index++;
            String op = operation.op.trim();
            try {
                EffortPlan steps = plan.steps;
                if ("add_step".equals(op)) {
                    steps.addStep(operation.text, operation.position);
                } else if ("split_step".equals(op)) {
                    steps.splitStep(step(steps, operation), operation.texts);
                } else if ("reword_step".equals(op)) {
                    steps.rewordStep(step(steps, operation), operation.text);
                } else if ("move_step".equals(op)) {
                    if (operation.position == null) {
                        throw new IllegalArgumentException("move_step needs a position.");
                    }
                    steps.moveStep(step(steps, operation), operation.position.intValue());
                } else if ("drop_step".equals(op)) {
                    steps.dropStep(step(steps, operation), operation.reason);
                } else if ("add_follow_up".equals(op)) {
                    EffortFollowUp followUp = new EffortFollowUp();
                    followUp.setFollowUpText(EffortPlan.requireText(operation.text));
                    followUp.setDisposition(EffortService.FOLLOW_UP_OPEN);
                    followUps.add(followUp);
                    plan.changes.add("Follow-up added: " + followUp.getFollowUpText());
                } else if ("note".equals(op)) {
                    String text = operation.text == null ? "" : operation.text.trim();
                    if (text.isEmpty()) {
                        throw new IllegalArgumentException("note needs text.");
                    }
                    plan.changes.add(text);
                }
            } catch (IllegalArgumentException refused) {
                throw new IllegalArgumentException("Plan edit " + index + " (" + op + "): " + refused.getMessage(),
                        refused);
            }
        }
    }

    private static EffortStep step(EffortPlan plan, EffortService.Operation operation) {
        if (operation.stepId == null) {
            throw new IllegalArgumentException("stepId is required.");
        }
        EffortStep step = plan.find(operation.stepId.intValue());
        if (step == null) {
            throw new IllegalArgumentException("No step " + operation.stepId + " in this Effort.");
        }
        return step;
    }

    private static void advanceStep(Plan plan, ActionNext closed, Date now) {
        EffortPlan steps = plan.steps;
        String name = plan.effort.getEffortName();
        if (plan.goalMet == null) {
            throw new IllegalArgumentException("This action is step " + plan.closedNumber + " of the Effort \"" + name
                    + "\". Ask the person whether the goal is met (done when: "
                    + (plan.effort.getDoneWhenText() == null ? "not set" : plan.effort.getDoneWhenText())
                    + ") and give effort.goalMet true or false.");
        }
        steps.markDone(plan.closedStep, Integer.valueOf(closed.getActionNextId()), now);
        EffortStep next;
        if (plan.goalMet.booleanValue()) {
            int dropped = 0;
            for (EffortStep step : new ArrayList<EffortStep>(steps.getSteps())) {
                if (EffortPlan.KIND_STEP.equals(step.getStepKind()) && (EffortPlan.STATE_TODO.equals(step.getStepState())
                        || EffortPlan.STATE_CURRENT.equals(step.getStepState()))) {
                    steps.dropStep(step, DROP_GOAL_MET);
                    dropped++;
                }
            }
            next = steps.conclude();
            plan.goalMetLine = "Goal met at step " + plan.closedNumber + (dropped == 0 ? ""
                    : "; " + dropped + (dropped == 1 ? " step" : " steps") + " left dropped");
        } else {
            next = steps.current();
            if (next == null) {
                next = steps.firstTodo();
            }
            if (next == null || EffortPlan.KIND_CONCLUDE.equals(next.getStepKind())) {
                throw new IllegalArgumentException("No steps are left before Conclude in \"" + name + "\". If the "
                        + "goal is met, give effort.goalMet true; if not, add the steps still needed "
                        + "(effort.operations add_step).");
            }
        }
        steps.setCurrent(next);
        plan.linkEffort = plan.effort;
        plan.linkStep = next;
        int count = steps.visible().size();
        Integer number = steps.number(next);
        plan.linkLabel = "step " + number + " of " + count;
        boolean concluding = EffortPlan.KIND_CONCLUDE.equals(next.getStepKind());
        plan.nextDescription = concluding ? "Conclude " + name : next.getStepText();
        plan.nextNotes = "Effort \"" + name + "\", " + plan.linkLabel + ": " + next.getStepText()
                + (concluding ? "\n\nThe goal is met: confirm \"done when\", write the outcome and settle each "
                        + "follow-up in this action's close-out." : "");
    }

    private void conclude(Session session, WebUser webUser, Plan plan, ActionNext closed, Request req,
            String outcomeFallback, Date now) {
        EffortPlan steps = plan.steps;
        if (Boolean.FALSE.equals(plan.goalMet)) {
            throw new IllegalArgumentException("This is the Conclude step: it is for when the goal is met. If it "
                    + "isn't, add the steps still needed with update_effort and close this action with a next "
                    + "action for the first of them.");
        }
        for (EffortStep step : new ArrayList<EffortStep>(steps.getSteps())) {
            if (EffortPlan.KIND_STEP.equals(step.getStepKind()) && (EffortPlan.STATE_TODO.equals(step.getStepState())
                    || EffortPlan.STATE_CURRENT.equals(step.getStepState()))) {
                steps.dropStep(step, DROP_CONCLUDED);
            }
        }
        steps.markConcluded(Integer.valueOf(closed.getActionNextId()), now);
        String outcome = EffortService.blankToNull(req.outcome);
        plan.outcome = outcome != null ? outcome : EffortService.blankToNull(outcomeFallback);
        if (plan.outcome == null) {
            throw new IllegalArgumentException("Concluding needs the outcome (effort.outcome).");
        }

        // Follow-ups: every open one is settled here.
        Map<Integer, FollowUpChoice> choices = new LinkedHashMap<Integer, FollowUpChoice>();
        for (FollowUpChoice choice : req.followUps) {
            if (choice.followUpId == null) {
                throw new IllegalArgumentException("Each effort.followUps entry needs a followUpId.");
            }
            if (choices.put(choice.followUpId, choice) != null) {
                throw new IllegalArgumentException("Follow-up " + choice.followUpId + " is settled twice.");
            }
        }
        List<String> unsettled = new ArrayList<String>();
        for (EffortFollowUp followUp : plan.followUps) {
            if (!EffortService.FOLLOW_UP_OPEN.equals(followUp.getDisposition())) {
                continue;
            }
            FollowUpChoice choice = followUp.getEffortFollowUpId() == 0 ? null
                    : choices.remove(Integer.valueOf(followUp.getEffortFollowUpId()));
            if (choice == null) {
                unsettled.add((followUp.getEffortFollowUpId() == 0 ? "(new)" : String.valueOf(followUp.getEffortFollowUpId()))
                        + " \"" + followUp.getFollowUpText() + "\"");
                continue;
            }
            String disposition = choice.disposition == null ? "" : choice.disposition.trim().toUpperCase();
            if (!SETTLE.contains(disposition)) {
                throw new IllegalArgumentException("Follow-up " + choice.followUpId + ": disposition is one of "
                        + SETTLE + ".");
            }
            choice.disposition = disposition;
            String text = EffortService.blankToNull(choice.description);
            if ("ACTION".equals(disposition)) {
                plan.followUpActions.add(new FollowUpAction(followUp, text == null ? followUp.getFollowUpText() : text,
                        choice.scheduledDate, ProjectNextActionType.WILL));
                plan.changes.add("Follow-up \"" + followUp.getFollowUpText() + "\" becomes an action");
            } else if ("CAPTURE".equals(disposition)) {
                plan.followUpActions.add(new FollowUpAction(followUp, text == null ? followUp.getFollowUpText() : text,
                        null, ProjectNextActionType.WOULD_LIKE_TO));
                plan.changes.add("Follow-up \"" + followUp.getFollowUpText() + "\" is captured (undated, would like to)");
            } else {
                plan.otherSettles.add(choice);
                plan.changes.add("Follow-up \"" + followUp.getFollowUpText() + "\" "
                        + ("EFFORT".equals(disposition) ? "becomes a new queued Effort" : "is dropped"));
            }
        }
        if (!unsettled.isEmpty()) {
            throw new IllegalArgumentException("Settle each open follow-up at Conclude (effort.followUps: followUpId "
                    + "and disposition " + SETTLE + "): " + String.join(", ", unsettled) + ".");
        }
        if (!choices.isEmpty()) {
            throw new IllegalArgumentException("No open follow-up " + choices.keySet() + " in this Effort.");
        }
        plan.changes.add("Concluded: " + plan.outcome);

        // What follows: the project's next queued Effort.
        EffortDao dao = new EffortDao(session);
        for (Effort queued : dao.queued(plan.effort.getWebUserId(), plan.effort.getProjectId())) {
            if (queued.getEffortId() != plan.effort.getEffortId()) {
                plan.nextQueued = queued;
                break;
            }
        }
        if (req.startNextQueued) {
            if (plan.nextQueued == null) {
                throw new IllegalArgumentException("This project has no queued Effort to start.");
            }
            EffortPlan nextSteps = new EffortPlan(plan.nextQueued.getEffortId(), dao.steps(plan.nextQueued.getEffortId()));
            EffortStep first = nextSteps.firstTodo();
            plan.startsNextQueued = true;
            plan.linkEffort = plan.nextQueued;
            plan.linkStep = first;
            plan.linkLabel = "step " + nextSteps.number(first) + " of " + nextSteps.visible().size();
            boolean onlyConclude = EffortPlan.KIND_CONCLUDE.equals(first.getStepKind());
            plan.nextDescription = onlyConclude ? "Conclude " + plan.nextQueued.getEffortName() : first.getStepText();
            plan.nextNotes = "Effort \"" + plan.nextQueued.getEffortName() + "\", " + plan.linkLabel + ": "
                    + first.getStepText() + (plan.nextQueued.getGoalText() == null ? ""
                            : "\n\nGoal: " + plan.nextQueued.getGoalText());
            plan.changes.add("Starts the next queued Effort \"" + plan.nextQueued.getEffortName() + "\" at "
                    + plan.linkLabel);
        }
    }

    /** The parts of apply that touch more than the plan's steps. */
    private void finishWrite(Session session, WebUser webUser, int workspaceId, EffortDao dao, Plan plan,
            ActionNext closed, Date now) {
        Effort effort = plan.effort;
        if (KIND_STEP.equals(plan.kind) && Boolean.TRUE.equals(plan.goalMet)) {
            EffortService.writeLog(dao, effort, "GOAL_MET", plan.goalMetLine + " (action " + closed.getActionNextId()
                    + ")", Integer.valueOf(plan.closedStep.getEffortStepId()), now);
        }
        if (KIND_CONCLUDE.equals(plan.kind)) {
            effort.setOutcomeText(plan.outcome);
            effort.setEffortStatus(EffortService.STATUS_CONCLUDED);
            effort.setConcludedDate(now);
            effort.setQueuePosition(null);
            EffortService.writeLog(dao, effort, "CONCLUDED", "Concluded: " + plan.outcome,
                    Integer.valueOf(plan.closedStep.getEffortStepId()), now);
            if (plan.startsNextQueued) {
                EffortService.Operation start = new EffortService.Operation();
                start.op = "set_status";
                start.status = EffortService.STATUS_ACTIVE;
                EffortService.Operation current = new EffortService.Operation();
                current.op = "set_current";
                current.stepId = Integer.valueOf(plan.linkStep.getEffortStepId());
                effortService.apply(session, webUser, workspaceId, plan.nextQueued, Arrays.asList(start, current), now);
                EffortService.writeLog(dao, plan.nextQueued, "STARTED", "Started after \"" + effort.getEffortName()
                        + "\" concluded", null, now);
            }
        }
        effort.setChangedDate(now);
    }

    /** Makes the close-out's new action the action of the step it is for. */
    public void linkNextAction(Session session, Plan plan, ActionNext action, Date now) {
        if (plan == null || plan.linkStep == null || action == null) {
            return;
        }
        action.setEffortId(Integer.valueOf(plan.linkEffort.getEffortId()));
        action.setEffortStepId(Integer.valueOf(plan.linkStep.getEffortStepId()));
        plan.linkStep.setActionNextId(Integer.valueOf(action.getActionNextId()));
        session.update(action);
        EffortService.writeLog(new EffortDao(session), plan.linkEffort, "ACTION_LINKED", "Action "
                + action.getActionNextId() + " (" + action.getNextDescription() + ") is for " + plan.linkLabel,
                Integer.valueOf(plan.linkStep.getEffortStepId()), now);
    }

    /**
     * Settles Conclude's follow-ups: those that became actions get the new action's id; an EFFORT
     * follow-up becomes a new queued Effort in the project.
     */
    public void settle(Session session, WebUser webUser, int workspaceId, Plan plan,
            Map<EffortFollowUp, Integer> createdActions, Date now) {
        if (plan == null || !KIND_CONCLUDE.equals(plan.kind)) {
            return;
        }
        EffortDao dao = new EffortDao(session);
        for (FollowUpAction made : plan.followUpActions) {
            Integer target = createdActions.get(made.followUp);
            made.followUp.setDisposition("CAPTURE".equals(dispositionOf(made)) ? "CAPTURE" : "ACTION");
            made.followUp.setTargetId(target);
            EffortService.writeLog(dao, plan.effort, "FOLLOW_UP", "Follow-up \"" + made.followUp.getFollowUpText()
                    + "\": " + made.followUp.getDisposition() + (target == null ? "" : " (" + target + ")"), null, now);
        }
        for (FollowUpChoice choice : plan.otherSettles) {
            EffortFollowUp followUp = null;
            for (EffortFollowUp each : plan.followUps) {
                if (each.getEffortFollowUpId() == choice.followUpId.intValue()) {
                    followUp = each;
                }
            }
            Integer target = null;
            if ("EFFORT".equals(choice.disposition)) {
                EffortService.CreateRequest create = new EffortService.CreateRequest();
                create.projectId = Integer.valueOf(plan.effort.getProjectId());
                String name = EffortService.blankToNull(choice.description) != null ? choice.description.trim()
                        : followUp.getFollowUpText();
                create.name = name.length() > EffortService.MAX_NAME ? name.substring(0, EffortService.MAX_NAME) : name;
                create.status = EffortService.STATUS_QUEUED;
                Effort made = effortService.create(session, webUser, workspaceId, create, now);
                target = Integer.valueOf(made.getEffortId());
            }
            followUp.setDisposition(choice.disposition);
            followUp.setTargetId(target);
            EffortService.writeLog(dao, plan.effort, "FOLLOW_UP", "Follow-up \"" + followUp.getFollowUpText() + "\": "
                    + choice.disposition + (target == null ? "" : " (Effort " + target + ")"), null, now);
        }
    }

    private static String dispositionOf(FollowUpAction made) {
        return ProjectNextActionType.WOULD_LIKE_TO.equals(made.actionType) ? "CAPTURE" : "ACTION";
    }

    /** The preview's "effort" part, for the MCP and the web view. */
    public static Map<String, Object> toMap(Plan plan) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        if (plan.effort != null) {
            map.put("effortId", Integer.valueOf(plan.effort.getEffortId()));
            map.put("name", plan.effort.getEffortName());
            map.put("asOf", plan.asOf);
            map.put("goal", plan.effort.getGoalText());
            map.put("doneWhen", plan.effort.getDoneWhenText());
        }
        map.put("kind", plan.kind);
        if (plan.closedNumber != null) {
            Map<String, Object> closed = new LinkedHashMap<String, Object>();
            closed.put("number", plan.closedNumber);
            closed.put("text", plan.closedText);
            map.put("closedStep", closed);
        }
        map.put("goalMet", plan.goalMet);
        if (plan.steps != null && plan.errors.isEmpty()) {
            map.put("stepsToGoalAfter", Integer.valueOf(plan.steps.stepsToGoal()));
        }
        if (plan.linkStep != null) {
            Map<String, Object> next = new LinkedHashMap<String, Object>();
            next.put("effortId", Integer.valueOf(plan.linkEffort.getEffortId()));
            next.put("effortName", plan.linkEffort.getEffortName());
            next.put("label", plan.linkLabel);
            next.put("text", plan.linkStep.getStepText());
            map.put("nextStep", next);
        }
        if (plan.outcome != null) {
            map.put("outcome", plan.outcome);
        }
        List<Map<String, Object>> open = new ArrayList<Map<String, Object>>();
        for (EffortFollowUp followUp : plan.followUps) {
            if (EffortService.FOLLOW_UP_OPEN.equals(followUp.getDisposition())) {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("followUpId", followUp.getEffortFollowUpId() == 0 ? null
                        : Integer.valueOf(followUp.getEffortFollowUpId()));
                item.put("text", followUp.getFollowUpText());
                open.add(item);
            }
        }
        map.put("openFollowUps", open);
        if (plan.nextQueued != null) {
            Map<String, Object> queued = new LinkedHashMap<String, Object>();
            queued.put("effortId", Integer.valueOf(plan.nextQueued.getEffortId()));
            queued.put("name", plan.nextQueued.getEffortName());
            queued.put("starts", Boolean.valueOf(plan.startsNextQueued));
            map.put("nextQueuedEffort", queued);
        }
        map.put("changes", plan.changes);
        return map;
    }
}
