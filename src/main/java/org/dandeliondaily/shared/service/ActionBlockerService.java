package org.dandeliondaily.shared.service;

import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.hibernate.Query;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.ActionNextBlocker;
import org.openimmunizationsoftware.pt.model.ProjectNextActionStatus;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * "Waits on": an action blocked by one or more other actions. A blocked action has no scheduled
 * date, so it stays off the day; when its last blocker is completed or cancelled it comes back
 * today. Links live in action_next_blocker. Every path that blocks, unblocks or reports blocking
 * (the dashboard, the phone, the mobile pages, close-out and the MCP) goes through here.
 *
 * <p>A linked-project action is one action recorded on several projects, so blocking it blocks
 * each of its twins, and completing any twin of a blocker counts for all of them.
 */
public class ActionBlockerService {

    /** Most actions one action can wait on. */
    public static final int MAX_BLOCKERS = 10;

    // ---- reads ----

    /** Ids of the actions this one waits on, in id order. */
    @SuppressWarnings("unchecked")
    public List<Integer> blockerIds(Session session, int blockedActionNextId) {
        Query query = session.createQuery("select x.blockerActionNextId from ActionNextBlocker x "
                + "where x.blockedActionNextId = :id order by x.blockerActionNextId");
        query.setInteger("id", blockedActionNextId);
        return new ArrayList<Integer>((List<Integer>) query.list());
    }

    /** The actions this one waits on, in id order. */
    @SuppressWarnings("unchecked")
    public List<ActionNext> blockersOf(Session session, ActionNext blocked) {
        Query query = session.createQuery("select a from ActionNext a, ActionNextBlocker x "
                + "where x.blockedActionNextId = :id and a.actionNextId = x.blockerActionNextId "
                + "order by a.actionNextId");
        query.setInteger("id", blocked.getActionNextId());
        return query.list();
    }

    public boolean isBlocked(Session session, ActionNext action) {
        Query query = session.createQuery(
                "select count(*) from ActionNextBlocker x where x.blockedActionNextId = :id");
        query.setInteger("id", action.getActionNextId());
        Number count = (Number) query.uniqueResult();
        return count != null && count.intValue() > 0;
    }

    /** The actions that wait on this one (whatever else they wait on), most important first. */
    @SuppressWarnings("unchecked")
    public List<ActionNext> waitingOn(Session session, ActionNext blocker) {
        Query query = session.createQuery("select a from ActionNext a, ActionNextBlocker x "
                + "where x.blockerActionNextId = :id and a.actionNextId = x.blockedActionNextId "
                + "order by a.priorityLevel desc, a.nextChangeDate asc, a.actionNextId asc");
        query.setInteger("id", blocker.getActionNextId());
        return query.list();
    }

    /** True when an open action waits on this one. */
    public boolean blocksOpenAction(Session session, ActionNext blocker) {
        Query query = session.createQuery("select count(*) from ActionNext a, ActionNextBlocker x "
                + "where x.blockerActionNextId = :id and a.actionNextId = x.blockedActionNextId "
                + "and a.nextActionStatusString in (:open)");
        query.setInteger("id", blocker.getActionNextId());
        query.setParameterList("open", OPEN_STATUSES);
        Number count = (Number) query.uniqueResult();
        return count != null && count.intValue() > 0;
    }

    /**
     * Preview: the open actions that closing all of {@code closing} would bring back, because every
     * action they wait on is in that set. Linked twins of {@code closing} should already be in it.
     */
    public List<ActionNext> wouldUnblock(Session session, Collection<ActionNext> closing) {
        Set<Integer> closingIds = ids(closing);
        Map<Integer, ActionNext> result = new LinkedHashMap<Integer, ActionNext>();
        for (ActionNext blocker : closing) {
            for (ActionNext waiting : waitingOn(session, blocker)) {
                Integer id = Integer.valueOf(waiting.getActionNextId());
                if (result.containsKey(id) || closingIds.contains(id) || !isOpen(waiting)) {
                    continue;
                }
                if (closingIds.containsAll(blockerIds(session, waiting.getActionNextId()))) {
                    result.put(id, waiting);
                }
            }
        }
        List<ActionNext> list = new ArrayList<ActionNext>(result.values());
        Collections.sort(list, (a, b) -> Integer.compare(a.getActionNextId(), b.getActionNextId()));
        return list;
    }

    // ---- validation ----

    /**
     * Why {@code blocker} can't be something an action waits on, or null when it can: it must be an
     * open action in the workspace, not a template root, and not the action itself or its twin.
     *
     * @param blockedTwinIds the blocked action and its linked twins; empty for a new action
     */
    public String blockerError(ActionNext blocker, int blockerId, int workspaceId, Set<Integer> blockedTwinIds) {
        if (blocker == null || blocker.getWorkspaceId() == null || blocker.getWorkspaceId().intValue() != workspaceId) {
            return "Blocker #" + blockerId + " not found.";
        }
        if (blockedTwinIds.contains(Integer.valueOf(blocker.getActionNextId()))) {
            return "An action can't wait on itself (#" + blockerId + ").";
        }
        if (blocker.isTemplate()) {
            return "Blocker #" + blockerId + " is a template root; pick one of its open occurrences.";
        }
        if (!isOpen(blocker)) {
            return "Blocker #" + blockerId + " is not open (status " + blocker.getNextActionStatusString()
                    + "); an action can only wait on open work.";
        }
        return null;
    }

    /**
     * Why making {@code blockedIds} wait on {@code blockerIds} would make a loop (A waits on B, B
     * waits on A), or null. {@code pendingEdges} holds links not yet written (blocked id to blocker
     * ids), such as earlier changes in the same batch; it replaces what is stored for those ids.
     */
    public String cycleError(Session session, Collection<Integer> blockedIds, Collection<Integer> blockerIds,
            Map<Integer, Set<Integer>> pendingEdges) {
        Set<Integer> targets = new HashSet<Integer>(blockedIds);
        Set<Integer> seen = new HashSet<Integer>();
        Deque<Integer> queue = new ArrayDeque<Integer>(blockerIds);
        while (!queue.isEmpty()) {
            Integer next = queue.poll();
            if (targets.contains(next)) {
                return "That would make a loop: #" + next + " already waits, directly or through other actions, "
                        + "on the action being blocked.";
            }
            if (!seen.add(next)) {
                continue;
            }
            Collection<Integer> onward = pendingEdges != null && pendingEdges.containsKey(next)
                    ? pendingEdges.get(next) : blockerIds(session, next.intValue());
            queue.addAll(onward);
        }
        return null;
    }

    // ---- writes ----

    /**
     * Makes the action (and its linked twins) wait on {@code blockers} as well as anything it already
     * waits on, and takes it off its day. The caller validates the blockers.
     */
    public void block(Session session, ActionNext blocked, Collection<ActionNext> blockers, Date now) {
        for (ActionNext twin : SharedActionSiblings.resolve(session, blocked)) {
            Set<Integer> existing = new HashSet<Integer>(blockerIds(session, twin.getActionNextId()));
            for (ActionNext blocker : blockers) {
                if (existing.add(Integer.valueOf(blocker.getActionNextId()))) {
                    insert(session, twin.getActionNextId(), blocker.getActionNextId(), now);
                }
            }
            park(session, twin, now);
        }
    }

    /**
     * Replaces what the action (and its linked twins) waits on. A non-empty list takes it off its
     * day; an empty list clears its blockers and, if it had any, puts it on {@code returnDay}.
     */
    public void setBlockers(Session session, ActionNext blocked, Collection<ActionNext> blockers,
            LocalDate returnDay, Date now) {
        Set<Integer> wanted = ids(blockers);
        for (ActionNext twin : SharedActionSiblings.resolve(session, blocked)) {
            List<Integer> existing = blockerIds(session, twin.getActionNextId());
            boolean hadBlockers = !existing.isEmpty();
            Query delete = session.createQuery(
                    "delete from ActionNextBlocker where blockedActionNextId = :id");
            delete.setInteger("id", twin.getActionNextId());
            delete.executeUpdate();
            for (Integer blockerId : wanted) {
                insert(session, twin.getActionNextId(), blockerId.intValue(), now);
            }
            if (!wanted.isEmpty()) {
                park(session, twin, now);
            } else if (hadBlockers) {
                twin.setNextActionDate(java.sql.Date.valueOf(returnDay));
                twin.setNextChangeDate(now);
                session.update(twin);
            }
        }
    }

    /**
     * Restores exactly the blockers an undo recorded, for this one action only, without touching
     * its date (the undo restores that itself).
     */
    public void restoreBlockers(Session session, ActionNext blocked, Collection<Integer> blockerIds, Date now) {
        Query delete = session.createQuery("delete from ActionNextBlocker where blockedActionNextId = :id");
        delete.setInteger("id", blocked.getActionNextId());
        delete.executeUpdate();
        if (blockerIds != null) {
            for (Integer blockerId : new LinkedHashSet<Integer>(blockerIds)) {
                insert(session, blocked.getActionNextId(), blockerId.intValue(), now);
            }
        }
    }

    /**
     * Call when an action is completed or cancelled: it stops blocking anything, and an action
     * whose last blocker this was comes back today. The closed action's own blockers go too.
     * Returns the most important action brought back, or null.
     */
    public ActionNext actionClosed(Session session, WebUser webUser, ActionNext closed) {
        if (closed == null || closed.getActionNextId() <= 0) {
            return null;
        }
        List<ActionNext> waiting = waitingOn(session, closed);
        Query delete = session.createQuery("delete from ActionNextBlocker where blockerActionNextId = :id "
                + "or blockedActionNextId = :id");
        delete.setInteger("id", closed.getActionNextId());
        delete.executeUpdate();
        Date today = java.sql.Date.valueOf(webUser.getLocalDateToday());
        ActionNext first = null;
        for (ActionNext action : waiting) {
            if (!isOpen(action) || isBlocked(session, action)) {
                continue;
            }
            action.setNextActionDate(today);
            action.setNextChangeDate(new Date());
            session.update(action);
            if (first == null) {
                first = action;
            }
        }
        return first;
    }

    /**
     * Split: what waited on {@code original} now waits on every one of its replacements instead,
     * so it comes back only when all of them are done.
     */
    public void transfer(Session session, ActionNext original, Collection<ActionNext> replacements, Date now) {
        for (ActionNext waiting : waitingOn(session, original)) {
            Set<Integer> existing = new HashSet<Integer>(blockerIds(session, waiting.getActionNextId()));
            for (ActionNext replacement : replacements) {
                if (existing.add(Integer.valueOf(replacement.getActionNextId()))) {
                    insert(session, waiting.getActionNextId(), replacement.getActionNextId(), now);
                }
            }
        }
        Query delete = session.createQuery("delete from ActionNextBlocker where blockerActionNextId = :id "
                + "or blockedActionNextId = :id");
        delete.setInteger("id", original.getActionNextId());
        delete.executeUpdate();
    }

    // ---- helpers ----

    private static final List<String> OPEN_STATUSES = java.util.Arrays.asList(
            ProjectNextActionStatus.READY.getId(), ProjectNextActionStatus.PROPOSED.getId());

    public static boolean isOpen(ActionNext action) {
        return action != null && OPEN_STATUSES.contains(action.getNextActionStatusString());
    }

    private static void park(Session session, ActionNext action, Date now) {
        action.setNextActionDate(null);
        action.setNextChangeDate(now);
        session.update(action);
    }

    private static void insert(Session session, int blockedId, int blockerId, Date now) {
        ActionNextBlocker row = new ActionNextBlocker();
        row.setBlockedActionNextId(blockedId);
        row.setBlockerActionNextId(blockerId);
        row.setCreatedDate(now);
        session.save(row);
    }

    private static Set<Integer> ids(Collection<ActionNext> actions) {
        Set<Integer> ids = new LinkedHashSet<Integer>();
        for (ActionNext action : actions) {
            ids.add(Integer.valueOf(action.getActionNextId()));
        }
        return ids;
    }

    /** Pending links for {@link #cycleError}: blocked id to its blocker ids. */
    public static Map<Integer, Set<Integer>> newEdgeMap() {
        return new HashMap<Integer, Set<Integer>>();
    }
}
