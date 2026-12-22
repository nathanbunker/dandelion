package org.dandeliondaily.lanes.service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.dandeliondaily.dashboard.service.DashboardActionOrdering;
import org.dandeliondaily.dashboard.service.DashboardCurrentActionService;
import org.dandeliondaily.efforts.service.EffortPlan;
import org.dandeliondaily.efforts.service.EffortService;
import org.dandeliondaily.sessions.service.AgentBarService;
import org.dandeliondaily.sessions.service.SessionAccess;
import org.dandeliondaily.sessions.service.SessionActionFactory;
import org.dandeliondaily.shared.service.ActionStartService;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.doa.DayLaneDao;
import org.openimmunizationsoftware.pt.doa.EffortDao;
import org.openimmunizationsoftware.pt.doa.ProjectActionDao;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.DayLane;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.EffortStep;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.ProjectNextActionType;
import org.openimmunizationsoftware.pt.model.ProjectStatus;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * Lanes on the Focused page (docs/plans/Efforts and Lanes.md, phase 4). Five lanes: 1 Work hygiene
 * (every work action made from a template), 2-4 the three work projects picked for the day, and
 * 5 Other (everything else: unpicked work and personal Morning / Afternoon items). Every action of
 * the day is in exactly one lane: a work template action in Work hygiene, another work action in
 * its project's picked lane, anything else in Other. The day's actions are the Today column's
 * (DashboardCurrentActionService.buildOrderedCycleList, so the personal part-of-day rule is the
 * dashboard's) plus Would-like items dated today or earlier, plus any action with a live agent
 * session, plus the current action. Meetings keep their own place on the page and are not in a
 * lane. Agent state comes from AgentBarService's stored state. The page, LaneServlet and MCP
 * get_planning_context all read {@link #build}. Callers own the transaction.
 */
public class LaneService {

    public static final int LANE_HYGIENE = 1;
    public static final int FIRST_PICK = 2;
    public static final int LAST_PICK = 4;
    public static final int LANE_OTHER = 5;

    public static final String STATE_NEEDS = "needs";
    public static final String STATE_WORKING = "working";
    public static final String STATE_READY = "ready";
    public static final String STATE_CLOSED = "closed";

    /** How far back a thread is walked to number its step. */
    private static final int THREAD_LIMIT = 60;

    private final DashboardCurrentActionService currentActionService = new DashboardCurrentActionService();
    private final AgentBarService agentBarService = new AgentBarService();
    private final EffortService effortService = new EffortService();
    private final SessionActionFactory actionFactory = new SessionActionFactory();
    private final ActionStartService actionStartService = new ActionStartService();

    /** The lane an action belongs in, given the day's picks (project id to slot). */
    public static int laneOf(ActionNext action, Map<Integer, Integer> slotByProject) {
        if (!action.isBillable()) {
            return LANE_OTHER;
        }
        if (action.getTemplateActionNextId() != null) {
            return LANE_HYGIENE;
        }
        Integer slot = slotByProject.get(Integer.valueOf(action.getProjectId()));
        return slot == null ? LANE_OTHER : slot.intValue();
    }

    // ---- picks ----

    /** The day's picks, slot to project id; and the day they were stored on. */
    public static class Picks {
        public final Map<Integer, Integer> projectBySlot = new TreeMap<Integer, Integer>();
        /** The day the picks come from: today, an earlier day (defaults), or null when none. */
        public LocalDate fromDay;

        public Map<Integer, Integer> slotByProject() {
            Map<Integer, Integer> map = new HashMap<Integer, Integer>();
            for (Map.Entry<Integer, Integer> entry : projectBySlot.entrySet()) {
                map.put(entry.getValue(), entry.getKey());
            }
            return map;
        }
    }

    public Picks picks(Session session, WebUser webUser, int workspaceId) {
        DayLaneDao dao = new DayLaneDao(session);
        LocalDate today = webUser.getLocalDateToday();
        Picks picks = new Picks();
        List<DayLane> rows = dao.forDay(webUser.getWebUserId(), workspaceId, java.sql.Date.valueOf(today));
        LocalDate from = today;
        if (rows.isEmpty()) {
            Date last = dao.lastDayBefore(webUser.getWebUserId(), workspaceId, java.sql.Date.valueOf(today));
            if (last == null) {
                return picks;
            }
            from = last instanceof java.sql.Date ? ((java.sql.Date) last).toLocalDate()
                    : new java.sql.Date(last.getTime()).toLocalDate();
            rows = dao.forDay(webUser.getWebUserId(), workspaceId, java.sql.Date.valueOf(from));
        }
        picks.fromDay = from;
        for (DayLane row : rows) {
            if (row.getSlot() < FIRST_PICK || row.getSlot() > LAST_PICK) {
                continue;
            }
            Project project = (Project) session.get(Project.class, Integer.valueOf(row.getProjectId()));
            if (isPickable(session, project, workspaceId)) {
                picks.projectBySlot.put(Integer.valueOf(row.getSlot()), Integer.valueOf(row.getProjectId()));
            }
        }
        return picks;
    }

    /**
     * Picks a project for a slot today (0 clears the slot). A project already in another slot
     * swaps places with this slot's project. Writes all of today's picks, so the day keeps them.
     */
    public Picks pick(Session session, WebUser webUser, int workspaceId, int slot, int projectId) {
        if (slot < FIRST_PICK || slot > LAST_PICK) {
            throw new IllegalArgumentException("Lanes " + FIRST_PICK + " to " + LAST_PICK + " are picked.");
        }
        if (projectId > 0) {
            Project project = (Project) session.get(Project.class, Integer.valueOf(projectId));
            if (!isPickable(session, project, workspaceId)) {
                throw new IllegalArgumentException("Pick an active work project.");
            }
        }
        Picks current = picks(session, webUser, workspaceId);
        Map<Integer, Integer> bySlot = new TreeMap<Integer, Integer>(current.projectBySlot);
        Integer mine = bySlot.get(Integer.valueOf(slot));
        if (projectId > 0) {
            Integer otherSlot = current.slotByProject().get(Integer.valueOf(projectId));
            if (otherSlot != null && otherSlot.intValue() != slot) {
                if (mine == null) {
                    bySlot.remove(otherSlot);
                } else {
                    bySlot.put(otherSlot, mine);
                }
            }
            bySlot.put(Integer.valueOf(slot), Integer.valueOf(projectId));
        } else {
            bySlot.remove(Integer.valueOf(slot));
        }
        DayLaneDao dao = new DayLaneDao(session);
        java.sql.Date today = java.sql.Date.valueOf(webUser.getLocalDateToday());
        for (DayLane row : dao.forDay(webUser.getWebUserId(), workspaceId, today)) {
            dao.delete(row);
        }
        session.flush();
        for (Map.Entry<Integer, Integer> entry : bySlot.entrySet()) {
            DayLane row = new DayLane();
            row.setWebUserId(webUser.getWebUserId());
            row.setWorkspaceId(workspaceId);
            row.setLaneDate(today);
            row.setSlot(entry.getKey().intValue());
            row.setProjectId(entry.getValue().intValue());
            dao.save(row);
        }
        Picks result = new Picks();
        result.fromDay = webUser.getLocalDateToday();
        result.projectBySlot.putAll(bySlot);
        return result;
    }

    /** Active work projects in the workspace, by name: what a lane can be picked from. */
    @SuppressWarnings("unchecked")
    public List<Project> pickableProjects(Session session, int workspaceId) {
        return session.createQuery("select p from Project p, BillCode b where p.workspaceId = :ws"
                + " and b.workspaceId = p.workspaceId and b.id.billCode = p.billCode and upper(b.billable) = 'Y'"
                + " and (p.projectStatus is null or p.projectStatus = :active) order by p.projectName")
                .setInteger("ws", workspaceId)
                .setParameter("active", ProjectStatus.ACTIVE.getDatabaseValue()).list();
    }

    private static boolean isPickable(Session session, Project project, int workspaceId) {
        return project != null && project.getWorkspaceId() != null && project.getWorkspaceId().intValue() == workspaceId
                && (project.getProjectStatus() == null
                        || ProjectStatus.ACTIVE.getDatabaseValue().equals(project.getProjectStatus()))
                && ProjectActionDao.isBillable(session, project);
    }

    // ---- the lanes ----

    /**
     * The five lanes with their tiles, ready for JSON. currentActionNextId marks the current
     * action's tile and chooses currentLane (0 for none).
     */
    public Map<String, Object> build(Session session, WebUser webUser, int workspaceId, Date now,
            int currentActionNextId) {
        LocalDate today = webUser.getLocalDateToday();
        Picks picks = picks(session, webUser, workspaceId);
        Map<Integer, Integer> slotByProject = picks.slotByProject();

        // The day's actions in the Today column's order, then the extras.
        List<ActionNext> day = new ArrayList<ActionNext>(currentActionService.buildOrderedCycleList(webUser, session));
        Set<Integer> seen = new HashSet<Integer>();
        for (ActionNext action : day) {
            seen.add(Integer.valueOf(action.getActionNextId()));
        }
        for (ActionNext action : wouldLikeTo(session, webUser, workspaceId, today)) {
            if (seen.add(Integer.valueOf(action.getActionNextId()))) {
                day.add(action);
            }
        }

        Map<String, Object> agents = agentBarService.snapshot(session, webUser, workspaceId, now);
        Map<Integer, Map<String, Object>> agentById = new HashMap<Integer, Map<String, Object>>();
        Map<Integer, String> stateById = new HashMap<Integer, String>();
        collect(agents, "needsYou", STATE_NEEDS, agentById, stateById);
        collect(agents, "working", STATE_WORKING, agentById, stateById);
        for (Integer id : new ArrayList<Integer>(stateById.keySet())) {
            if (!seen.contains(id)) {
                ActionNext live = (ActionNext) session.get(ActionNext.class, id);
                if (live != null) {
                    day.add(live);
                    seen.add(id);
                }
            }
        }
        if (currentActionNextId > 0 && !seen.contains(Integer.valueOf(currentActionNextId))) {
            ActionNext current = (ActionNext) session.get(ActionNext.class, Integer.valueOf(currentActionNextId));
            if (current != null && SessionAccess.canUse(current, webUser, workspaceId)
                    && !ProjectNextActionType.WILL_MEET.equals(current.getNextActionType())) {
                day.add(current);
                seen.add(Integer.valueOf(currentActionNextId));
            }
        }

        Map<Integer, EffortService.View> efforts = new HashMap<Integer, EffortService.View>();
        Map<Integer, List<Map<String, Object>>> tilesByLane = new TreeMap<Integer, List<Map<String, Object>>>();
        for (int lane = LANE_HYGIENE; lane <= LANE_OTHER; lane++) {
            tilesByLane.put(Integer.valueOf(lane), new ArrayList<Map<String, Object>>());
        }
        int currentLane = 0;
        int order = 0;
        for (ActionNext action : day) {
            int lane = laneOf(action, slotByProject);
            Map<String, Object> tile = tile(session, webUser, action, today, efforts);
            tile.put("order", Integer.valueOf(order++));
            Integer id = Integer.valueOf(action.getActionNextId());
            String state = stateById.get(id);
            if (state != null) {
                tile.put("agent", agentInfo(state, agentById.get(id)));
            } else if (action.isConcurrent()) {
                Map<String, Object> ready = new LinkedHashMap<String, Object>();
                ready.put("state", STATE_READY);
                ready.put("agentKey", action.getPerformedByAgent());
                tile.put("agent", ready);
            }
            if (action.getActionNextId() == currentActionNextId) {
                tile.put("current", Boolean.TRUE);
                currentLane = lane;
            }
            tilesByLane.get(Integer.valueOf(lane)).add(tile);
        }
        // Agent sessions closed in the last half hour stay, done, with the actions that follow them.
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> closed = (List<Map<String, Object>>) agents.get("closed");
        for (Map<String, Object> entry : closed == null ? Collections.<Map<String, Object>>emptyList() : closed) {
            Integer id = (Integer) entry.get("actionNextId");
            if (seen.contains(id)) {
                continue;
            }
            ActionNext action = (ActionNext) session.get(ActionNext.class, id);
            if (action == null) {
                continue;
            }
            Map<String, Object> tile = tile(session, webUser, action, today, efforts);
            tile.put("order", Integer.valueOf(order++));
            tile.put("done", Boolean.TRUE);
            Map<String, Object> agent = agentInfo(STATE_CLOSED, entry);
            agent.put("closedAt", entry.get("closedAt"));
            agent.put("cancelled", entry.get("cancelled"));
            agent.put("followers", entry.get("followers"));
            tile.put("agent", agent);
            tilesByLane.get(Integer.valueOf(laneOf(action, slotByProject))).add(tile);
        }

        List<Map<String, Object>> lanes = new ArrayList<Map<String, Object>>();
        for (int lane = LANE_HYGIENE; lane <= LANE_OTHER; lane++) {
            List<Map<String, Object>> tiles = tilesByLane.get(Integer.valueOf(lane));
            sortTiles(tiles, lane == LANE_OTHER);
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            map.put("lane", Integer.valueOf(lane));
            if (lane == LANE_HYGIENE) {
                map.put("kind", "hygiene");
                map.put("label", "Work hygiene");
                int open = openCount(tiles);
                int done = completedTemplateWorkToday(session, webUser, workspaceId);
                map.put("doneToday", Integer.valueOf(done));
                map.put("total", Integer.valueOf(done + open));
            } else if (lane == LANE_OTHER) {
                map.put("kind", "other");
                map.put("label", "Other");
                int work = 0;
                int personal = 0;
                for (Map<String, Object> tile : tiles) {
                    if (Boolean.TRUE.equals(tile.get("done"))) {
                        continue;
                    }
                    if (Boolean.TRUE.equals(tile.get("personal"))) {
                        personal++;
                    } else {
                        work++;
                    }
                }
                map.put("workCount", Integer.valueOf(work));
                map.put("personalCount", Integer.valueOf(personal));
            } else {
                Integer projectId = picks.projectBySlot.get(Integer.valueOf(lane));
                if (projectId == null) {
                    map.put("kind", "empty");
                    map.put("label", "Pick a project");
                } else {
                    map.put("kind", "project");
                    projectLane(session, webUser, workspaceId, projectId.intValue(), map);
                    map.put("nothingToday", Boolean.valueOf(openCount(tiles) == 0));
                }
            }
            map.put("counts", counts(tiles));
            map.put("tiles", tiles);
            lanes.add(map);
        }

        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("success", Boolean.TRUE);
        result.put("date", today.toString());
        result.put("serverNow", Long.valueOf(now.getTime()));
        result.put("picksFrom", picks.fromDay == null ? null : picks.fromDay.toString());
        result.put("picksAreToday", Boolean.valueOf(today.equals(picks.fromDay)));
        result.put("currentActionNextId", Integer.valueOf(currentActionNextId));
        result.put("currentLane", Integer.valueOf(currentLane == 0 ? LANE_HYGIENE : currentLane));
        result.put("lanes", lanes);
        return result;
    }

    /** The lanes for MCP get_planning_context: who is in which lane, without the page's detail. */
    @SuppressWarnings("unchecked")
    public Map<String, Object> forMcp(Map<String, Object> built) {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("date", built.get("date"));
        result.put("picksFrom", built.get("picksFrom"));
        List<Map<String, Object>> lanes = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> lane : (List<Map<String, Object>>) built.get("lanes")) {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            for (String key : Arrays.asList("lane", "kind", "label", "projectId", "projectName", "nothingToday",
                    "doneToday", "total", "runningEffort", "queuedEfforts", "counts")) {
                if (lane.containsKey(key)) {
                    map.put(key, lane.get(key));
                }
            }
            List<Integer> open = new ArrayList<Integer>();
            List<Integer> closed = new ArrayList<Integer>();
            for (Map<String, Object> tile : (List<Map<String, Object>>) lane.get("tiles")) {
                (Boolean.TRUE.equals(tile.get("done")) ? closed : open).add((Integer) tile.get("actionNextId"));
            }
            map.put("actionIds", open);
            if (!closed.isEmpty()) {
                map.put("recentlyClosedActionIds", closed);
            }
            lanes.add(map);
        }
        result.put("lanes", lanes);
        return result;
    }

    // ---- starting work from the Today's lanes drawer ----

    /**
     * Brings a running (or paused) Effort's current step to today: its open action moves to today,
     * or, when the step has no open action, one is made for it (a work action, as close-out makes
     * them, following the last done step's action). Returns the action to switch to.
     */
    public ActionNext startStep(Session session, WebUser webUser, int workspaceId, int effortId, Date now) {
        Effort effort = effortService.require(session, webUser, workspaceId, effortId);
        List<EffortService.Operation> ops = new ArrayList<EffortService.Operation>();
        if (EffortService.STATUS_PAUSED.equals(effort.getEffortStatus())) {
            ops.add(op("set_status", EffortService.STATUS_ACTIVE));
        } else if (!EffortService.STATUS_ACTIVE.equals(effort.getEffortStatus())) {
            throw new IllegalArgumentException("\"" + effort.getEffortName() + "\" isn't running.");
        }
        EffortPlan plan = effortService.read(session, effort).getPlan();
        EffortStep step = plan.current();
        if (step == null) {
            step = plan.firstTodo();
            if (step == null) {
                throw new IllegalArgumentException("\"" + effort.getEffortName() + "\" has no step left to start.");
            }
            EffortService.Operation current = op("set_current", null);
            current.stepId = Integer.valueOf(step.getEffortStepId());
            ops.add(current);
        }
        if (step.getActionNextId() != null) {
            ActionNext existing = (ActionNext) session.get(ActionNext.class, step.getActionNextId());
            if (existing != null && isOpen(existing)) {
                if (!ops.isEmpty()) {
                    effortService.apply(session, webUser, workspaceId, effort, ops, now);
                }
                actionStartService.moveToTodayIfOpen(session, webUser, existing);
                return existing;
            }
        }
        Project project = (Project) session.get(Project.class, Integer.valueOf(effort.getProjectId()));
        String label = "step " + plan.number(step) + " of " + plan.visible().size();
        boolean conclude = EffortPlan.KIND_CONCLUDE.equals(step.getStepKind());
        String description = conclude ? "Conclude " + effort.getEffortName() : step.getStepText();
        String notes = "Effort \"" + effort.getEffortName() + "\", " + label + ": " + step.getStepText()
                + (effort.getGoalText() == null ? "" : "\n\nGoal: " + effort.getGoalText());
        ActionNext action = actionFactory.create(session, webUser, project, description, ProjectNextActionType.WILL,
                webUser.getLocalDateToday(), notes, lastDoneAction(plan), now);
        session.flush();
        EffortService.Operation link = op("link_action", null);
        link.actionNextId = Integer.valueOf(action.getActionNextId());
        link.stepId = Integer.valueOf(step.getEffortStepId());
        ops.add(link);
        effortService.apply(session, webUser, workspaceId, effort, ops, now);
        return action;
    }

    /**
     * Starts the project's next queued Effort at its first step, when the project has no running
     * one. Returns the step's action to switch to.
     */
    public ActionNext startNextQueued(Session session, WebUser webUser, int workspaceId, int projectId, Date now) {
        Project project = (Project) session.get(Project.class, Integer.valueOf(projectId));
        if (project == null || project.getWorkspaceId() == null || project.getWorkspaceId().intValue() != workspaceId) {
            throw new IllegalArgumentException("Project " + projectId + " not found.");
        }
        if (runningEffort(session, webUser, workspaceId, projectId) != null) {
            throw new IllegalArgumentException("This project already has a running Effort.");
        }
        List<Effort> queued = new EffortDao(session).queued(webUser.getWebUserId(), projectId);
        if (queued.isEmpty()) {
            throw new IllegalArgumentException("This project has no queued Effort.");
        }
        Effort next = queued.get(0);
        effortService.apply(session, webUser, workspaceId, next,
                Arrays.asList(op("set_status", EffortService.STATUS_ACTIVE)), now);
        EffortService.Operation note = op("note", null);
        note.text = "Started from Today's lanes";
        effortService.apply(session, webUser, workspaceId, next, Arrays.asList(note), now);
        return startStep(session, webUser, workspaceId, next.getEffortId(), now);
    }

    // ---- helpers ----

    private static EffortService.Operation op(String name, String status) {
        EffortService.Operation op = new EffortService.Operation();
        op.op = name;
        op.status = status;
        return op;
    }

    private static Integer lastDoneAction(EffortPlan plan) {
        Integer last = null;
        for (EffortStep step : plan.getSteps()) {
            if (EffortPlan.STATE_DONE.equals(step.getStepState()) && step.getActionNextId() != null) {
                last = step.getActionNextId();
            }
        }
        return last;
    }

    private static boolean isOpen(ActionNext action) {
        String status = action.getNextActionStatusString();
        return "R".equals(status) || "P".equals(status);
    }

    private EffortService.View runningEffort(Session session, WebUser webUser, int workspaceId, int projectId) {
        List<EffortService.View> views = effortService.list(session, webUser, workspaceId,
                Arrays.asList(Integer.valueOf(projectId)), Arrays.asList(EffortService.STATUS_ACTIVE,
                        EffortService.STATUS_PAUSED));
        return views.isEmpty() ? null : views.get(0);
    }

    private void projectLane(Session session, WebUser webUser, int workspaceId, int projectId,
            Map<String, Object> map) {
        Project project = (Project) session.get(Project.class, Integer.valueOf(projectId));
        map.put("projectId", Integer.valueOf(projectId));
        map.put("projectName", project == null ? "" : project.getProjectName());
        map.put("projectIcon", project == null || project.getProjectIcon() == null ? "" : project.getProjectIcon().trim());
        map.put("label", project == null ? "" : project.getProjectName());
        EffortService.View running = runningEffort(session, webUser, workspaceId, projectId);
        if (running != null) {
            EffortPlan plan = running.getPlan();
            EffortStep current = plan.current();
            Map<String, Object> effort = new LinkedHashMap<String, Object>();
            effort.put("effortId", Integer.valueOf(running.getEffort().getEffortId()));
            effort.put("name", running.getEffort().getEffortName());
            effort.put("status", running.getEffort().getEffortStatus());
            effort.put("stepsToGoal", Integer.valueOf(plan.stepsToGoal()));
            effort.put("stepCount", Integer.valueOf(plan.visible().size()));
            if (current != null) {
                effort.put("stepNumber", plan.number(current));
                effort.put("stepText", current.getStepText());
                effort.put("stepActionNextId", current.getActionNextId());
                effort.put("conclude", Boolean.valueOf(EffortPlan.KIND_CONCLUDE.equals(current.getStepKind())));
            }
            map.put("runningEffort", effort);
        }
        List<Map<String, Object>> queue = new ArrayList<Map<String, Object>>();
        for (Effort queued : new EffortDao(session).queued(webUser.getWebUserId(), projectId)) {
            Map<String, Object> entry = new LinkedHashMap<String, Object>();
            entry.put("effortId", Integer.valueOf(queued.getEffortId()));
            entry.put("name", queued.getEffortName());
            queue.add(entry);
        }
        map.put("queuedEfforts", queue);
    }

    private Map<String, Object> tile(Session session, WebUser webUser, ActionNext action, LocalDate today,
            Map<Integer, EffortService.View> efforts) {
        Map<String, Object> tile = new LinkedHashMap<String, Object>();
        Project project = SessionAccess.project(session, action);
        tile.put("actionNextId", Integer.valueOf(action.getActionNextId()));
        tile.put("description", action.getNextDescription());
        tile.put("projectId", Integer.valueOf(action.getProjectId()));
        tile.put("projectName", project == null ? "" : project.getProjectName());
        tile.put("projectIcon", project == null || project.getProjectIcon() == null ? "" : project.getProjectIcon().trim());
        tile.put("type", action.getNextActionType());
        tile.put("estimateMinutes", action.getNextTimeEstimate());
        boolean personal = !action.isBillable();
        tile.put("personal", Boolean.valueOf(personal));
        LocalDate date = webUser.toLocalDate(action.getNextActionDate());
        long overdue = date == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(date, today));
        tile.put("overdueDays", Long.valueOf(overdue));
        if (personal) {
            int bucket = DashboardActionOrdering.getPersonalBucket(action.getTimeSlot(), overdue > 0);
            tile.put("partOfDay", bucket == DashboardActionOrdering.BUCKET_PERSONAL_MORNING ? "morning" : "afternoon");
        }
        if (!isOpen(action)) {
            tile.put("done", Boolean.TRUE);
        }
        if (action.getEffortId() != null) {
            EffortService.View view = efforts.get(action.getEffortId());
            if (view == null && !efforts.containsKey(action.getEffortId())) {
                Effort effort = new EffortDao(session).getById(action.getEffortId().intValue());
                view = effort == null ? null : effortService.read(session, effort);
                efforts.put(action.getEffortId(), view);
            }
            if (view != null) {
                EffortPlan plan = view.getPlan();
                Map<String, Object> effort = new LinkedHashMap<String, Object>();
                effort.put("effortId", Integer.valueOf(view.getEffort().getEffortId()));
                effort.put("name", view.getEffort().getEffortName());
                effort.put("stepsToGoal", Integer.valueOf(plan.stepsToGoal()));
                effort.put("stepCount", Integer.valueOf(plan.visible().size()));
                EffortStep step = action.getEffortStepId() == null ? null : plan.find(action.getEffortStepId().intValue());
                if (step != null) {
                    effort.put("stepNumber", plan.number(step));
                }
                tile.put("effort", effort);
            }
        } else if (action.getFollowsActionNextId() != null) {
            tile.put("threadStep", Integer.valueOf(threadStep(session, action)));
        }
        return tile;
    }

    /** This action's place in its thread: 1 + the actions it follows, back to the first. */
    private static int threadStep(Session session, ActionNext action) {
        int step = 1;
        Set<Integer> visited = new HashSet<Integer>();
        Integer previous = action.getFollowsActionNextId();
        while (previous != null && step < THREAD_LIMIT && visited.add(previous)) {
            ActionNext earlier = (ActionNext) session.get(ActionNext.class, previous);
            if (earlier == null) {
                break;
            }
            step++;
            previous = earlier.getFollowsActionNextId();
        }
        return step;
    }

    @SuppressWarnings("unchecked")
    private static void collect(Map<String, Object> agents, String key, String state,
            Map<Integer, Map<String, Object>> agentById, Map<Integer, String> stateById) {
        List<Map<String, Object>> list = (List<Map<String, Object>>) agents.get(key);
        if (list == null) {
            return;
        }
        for (Map<String, Object> entry : list) {
            Integer id = (Integer) entry.get("actionNextId");
            agentById.put(id, entry);
            stateById.put(id, state);
        }
    }

    private static Map<String, Object> agentInfo(String state, Map<String, Object> entry) {
        Map<String, Object> agent = new LinkedHashMap<String, Object>();
        agent.put("state", state);
        if (entry != null) {
            agent.put("agentKey", entry.get("agentKey"));
            agent.put("activityAt", entry.get("activityAt"));
            agent.put("sessionState", entry.get("sessionState"));
            agent.put("stale", entry.get("stale"));
        }
        return agent;
    }

    private static String stateOf(Map<String, Object> tile) {
        @SuppressWarnings("unchecked")
        Map<String, Object> agent = (Map<String, Object>) tile.get("agent");
        return agent == null ? null : (String) agent.get("state");
    }

    private static int openCount(List<Map<String, Object>> tiles) {
        int count = 0;
        for (Map<String, Object> tile : tiles) {
            if (!Boolean.TRUE.equals(tile.get("done"))) {
                count++;
            }
        }
        return count;
    }

    /** ◆ needs you, ● working, ○ ready (open, no live agent). */
    private static Map<String, Object> counts(List<Map<String, Object>> tiles) {
        int needs = 0;
        int working = 0;
        int ready = 0;
        for (Map<String, Object> tile : tiles) {
            if (Boolean.TRUE.equals(tile.get("done"))) {
                continue;
            }
            String state = stateOf(tile);
            if (STATE_NEEDS.equals(state)) {
                needs++;
            } else if (STATE_WORKING.equals(state)) {
                working++;
            } else {
                ready++;
            }
        }
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("needsYou", Integer.valueOf(needs));
        map.put("working", Integer.valueOf(working));
        map.put("ready", Integer.valueOf(ready));
        return map;
    }

    /**
     * Agents that need you, then working agents, then the rest in the day's order, closed last. In
     * Other, the rest is work grouped by project (in order of first appearance), then personal
     * Morning, then personal Afternoon.
     */
    static void sortTiles(List<Map<String, Object>> tiles, final boolean other) {
        final Map<Integer, Integer> projectRank = new HashMap<Integer, Integer>();
        for (Map<String, Object> tile : tiles) {
            Integer projectId = (Integer) tile.get("projectId");
            if (!projectRank.containsKey(projectId)) {
                projectRank.put(projectId, Integer.valueOf(projectRank.size()));
            }
        }
        Collections.sort(tiles, (a, b) -> {
            int c = Integer.compare(rank(a, other, projectRank), rank(b, other, projectRank));
            return c != 0 ? c : Integer.compare((Integer) a.get("order"), (Integer) b.get("order"));
        });
    }

    private static int rank(Map<String, Object> tile, boolean other, Map<Integer, Integer> projectRank) {
        String state = stateOf(tile);
        if (STATE_CLOSED.equals(state) || Boolean.TRUE.equals(tile.get("done"))) {
            return 1000000;
        }
        if (STATE_NEEDS.equals(state)) {
            return 0;
        }
        if (STATE_WORKING.equals(state)) {
            return 1;
        }
        if (!other) {
            return 2;
        }
        if (Boolean.TRUE.equals(tile.get("personal"))) {
            return "morning".equals(tile.get("partOfDay")) ? 500000 : 600000;
        }
        return 10 + projectRank.get(tile.get("projectId")).intValue();
    }

    /** Would-like items dated today or earlier (within a year): the Today column leaves them out. */
    @SuppressWarnings("unchecked")
    private static List<ActionNext> wouldLikeTo(Session session, WebUser webUser, int workspaceId, LocalDate today) {
        List<ActionNext> list = session.createQuery("from ActionNext a where a.workspaceId = :ws"
                + " and (a.contactId = :contact or a.nextContactId = :contact) and a.nextActionStatusString = 'R'"
                + " and a.nextDescription <> '' and a.nextActionType = :type"
                + " and a.nextActionDate >= :oldest and a.nextActionDate <= :today"
                + " order by a.nextActionDate, a.priorityLevel desc, a.actionNextId")
                .setInteger("ws", workspaceId)
                .setInteger("contact", webUser.getContactId())
                .setString("type", ProjectNextActionType.WOULD_LIKE_TO)
                .setDate("oldest", java.sql.Date.valueOf(today.minusYears(1)))
                .setDate("today", java.sql.Date.valueOf(today)).list();
        List<ActionNext> shown = new ArrayList<ActionNext>();
        for (ActionNext action : list) {
            LocalDate date = webUser.toLocalDate(action.getNextActionDate());
            if (DashboardActionOrdering.isShownInToday(action, date != null && date.isBefore(today))) {
                shown.add(action);
            }
        }
        return shown;
    }

    private static int completedTemplateWorkToday(Session session, WebUser webUser, int workspaceId) {
        Number count = (Number) session.createQuery("select count(*) from ActionNext a where a.workspaceId = :ws"
                + " and (a.contactId = :contact or a.nextContactId = :contact) and a.nextActionStatusString = 'C'"
                + " and a.templateActionNextId is not null and a.billable = :billable and a.nextChangeDate >= :start")
                .setInteger("ws", workspaceId)
                .setInteger("contact", webUser.getContactId())
                .setParameter("billable", Boolean.TRUE)
                .setTimestamp("start", webUser.toDate(webUser.getLocalDateToday())).uniqueResult();
        return count == null ? 0 : count.intValue();
    }
}
