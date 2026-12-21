package org.dandeliondaily.efforts.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.dandeliondaily.personal.service.PersonalProjectService;
import org.dandeliondaily.shared.service.ActionBlockerService;
import org.dandeliondaily.shared.service.ActionThreadService;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.doa.EffortDao;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.EffortFollowUp;
import org.openimmunizationsoftware.pt.model.EffortLog;
import org.openimmunizationsoftware.pt.model.EffortStep;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * Efforts: a goal of a handful to a few dozen steps inside one project, with a "done when", a due
 * date, a budget of the person's attention and a plan that changes as the work goes (see
 * docs/plans/Efforts and Lanes.md). The MCP, dsession and (later) the Focused Action page all go
 * through here, so the rules are kept in one place:
 * <ul>
 * <li>creating an Effort adds its Conclude step, which stays last and can't be removed;</li>
 * <li>step positions stay 1..N, and every plan edit writes a log line ({@link EffortPlan});</li>
 * <li>an action belongs to at most one Effort, and only to one in its own project;</li>
 * <li>a personal (non-billable) Effort has no budget;</li>
 * <li>Efforts are private to their owner, in one workspace.</li>
 * </ul>
 * Errors are {@link IllegalArgumentException}s with a message meant for the person or agent.
 */
public class EffortService {

    public static final String STATUS_QUEUED = "QUEUED";
    public static final String STATUS_ACTIVE = "ACTIVE";
    public static final String STATUS_PAUSED = "PAUSED";
    public static final String STATUS_CONCLUDED = "CONCLUDED";
    public static final String STATUS_DROPPED = "DROPPED";
    public static final List<String> STATUSES = Collections.unmodifiableList(Arrays.asList(STATUS_QUEUED,
            STATUS_ACTIVE, STATUS_PAUSED, STATUS_CONCLUDED, STATUS_DROPPED));
    /** Running or waiting to run: what planning reads show. */
    public static final List<String> OPEN_STATUSES = Collections.unmodifiableList(Arrays.asList(STATUS_ACTIVE,
            STATUS_PAUSED, STATUS_QUEUED));

    public static final String FOLLOW_UP_OPEN = "OPEN";
    public static final List<String> FOLLOW_UP_DISPOSITIONS = Collections.unmodifiableList(Arrays.asList(
            FOLLOW_UP_OPEN, "ACTION", "EFFORT", "CAPTURE", "DROPPED"));

    public static final int MAX_NAME = 250;
    public static final int MAX_URL = 1200;
    public static final int MAX_LOG_TEXT = 4000;
    /** Budget used past this share shows as a warning (amber). Nothing is blocked. */
    public static final double BUDGET_WARNING_SHARE = 0.8;

    private final ActionThreadService threadService = new ActionThreadService();

    // ---- requests ----

    /** What a new Effort starts with. Text fields are trimmed; blank means none. */
    public static class CreateRequest {
        public Integer projectId;
        public String name;
        public String goal;
        public String doneWhen;
        public LocalDate dueDate;
        public Integer budgetMinutes;
        public String referenceUrl;
        /** ACTIVE (default) or QUEUED. */
        public String status;
        /** Plan steps to add before Conclude (after a converted thread's steps). */
        public List<String> steps = new ArrayList<String>();
        /** Make it from this action's follow-on thread: earlier steps DONE, this one CURRENT. */
        public Integer fromActionNextId;
    }

    /**
     * One plan edit. {@code op} names it; each op reads only the fields it needs:
     * <ul>
     * <li>set: name, goal, doneWhen, dueDate (clearDueDate), budgetMinutes (0 clears), referenceUrl
     * (blank clears)</li>
     * <li>set_status: status (ACTIVE, PAUSED, QUEUED, DROPPED)</li>
     * <li>queue_position: position among the project's queued Efforts</li>
     * <li>add_step: text, position (optional)</li>
     * <li>split_step: stepId, texts</li>
     * <li>reword_step: stepId, text</li>
     * <li>move_step: stepId, position</li>
     * <li>drop_step: stepId, reason (optional)</li>
     * <li>set_current: stepId, actionNextId (optional; links that action to the step)</li>
     * <li>done_step: stepId, actionNextId (optional)</li>
     * <li>add_follow_up: text</li>
     * <li>settle_follow_up: followUpId, disposition, targetId (optional)</li>
     * <li>link_action: actionNextId, stepId (optional)</li>
     * <li>unlink_action: actionNextId</li>
     * <li>note: text (a free log line)</li>
     * </ul>
     */
    public static class Operation {
        public String op;
        public Integer stepId;
        public String text;
        public List<String> texts;
        public Integer position;
        public String reason;
        public Integer actionNextId;
        public Integer followUpId;
        public String disposition;
        public Integer targetId;
        public String name;
        public String goal;
        public String doneWhen;
        public LocalDate dueDate;
        public boolean clearDueDate;
        public Integer budgetMinutes;
        public String referenceUrl;
        public String status;
    }

    public static final List<String> OPS = Collections.unmodifiableList(Arrays.asList("set", "set_status",
            "queue_position", "add_step", "split_step", "reword_step", "move_step", "drop_step", "set_current",
            "done_step", "add_follow_up", "settle_follow_up", "link_action", "unlink_action", "note"));

    // ---- the read view ----

    /** An Effort with its plan and the numbers worked out from it. */
    public static class View {
        private final Effort effort;
        private final Project project;
        private final EffortPlan plan;
        private final List<EffortFollowUp> followUps;
        private final int minutesUsed;

        View(Effort effort, Project project, EffortPlan plan, List<EffortFollowUp> followUps, int minutesUsed) {
            this.effort = effort;
            this.project = project;
            this.plan = plan;
            this.followUps = followUps;
            this.minutesUsed = minutesUsed;
        }

        public Effort getEffort() {
            return effort;
        }

        public Project getProject() {
            return project;
        }

        public EffortPlan getPlan() {
            return plan;
        }

        public List<EffortFollowUp> getFollowUps() {
            return followUps;
        }

        public int getMinutesUsed() {
            return minutesUsed;
        }

        public Integer getBudgetLeft() {
            Integer budget = effort.getBudgetMinutes();
            return budget == null ? null : Integer.valueOf(budget.intValue() - minutesUsed);
        }

        /** Past 80% of the budget (amber). Never blocks anything. */
        public boolean isBudgetWarning() {
            Integer budget = effort.getBudgetMinutes();
            return budget != null && budget.intValue() > 0 && minutesUsed > budget.intValue() * BUDGET_WARNING_SHARE;
        }

        public int getOpenFollowUps() {
            int count = 0;
            for (EffortFollowUp followUp : followUps) {
                if (FOLLOW_UP_OPEN.equals(followUp.getDisposition())) {
                    count++;
                }
            }
            return count;
        }
    }

    // ---- reads ----

    /** The Effort if the user owns it in this workspace, else null. */
    public Effort find(Session session, WebUser webUser, int workspaceId, int effortId) {
        Effort effort = new EffortDao(session).getById(effortId);
        if (effort == null || effort.getWebUserId() != webUser.getWebUserId()
                || effort.getWorkspaceId() != workspaceId) {
            return null;
        }
        return effort;
    }

    public Effort require(Session session, WebUser webUser, int workspaceId, int effortId) {
        Effort effort = find(session, webUser, workspaceId, effortId);
        if (effort == null) {
            throw new NotFound("Effort " + effortId + " not found.");
        }
        return effort;
    }

    public View read(Session session, Effort effort) {
        EffortDao dao = new EffortDao(session);
        Project project = (Project) session.get(Project.class, Integer.valueOf(effort.getProjectId()));
        EffortPlan plan = new EffortPlan(effort.getEffortId(), dao.steps(effort.getEffortId()));
        return new View(effort, project, plan, dao.followUps(effort.getEffortId()),
                dao.minutesUsed(effort.getEffortId()));
    }

    public List<View> list(Session session, WebUser webUser, int workspaceId, List<Integer> projectIds,
            List<String> statuses) {
        List<View> views = new ArrayList<View>();
        for (Effort effort : new EffortDao(session).list(webUser.getWebUserId(), workspaceId, projectIds, statuses)) {
            views.add(read(session, effort));
        }
        return views;
    }

    /** The Effort an action belongs to, if the action's owner can see it; else null. */
    public Effort forAction(Session session, ActionNext action) {
        if (action == null || action.getEffortId() == null) {
            return null;
        }
        return new EffortDao(session).getById(action.getEffortId().intValue());
    }

    public List<EffortLog> log(Session session, Effort effort, int limit) {
        return new EffortDao(session).log(effort.getEffortId(), limit);
    }

    // ---- create ----

    public Effort create(Session session, WebUser webUser, int workspaceId, CreateRequest request, Date now) {
        EffortDao dao = new EffortDao(session);
        ActionNext from = null;
        Integer projectId = request.projectId;
        if (request.fromActionNextId != null) {
            from = (ActionNext) session.get(ActionNext.class, request.fromActionNextId);
            if (from == null || from.getWorkspaceId() == null || from.getWorkspaceId().intValue() != workspaceId) {
                throw new NotFound("Action " + request.fromActionNextId + " not found.");
            }
            if (!ActionBlockerService.isOpen(from)) {
                throw new IllegalArgumentException("Make an Effort from the thread's open action (its current step); "
                        + "action " + from.getActionNextId() + " is closed.");
            }
            if (from.isTemplate() || from.getTemplateActionNextId() != null) {
                throw new IllegalArgumentException("A recurring (template) action can't start an Effort.");
            }
            if (projectId != null && projectId.intValue() != from.getProjectId()) {
                throw new IllegalArgumentException("projectId must be the action's project ("
                        + from.getProjectId() + "), or left out.");
            }
            projectId = Integer.valueOf(from.getProjectId());
        }
        if (projectId == null) {
            throw new IllegalArgumentException("An Effort needs a projectId (or fromActionNextId).");
        }
        Project project = requireProject(session, workspaceId, projectId.intValue());
        String status = request.status == null ? STATUS_ACTIVE : request.status.trim().toUpperCase();
        if (!STATUS_ACTIVE.equals(status) && !STATUS_QUEUED.equals(status)) {
            throw new IllegalArgumentException("A new Effort is ACTIVE or QUEUED.");
        }
        if (from != null && !STATUS_ACTIVE.equals(status)) {
            throw new IllegalArgumentException("An Effort made from a thread is ACTIVE: its step is already open.");
        }

        Effort effort = new Effort();
        effort.setWorkspaceId(workspaceId);
        effort.setWebUserId(webUser.getWebUserId());
        effort.setProjectId(project.getProjectId());
        effort.setEffortName(requireName(request.name));
        effort.setGoalText(blankToNull(request.goal));
        effort.setDoneWhenText(blankToNull(request.doneWhen));
        effort.setDueDate(request.dueDate == null ? null : java.sql.Date.valueOf(request.dueDate));
        effort.setBudgetMinutes(checkBudget(session, project, request.budgetMinutes));
        effort.setReferenceUrl(checkUrl(request.referenceUrl));
        effort.setEffortStatus(status);
        if (STATUS_QUEUED.equals(status)) {
            effort.setQueuePosition(Integer.valueOf(dao.queued(webUser.getWebUserId(), project.getProjectId()).size() + 1));
        }
        effort.setCreatedDate(now);
        effort.setChangedDate(now);
        dao.save(effort);

        EffortPlan plan = EffortPlan.empty(effort.getEffortId());
        List<String> lines = new ArrayList<String>();
        lines.add("Created Effort \"" + effort.getEffortName() + "\"" + (STATUS_QUEUED.equals(status)
                ? " (queued)" : ""));
        List<ActionNext> linked = new ArrayList<ActionNext>();
        if (from != null) {
            convertThread(session, from, plan, linked, lines);
        }
        for (String text : request.steps) {
            plan.addStep(text, null);
        }
        plan.getLog().clear(); // the creation line covers the starting plan
        for (EffortStep step : plan.getAdded()) {
            dao.save(step);
        }
        for (ActionNext action : linked) {
            action.setEffortId(Integer.valueOf(effort.getEffortId()));
            EffortStep step = stepForAction(plan, action.getActionNextId());
            action.setEffortStepId(step == null ? null : Integer.valueOf(step.getEffortStepId()));
        }
        lines.add("Plan: " + plan.stepsToGoal() + (plan.stepsToGoal() == 1 ? " step" : " steps")
                + " to goal, then Conclude");
        writeLog(dao, effort, "CREATED", String.join(". ", lines) + ".", null, now);
        return effort;
    }

    /**
     * The thread behind {@code from}, oldest first: closed steps become DONE (cancelled ones
     * DROPPED), and {@code from} becomes the CURRENT step. Only actions in the Effort's project are
     * linked to it; none may already belong to another Effort.
     */
    private void convertThread(Session session, ActionNext from, EffortPlan plan, List<ActionNext> linked,
            List<String> lines) {
        if (from.getEffortId() != null) {
            throw new IllegalArgumentException("Action " + from.getActionNextId() + " already belongs to Effort "
                    + from.getEffortId() + ".");
        }
        ActionThreadService.Thread thread = threadService.history(session, from, ActionThreadService.MAX_LIMIT,
                false, null);
        List<ActionThreadService.Step> earlier = new ArrayList<ActionThreadService.Step>(thread.getSteps());
        Collections.reverse(earlier);
        int done = 0;
        for (ActionThreadService.Step step : earlier) {
            ActionNext action = (ActionNext) session.get(ActionNext.class, Integer.valueOf(step.getActionNextId()));
            if (action == null) {
                continue;
            }
            if (action.getEffortId() != null) {
                throw new IllegalArgumentException("Action " + action.getActionNextId() + " in this thread already "
                        + "belongs to Effort " + action.getEffortId() + ".");
            }
            Integer actionId = Integer.valueOf(action.getActionNextId());
            if ("X".equals(action.getNextActionStatusString())) {
                plan.addDroppedStep(action.getNextDescription(), actionId, "cancelled");
            } else if (ActionBlockerService.isOpen(action)) {
                EffortStep open = plan.addStep(action.getNextDescription(), null);
                open.setActionNextId(actionId);
            } else {
                plan.addDoneStep(action.getNextDescription(), actionId, step.getDate());
                done++;
            }
            if (action.getProjectId() == from.getProjectId()) {
                linked.add(action);
            }
        }
        EffortStep current = plan.addStep(from.getNextDescription(), null);
        current.setActionNextId(Integer.valueOf(from.getActionNextId()));
        plan.setCurrent(current);
        linked.add(from);
        lines.add("Made from the thread ending at action " + from.getActionNextId() + ": " + done
                + " earlier steps done" + (thread.isMore() ? " (older steps not included)" : ""));
    }

    // ---- edit ----

    /**
     * Applies plan edits in order, as one change: if any is refused, the caller rolls back. Returns
     * the log lines written.
     */
    public List<String> apply(Session session, WebUser webUser, int workspaceId, Effort effort,
            List<Operation> operations, Date now) {
        if (operations == null || operations.isEmpty()) {
            throw new IllegalArgumentException("No operations given.");
        }
        EffortDao dao = new EffortDao(session);
        Project project = requireProject(session, workspaceId, effort.getProjectId());
        EffortPlan plan = new EffortPlan(effort.getEffortId(), dao.steps(effort.getEffortId()));
        List<EffortFollowUp> followUps = dao.followUps(effort.getEffortId());
        List<String> written = new ArrayList<String>();
        int index = 0;
        for (Operation operation : operations) {
            index++;
            try {
                applyOne(session, dao, project, effort, plan, followUps, operation, written, now);
            } catch (IllegalArgumentException refused) {
                throw new IllegalArgumentException("Operation " + index + " (" + operation.op + "): "
                        + refused.getMessage(), refused);
            }
            // Save new steps and the plan's log lines after each op, so the log keeps the ops' order.
            for (EffortStep step : plan.getAdded()) {
                dao.save(step);
            }
            plan.getAdded().clear();
            for (EffortPlan.LogLine line : plan.getLog()) {
                writeLog(dao, effort, line.getKind(), line.getText(), line.getStep() == null ? null
                        : Integer.valueOf(line.getStep().getEffortStepId()), now);
                written.add(line.getText());
            }
            plan.getLog().clear();
        }
        effort.setChangedDate(now);
        return written;
    }

    private void applyOne(Session session, EffortDao dao, Project project, Effort effort, EffortPlan plan,
            List<EffortFollowUp> followUps, Operation operation, List<String> written, Date now) {
        String op = operation.op == null ? "" : operation.op.trim();
        if (!"set_status".equals(op) && !"note".equals(op) && isClosed(effort)) {
            throw new IllegalArgumentException("The Effort is " + effort.getEffortStatus()
                    + "; only set_status and note apply.");
        }
        if ("set".equals(op)) {
            set(session, dao, project, effort, operation, written, now);
        } else if ("set_status".equals(op)) {
            setStatus(dao, effort, operation.status, written, now);
        } else if ("queue_position".equals(op)) {
            queuePosition(dao, effort, operation.position, written, now);
        } else if ("add_step".equals(op)) {
            plan.addStep(operation.text, operation.position);
        } else if ("split_step".equals(op)) {
            plan.splitStep(step(plan, operation), operation.texts);
        } else if ("reword_step".equals(op)) {
            plan.rewordStep(step(plan, operation), operation.text);
        } else if ("move_step".equals(op)) {
            if (operation.position == null) {
                throw new IllegalArgumentException("move_step needs a position.");
            }
            plan.moveStep(step(plan, operation), operation.position.intValue());
        } else if ("drop_step".equals(op)) {
            EffortStep step = step(plan, operation);
            plan.dropStep(step, operation.reason);
            unlinkStepAction(session, step);
        } else if ("set_current".equals(op)) {
            EffortStep step = step(plan, operation);
            plan.setCurrent(step);
            if (operation.actionNextId != null) {
                linkAction(session, dao, effort, plan, operation.actionNextId.intValue(), step, written, now);
            }
        } else if ("done_step".equals(op)) {
            EffortStep step = step(plan, operation);
            if (operation.actionNextId != null) {
                linkAction(session, dao, effort, plan, operation.actionNextId.intValue(), step, written, now);
            }
            plan.markDone(step, operation.actionNextId, now);
        } else if ("add_follow_up".equals(op)) {
            EffortFollowUp followUp = new EffortFollowUp();
            followUp.setEffortId(effort.getEffortId());
            followUp.setFollowUpText(EffortPlan.requireText(operation.text));
            followUp.setDisposition(FOLLOW_UP_OPEN);
            followUp.setCreatedDate(now);
            dao.save(followUp);
            followUps.add(followUp);
            log(dao, effort, "FOLLOW_UP", "Follow-up added: " + followUp.getFollowUpText(), written, now);
        } else if ("settle_follow_up".equals(op)) {
            settleFollowUp(dao, effort, followUps, operation, written, now);
        } else if ("link_action".equals(op)) {
            if (operation.actionNextId == null) {
                throw new IllegalArgumentException("link_action needs an actionNextId.");
            }
            EffortStep step = operation.stepId == null ? null : step(plan, operation);
            linkAction(session, dao, effort, plan, operation.actionNextId.intValue(), step, written, now);
        } else if ("unlink_action".equals(op)) {
            if (operation.actionNextId == null) {
                throw new IllegalArgumentException("unlink_action needs an actionNextId.");
            }
            unlinkAction(session, dao, effort, plan, operation.actionNextId.intValue(), written, now);
        } else if ("note".equals(op)) {
            String text = operation.text == null ? "" : operation.text.trim();
            if (text.isEmpty()) {
                throw new IllegalArgumentException("note needs text.");
            }
            log(dao, effort, "NOTE", text, written, now);
        } else {
            throw new IllegalArgumentException("Unknown op \"" + op + "\"; use one of " + OPS + ".");
        }
    }

    private void set(Session session, EffortDao dao, Project project, Effort effort, Operation operation,
            List<String> written, Date now) {
        boolean any = false;
        if (operation.name != null) {
            String name = requireName(operation.name);
            if (!name.equals(effort.getEffortName())) {
                log(dao, effort, "RENAMED", "Renamed from \"" + effort.getEffortName() + "\" to \"" + name + "\"",
                        written, now);
                effort.setEffortName(name);
            }
            any = true;
        }
        if (operation.goal != null) {
            effort.setGoalText(blankToNull(operation.goal));
            log(dao, effort, "GOAL", "Goal: " + nullToDash(effort.getGoalText()), written, now);
            any = true;
        }
        if (operation.doneWhen != null) {
            effort.setDoneWhenText(blankToNull(operation.doneWhen));
            log(dao, effort, "GOAL", "Done when: " + nullToDash(effort.getDoneWhenText()), written, now);
            any = true;
        }
        if (operation.dueDate != null || operation.clearDueDate) {
            effort.setDueDate(operation.clearDueDate ? null : java.sql.Date.valueOf(operation.dueDate));
            log(dao, effort, "DUE_DATE", "Due date: " + (operation.clearDueDate ? "none" : operation.dueDate.toString()),
                    written, now);
            any = true;
        }
        if (operation.budgetMinutes != null) {
            Integer before = effort.getBudgetMinutes();
            Integer after = operation.budgetMinutes.intValue() == 0 ? null
                    : checkBudget(session, project, operation.budgetMinutes);
            effort.setBudgetMinutes(after);
            log(dao, effort, "BUDGET", "Budget " + minutesText(before) + " -> " + minutesText(after), written, now);
            any = true;
        }
        if (operation.referenceUrl != null) {
            effort.setReferenceUrl(checkUrl(operation.referenceUrl));
            any = true;
        }
        if (!any) {
            throw new IllegalArgumentException("set needs at least one of name, goal, doneWhen, dueDate, "
                    + "budgetMinutes, referenceUrl.");
        }
    }

    private void setStatus(EffortDao dao, Effort effort, String value, List<String> written, Date now) {
        String status = value == null ? "" : value.trim().toUpperCase();
        if (STATUS_CONCLUDED.equals(status)) {
            throw new IllegalArgumentException("An Effort is concluded through its Conclude step, not set_status.");
        }
        if (!STATUSES.contains(status)) {
            throw new IllegalArgumentException("status is ACTIVE, PAUSED, QUEUED or DROPPED.");
        }
        String before = effort.getEffortStatus();
        if (status.equals(before)) {
            return;
        }
        if (STATUS_CONCLUDED.equals(before)) {
            throw new IllegalArgumentException("A concluded Effort stays concluded.");
        }
        if (STATUS_QUEUED.equals(before)) {
            leaveQueue(dao, effort);
        }
        effort.setEffortStatus(status);
        if (STATUS_QUEUED.equals(status)) {
            effort.setQueuePosition(Integer.valueOf(dao.queued(effort.getWebUserId(), effort.getProjectId()).size() + 1));
        }
        log(dao, effort, "STATUS", "Status " + before + " -> " + status, written, now);
    }

    private void queuePosition(EffortDao dao, Effort effort, Integer position, List<String> written, Date now) {
        if (!STATUS_QUEUED.equals(effort.getEffortStatus())) {
            throw new IllegalArgumentException("Only a queued Effort has a queue position.");
        }
        if (position == null || position.intValue() < 1) {
            throw new IllegalArgumentException("queue_position needs a position of 1 or more.");
        }
        List<Effort> queue = new ArrayList<Effort>(dao.queued(effort.getWebUserId(), effort.getProjectId()));
        queue.remove(effort);
        int at = Math.min(position.intValue() - 1, queue.size());
        queue.add(at, effort);
        for (int i = 0; i < queue.size(); i++) {
            queue.get(i).setQueuePosition(Integer.valueOf(i + 1));
        }
        log(dao, effort, "QUEUE", "Queue position " + (at + 1), written, now);
    }

    private void leaveQueue(EffortDao dao, Effort effort) {
        List<Effort> queue = new ArrayList<Effort>(dao.queued(effort.getWebUserId(), effort.getProjectId()));
        queue.remove(effort);
        effort.setQueuePosition(null);
        for (int i = 0; i < queue.size(); i++) {
            queue.get(i).setQueuePosition(Integer.valueOf(i + 1));
        }
    }

    private void settleFollowUp(EffortDao dao, Effort effort, List<EffortFollowUp> followUps, Operation operation,
            List<String> written, Date now) {
        EffortFollowUp followUp = null;
        for (EffortFollowUp each : followUps) {
            if (operation.followUpId != null && each.getEffortFollowUpId() == operation.followUpId.intValue()) {
                followUp = each;
            }
        }
        if (followUp == null) {
            throw new IllegalArgumentException("No follow-up " + operation.followUpId + " in this Effort.");
        }
        String disposition = operation.disposition == null ? "" : operation.disposition.trim().toUpperCase();
        if (!FOLLOW_UP_DISPOSITIONS.contains(disposition)) {
            throw new IllegalArgumentException("disposition is one of " + FOLLOW_UP_DISPOSITIONS + ".");
        }
        followUp.setDisposition(disposition);
        followUp.setTargetId(operation.targetId);
        if (operation.text != null) {
            followUp.setFollowUpText(EffortPlan.requireText(operation.text));
        }
        log(dao, effort, "FOLLOW_UP", "Follow-up \"" + followUp.getFollowUpText() + "\": " + disposition
                + (operation.targetId == null ? "" : " (" + operation.targetId + ")"), written, now);
    }

    /**
     * Puts an action in this Effort (optionally as a step's action). It must be in the Effort's
     * project and in no other Effort.
     */
    private void linkAction(Session session, EffortDao dao, Effort effort, EffortPlan plan, int actionNextId,
            EffortStep step, List<String> written, Date now) {
        ActionNext action = (ActionNext) session.get(ActionNext.class, Integer.valueOf(actionNextId));
        if (action == null || action.getWorkspaceId() == null
                || action.getWorkspaceId().intValue() != effort.getWorkspaceId()) {
            throw new IllegalArgumentException("Action " + actionNextId + " not found.");
        }
        if (action.getProjectId() != effort.getProjectId()) {
            throw new IllegalArgumentException("Action " + actionNextId + " is in another project; an Effort's "
                    + "actions are in its own project.");
        }
        if (action.isTemplate()) {
            throw new IllegalArgumentException("A template can't belong to an Effort.");
        }
        if (action.getEffortId() != null && action.getEffortId().intValue() != effort.getEffortId()) {
            throw new IllegalArgumentException("Action " + actionNextId + " already belongs to Effort "
                    + action.getEffortId() + ".");
        }
        boolean wasLinked = action.getEffortId() != null;
        action.setEffortId(Integer.valueOf(effort.getEffortId()));
        if (step != null) {
            if (step.getEffortStepId() == 0) {
                throw new IllegalArgumentException("Link an action to a step made in an earlier call.");
            }
            for (EffortStep other : plan.getSteps()) {
                if (other != step && other.getActionNextId() != null
                        && other.getActionNextId().intValue() == actionNextId
                        && !EffortPlan.STATE_DONE.equals(other.getStepState())) {
                    other.setActionNextId(null);
                }
            }
            action.setEffortStepId(Integer.valueOf(step.getEffortStepId()));
            step.setActionNextId(Integer.valueOf(actionNextId));
        }
        if (!wasLinked || step != null) {
            log(dao, effort, "ACTION_LINKED", "Action " + actionNextId + " (" + action.getNextDescription() + ")"
                    + (step == null ? "" : " is for step " + plan.number(step)), written, now);
        }
    }

    private void unlinkAction(Session session, EffortDao dao, Effort effort, EffortPlan plan, int actionNextId,
            List<String> written, Date now) {
        ActionNext action = (ActionNext) session.get(ActionNext.class, Integer.valueOf(actionNextId));
        if (action == null || action.getEffortId() == null || action.getEffortId().intValue() != effort.getEffortId()) {
            throw new IllegalArgumentException("Action " + actionNextId + " isn't in this Effort.");
        }
        action.setEffortId(null);
        action.setEffortStepId(null);
        for (EffortStep step : plan.getSteps()) {
            if (step.getActionNextId() != null && step.getActionNextId().intValue() == actionNextId
                    && !EffortPlan.STATE_DONE.equals(step.getStepState())) {
                step.setActionNextId(null);
            }
        }
        log(dao, effort, "ACTION_UNLINKED", "Action " + actionNextId + " is no longer in this Effort", written, now);
    }

    /** A dropped step's open action stays in the Effort but is no longer that step's action. */
    private void unlinkStepAction(Session session, EffortStep step) {
        if (step.getActionNextId() == null) {
            return;
        }
        ActionNext action = (ActionNext) session.get(ActionNext.class, step.getActionNextId());
        if (action != null && action.getEffortStepId() != null
                && action.getEffortStepId().intValue() == step.getEffortStepId()) {
            action.setEffortStepId(null);
        }
    }

    // ---- helpers ----

    private Project requireProject(Session session, int workspaceId, int projectId) {
        Project project = (Project) session.get(Project.class, Integer.valueOf(projectId));
        if (project == null || project.getWorkspaceId() == null || project.getWorkspaceId().intValue() != workspaceId) {
            throw new NotFound("Project " + projectId + " not found in this workspace.");
        }
        return project;
    }

    private static Integer checkBudget(Session session, Project project, Integer budgetMinutes) {
        if (budgetMinutes == null) {
            return null;
        }
        if (budgetMinutes.intValue() < 0) {
            throw new IllegalArgumentException("budgetMinutes can't be negative.");
        }
        if (budgetMinutes.intValue() == 0) {
            return null;
        }
        if (!PersonalProjectService.isBillable(session, project)) {
            throw new IllegalArgumentException("A personal Effort has a goal and a due date but no budget.");
        }
        return budgetMinutes;
    }

    private static EffortStep step(EffortPlan plan, Operation operation) {
        if (operation.stepId == null) {
            throw new IllegalArgumentException("stepId is required.");
        }
        EffortStep step = plan.find(operation.stepId.intValue());
        if (step == null) {
            throw new IllegalArgumentException("No step " + operation.stepId + " in this Effort.");
        }
        return step;
    }

    private static EffortStep stepForAction(EffortPlan plan, int actionNextId) {
        for (EffortStep step : plan.getSteps()) {
            if (step.getActionNextId() != null && step.getActionNextId().intValue() == actionNextId) {
                return step;
            }
        }
        return null;
    }

    public static boolean isClosed(Effort effort) {
        return STATUS_CONCLUDED.equals(effort.getEffortStatus()) || STATUS_DROPPED.equals(effort.getEffortStatus());
    }

    private static void log(EffortDao dao, Effort effort, String kind, String text, List<String> written, Date now) {
        writeLog(dao, effort, kind, text, null, now);
        written.add(text);
    }

    private static void writeLog(EffortDao dao, Effort effort, String kind, String text, Integer stepId, Date now) {
        EffortLog line = new EffortLog();
        line.setEffortId(effort.getEffortId());
        line.setEntryDate(now);
        line.setLogKind(kind);
        line.setLogText(text.length() > MAX_LOG_TEXT ? text.substring(0, MAX_LOG_TEXT) : text);
        line.setEffortStepId(stepId);
        dao.save(line);
    }

    private static String requireName(String name) {
        String value = name == null ? "" : name.trim();
        if (value.isEmpty()) {
            throw new IllegalArgumentException("An Effort needs a name.");
        }
        if (value.length() > MAX_NAME) {
            throw new IllegalArgumentException("An Effort's name is at most " + MAX_NAME + " characters.");
        }
        return value;
    }

    private static String checkUrl(String url) {
        String value = blankToNull(url);
        if (value != null && value.length() > MAX_URL) {
            throw new IllegalArgumentException("referenceUrl is at most " + MAX_URL + " characters.");
        }
        return value;
    }

    static String blankToNull(String value) {
        return value == null || value.trim().isEmpty() ? null : value.trim();
    }

    private static String nullToDash(String value) {
        return value == null ? "(none)" : value;
    }

    static String minutesText(Integer minutes) {
        if (minutes == null) {
            return "none";
        }
        int m = minutes.intValue();
        return m >= 60 ? (m / 60) + "h" + (m % 60 == 0 ? "" : " " + (m % 60) + "m") : m + "m";
    }

    /** Ids of a set of views' Efforts. */
    public static Set<Integer> ids(List<View> views) {
        Set<Integer> ids = new HashSet<Integer>();
        for (View view : views) {
            ids.add(Integer.valueOf(view.getEffort().getEffortId()));
        }
        return ids;
    }

    /** The Effort (or a project) the caller can't see; reads as not found. */
    public static class NotFound extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        public NotFound(String message) {
            super(message);
        }
    }
}
