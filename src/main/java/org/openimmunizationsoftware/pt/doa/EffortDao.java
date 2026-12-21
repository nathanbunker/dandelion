package org.openimmunizationsoftware.pt.doa;

import java.util.Collection;
import java.util.List;

import org.hibernate.Query;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.EffortFollowUp;
import org.openimmunizationsoftware.pt.model.EffortLog;
import org.openimmunizationsoftware.pt.model.EffortStep;

/** Reads and writes for Efforts, their steps, follow-ups and log. Rules live in EffortService. */
public class EffortDao {

    private final Session session;

    public EffortDao(Session session) {
        this.session = session;
    }

    public Effort getById(int effortId) {
        return (Effort) session.get(Effort.class, Integer.valueOf(effortId));
    }

    /**
     * The owner's Efforts in a workspace, optionally for one project and only some statuses:
     * active first, then paused, queued (in queue order), concluded and dropped; newest first within.
     */
    @SuppressWarnings("unchecked")
    public List<Effort> list(int webUserId, int workspaceId, Collection<Integer> projectIds,
            Collection<String> statuses) {
        StringBuilder hql = new StringBuilder(
                "from Effort e where e.webUserId = :webUserId and e.workspaceId = :workspaceId");
        if (projectIds != null && !projectIds.isEmpty()) {
            hql.append(" and e.projectId in (:projectIds)");
        }
        if (statuses != null && !statuses.isEmpty()) {
            hql.append(" and e.effortStatus in (:statuses)");
        }
        hql.append(" order by case e.effortStatus when 'ACTIVE' then 0 when 'PAUSED' then 1 when 'QUEUED' then 2"
                + " when 'CONCLUDED' then 3 else 4 end, e.projectId, e.queuePosition, e.changedDate desc,"
                + " e.effortId desc");
        Query query = session.createQuery(hql.toString());
        query.setInteger("webUserId", webUserId);
        query.setInteger("workspaceId", workspaceId);
        if (projectIds != null && !projectIds.isEmpty()) {
            query.setParameterList("projectIds", projectIds);
        }
        if (statuses != null && !statuses.isEmpty()) {
            query.setParameterList("statuses", statuses);
        }
        return query.list();
    }

    /** A project's queued Efforts for one owner, in queue order. */
    @SuppressWarnings("unchecked")
    public List<Effort> queued(int webUserId, int projectId) {
        Query query = session.createQuery("from Effort e where e.webUserId = :webUserId and e.projectId = :projectId"
                + " and e.effortStatus = 'QUEUED' order by e.queuePosition, e.effortId");
        query.setInteger("webUserId", webUserId);
        query.setInteger("projectId", projectId);
        return query.list();
    }

    /** Every step, dropped ones too, in position order. */
    @SuppressWarnings("unchecked")
    public List<EffortStep> steps(int effortId) {
        Query query = session.createQuery(
                "from EffortStep s where s.effortId = :effortId order by s.position, s.effortStepId");
        query.setInteger("effortId", effortId);
        return query.list();
    }

    @SuppressWarnings("unchecked")
    public List<EffortFollowUp> followUps(int effortId) {
        Query query = session.createQuery(
                "from EffortFollowUp f where f.effortId = :effortId order by f.effortFollowUpId");
        query.setInteger("effortId", effortId);
        return query.list();
    }

    /** The log, newest first, at most {@code limit} lines. */
    @SuppressWarnings("unchecked")
    public List<EffortLog> log(int effortId, int limit) {
        Query query = session.createQuery(
                "from EffortLog l where l.effortId = :effortId order by l.entryDate desc, l.effortLogId desc");
        query.setInteger("effortId", effortId);
        query.setMaxResults(limit);
        return query.list();
    }

    /** The actions that belong to an Effort, oldest first. */
    @SuppressWarnings("unchecked")
    public List<ActionNext> actions(int effortId) {
        Query query = session.createQuery("from ActionNext a where a.effortId = :effortId order by a.actionNextId");
        query.setInteger("effortId", effortId);
        return query.list();
    }

    /** Minutes logged against the Effort's actions: the same bill entries ActionThreadService sums. */
    public int minutesUsed(int effortId) {
        Query query = session.createQuery(
                "select sum(be.billMins) from BillEntry be where be.action.effortId = :effortId");
        query.setInteger("effortId", effortId);
        Object minutes = query.uniqueResult();
        return minutes instanceof Number ? ((Number) minutes).intValue() : 0;
    }

    public void save(Object row) {
        session.save(row);
    }

    public void update(Object row) {
        session.update(row);
    }
}
