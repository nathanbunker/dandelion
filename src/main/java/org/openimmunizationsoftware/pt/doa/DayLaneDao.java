package org.openimmunizationsoftware.pt.doa;

import java.util.Date;
import java.util.List;

import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.DayLane;

/** Reads and writes the day's lane picks. Rules live in LaneService. */
public class DayLaneDao {

    private final Session session;

    public DayLaneDao(Session session) {
        this.session = session;
    }

    /** The picks stored for exactly this day, by slot. */
    @SuppressWarnings("unchecked")
    public List<DayLane> forDay(int webUserId, int workspaceId, Date day) {
        return session.createQuery("from DayLane where webUserId = :u and workspaceId = :w and laneDate = :d"
                + " order by slot")
                .setInteger("u", webUserId).setInteger("w", workspaceId).setDate("d", day).list();
    }

    /** The last day before this one that has picks, or null. */
    public Date lastDayBefore(int webUserId, int workspaceId, Date day) {
        return (Date) session.createQuery("select max(laneDate) from DayLane where webUserId = :u"
                + " and workspaceId = :w and laneDate < :d")
                .setInteger("u", webUserId).setInteger("w", workspaceId).setDate("d", day).uniqueResult();
    }

    public void save(DayLane lane) {
        session.saveOrUpdate(lane);
    }

    public void delete(DayLane lane) {
        session.delete(lane);
    }
}
