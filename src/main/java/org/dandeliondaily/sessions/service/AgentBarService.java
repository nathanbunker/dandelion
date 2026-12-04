package org.dandeliondaily.sessions.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ActionSession;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * The Agent bar on the Focused Action page (docs/plans/Attended Agent Sessions.md): the person's
 * agent sessions by what they need. Needs you (WAITING, longest waiting first), Working (WORKING),
 * Ready (open CONCURRENT actions scheduled today or earlier with no live session: ready to start)
 * and Closed (actions with a reported session completed or cancelled in the last
 * {@link #CLOSED_MINUTES} minutes, with the open actions that follow them). Built only from stored
 * state, so a close-out from the web, the MCP or an agent shows up the same way. Callers own the
 * transaction; {@link #markEnded} writes.
 */
public class AgentBarService {

    /** How long a closed action stays in the Closed group. */
    public static final int CLOSED_MINUTES = 30;
    /** A live session with no report for this long is shown as stale (the PC may have restarted). */
    public static final int STALE_HOURS = 8;
    /** At most this many Ready tiles. */
    public static final int READY_LIMIT = 30;

    private final ActionSessionService sessionService = new ActionSessionService();

    public Map<String, Object> snapshot(Session session, WebUser webUser, int workspaceId, Date now) {
        List<Map<String, Object>> needsYou = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> working = new ArrayList<Map<String, Object>>();
        List<Map<String, Object>> closed = new ArrayList<Map<String, Object>>();
        Date closedSince = new Date(now.getTime() - CLOSED_MINUTES * 60000L);
        long staleBefore = now.getTime() - STALE_HOURS * 3600000L;

        @SuppressWarnings("unchecked")
        List<Object[]> rows = session.createQuery("select s, a from ActionSession s, ActionNext a"
                + " where a.actionNextId = s.actionNextId and a.workspaceId = :ws"
                + " and ((s.activityState in ('WORKING', 'WAITING') and a.nextActionStatusString in ('R', 'P'))"
                + " or (s.activityState is not null and a.nextActionStatusString in ('C', 'X')"
                + " and a.nextChangeDate >= :since))")
                .setParameter("ws", Integer.valueOf(workspaceId))
                .setParameter("since", closedSince).list();
        for (Object[] row : rows) {
            ActionSession link = (ActionSession) row[0];
            ActionNext action = (ActionNext) row[1];
            if (!SessionAccess.canUse(action, webUser, workspaceId)) {
                continue;
            }
            String status = action.getNextActionStatusString();
            if ("C".equals(status) || "X".equals(status)) {
                Map<String, Object> tile = tile(session, action, link);
                tile.put("closedAt", epoch(action.getNextChangeDate()));
                tile.put("cancelled", Boolean.valueOf("X".equals(status)));
                tile.put("followers", followers(session, webUser, workspaceId, action.getActionNextId()));
                closed.add(tile);
                continue;
            }
            Map<String, Object> tile = tile(session, action, link);
            Date at = link.getActivityDate();
            tile.put("stale", Boolean.valueOf(at != null && at.getTime() < staleBefore));
            if (ActionSessionService.ACTIVITY_WAITING.equals(link.getActivityState())) {
                needsYou.add(tile);
            } else {
                working.add(tile);
            }
        }
        List<Map<String, Object>> ready = ready(session, webUser, workspaceId);
        sortBy(needsYou, "activityAt", false);
        sortBy(working, "activityAt", false);
        sortBy(closed, "closedAt", true);

        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("serverNow", Long.valueOf(now.getTime()));
        map.put("needsYou", needsYou);
        map.put("working", working);
        map.put("ready", ready);
        map.put("closed", closed);
        return map;
    }

    /**
     * Open concurrent actions due today or earlier (overdue first, then by priority) whose session,
     * if any, isn't live. MIGHT actions are included; they just don't count toward the day.
     */
    private List<Map<String, Object>> ready(Session session, WebUser webUser, int workspaceId) {
        @SuppressWarnings("unchecked")
        List<ActionNext> actions = session.createQuery("from ActionNext a where a.workspaceId = :ws"
                + " and a.attentionMode = :mode and a.nextActionStatusString = 'R'"
                + " and a.nextActionDate is not null and a.nextActionDate <= :today and a.nextDescription <> ''"
                + " and (a.contactId = :contact or a.nextContactId = :contact)"
                + " and not exists (from ActionSession s where s.actionNextId = a.actionNextId"
                + " and s.activityState in ('WORKING', 'WAITING'))"
                + " order by a.nextActionDate, a.priorityLevel desc, a.actionNextId")
                .setParameter("ws", Integer.valueOf(workspaceId))
                .setParameter("mode", org.openimmunizationsoftware.pt.model.ActionAttentionMode.CONCURRENT)
                .setParameter("today", java.sql.Date.valueOf(webUser.getLocalDateToday()))
                .setParameter("contact", Integer.valueOf(webUser.getContactId()))
                .setMaxResults(READY_LIMIT).list();
        java.time.LocalDate today = webUser.getLocalDateToday();
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (ActionNext action : actions) {
            if (!SessionAccess.canUse(action, webUser, workspaceId)) {
                continue;
            }
            Map<String, Object> tile = new LinkedHashMap<String, Object>();
            Project project = SessionAccess.project(session, action);
            tile.put("actionNextId", Integer.valueOf(action.getActionNextId()));
            tile.put("description", action.getNextDescription());
            tile.put("projectName", project == null ? "" : project.getProjectName());
            tile.put("projectIcon", project == null || project.getProjectIcon() == null ? "" : project.getProjectIcon().trim());
            tile.put("agentKey", action.getPerformedByAgent());
            tile.put("estimateMinutes", action.getNextTimeEstimate());
            tile.put("might", Boolean.valueOf(org.openimmunizationsoftware.pt.model.ProjectNextActionType.MIGHT
                    .equals(action.getNextActionType())));
            java.time.LocalDate date = webUser.toLocalDate(action.getNextActionDate());
            tile.put("overdueDays", Long.valueOf(date == null ? 0 : Math.max(0,
                    java.time.temporal.ChronoUnit.DAYS.between(date, today))));
            list.add(tile);
        }
        return list;
    }

    /**
     * The person says a session is gone (its PC restarted, or it was closed without the hooks):
     * marks it ENDED so it leaves the bar. Returns false when the action isn't theirs or has no
     * live session.
     */
    public boolean markEnded(Session session, WebUser webUser, int workspaceId, int actionNextId, Date now) {
        ActionNext action = SessionAccess.find(session, webUser, workspaceId, actionNextId);
        if (action == null) {
            return false;
        }
        ActionSession link = sessionService.findForUpdate(session, actionNextId);
        if (!ActionSessionService.isLive(link)) {
            return false;
        }
        link.setActivityState(ActionSessionService.ACTIVITY_ENDED);
        link.setActivityDate(now);
        session.update(link);
        return true;
    }

    private Map<String, Object> tile(Session session, ActionNext action, ActionSession link) {
        Map<String, Object> tile = new LinkedHashMap<String, Object>();
        Project project = SessionAccess.project(session, action);
        tile.put("actionNextId", Integer.valueOf(action.getActionNextId()));
        tile.put("description", action.getNextDescription());
        tile.put("projectName", project == null ? "" : project.getProjectName());
        tile.put("projectIcon", project == null || project.getProjectIcon() == null ? "" : project.getProjectIcon().trim());
        tile.put("agentKey", link.getAgentKey());
        tile.put("activity", link.getActivityState());
        tile.put("activityAt", epoch(link.getActivityDate()));
        tile.put("sessionState", link.getSessionState());
        return tile;
    }

    /** Open actions created to follow this one (followsActionNextId), in id order. */
    private List<Map<String, Object>> followers(Session session, WebUser webUser, int workspaceId, int actionNextId) {
        @SuppressWarnings("unchecked")
        List<ActionNext> next = session.createQuery("from ActionNext where followsActionNextId = :id"
                + " and nextActionStatusString in ('R', 'P') order by actionNextId")
                .setParameter("id", Integer.valueOf(actionNextId)).list();
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (ActionNext action : next) {
            if (!SessionAccess.canUse(action, webUser, workspaceId)) {
                continue;
            }
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            map.put("actionNextId", Integer.valueOf(action.getActionNextId()));
            map.put("description", action.getNextDescription());
            list.add(map);
        }
        return list;
    }

    private static Long epoch(Date date) {
        return date == null ? null : Long.valueOf(date.getTime());
    }

    private static void sortBy(List<Map<String, Object>> list, final String key, final boolean newestFirst) {
        Collections.sort(list, new Comparator<Map<String, Object>>() {
            public int compare(Map<String, Object> a, Map<String, Object> b) {
                long x = a.get(key) == null ? 0L : ((Long) a.get(key)).longValue();
                long y = b.get(key) == null ? 0L : ((Long) b.get(key)).longValue();
                return newestFirst ? Long.compare(y, x) : Long.compare(x, y);
            }
        });
    }
}
