package org.openimmunizationsoftware.pt.model;

import java.util.Date;

/** One of the three work projects picked for a day's lanes (slots 2-4). Kept by LaneService. */
public class DayLane implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private int dayLaneId;
    private int webUserId;
    private int workspaceId;
    private Date laneDate;
    private int slot;
    private int projectId;

    public int getDayLaneId() {
        return dayLaneId;
    }

    public void setDayLaneId(int dayLaneId) {
        this.dayLaneId = dayLaneId;
    }

    public int getWebUserId() {
        return webUserId;
    }

    public void setWebUserId(int webUserId) {
        this.webUserId = webUserId;
    }

    public int getWorkspaceId() {
        return workspaceId;
    }

    public void setWorkspaceId(int workspaceId) {
        this.workspaceId = workspaceId;
    }

    public Date getLaneDate() {
        return laneDate;
    }

    public void setLaneDate(Date laneDate) {
        this.laneDate = laneDate;
    }

    public int getSlot() {
        return slot;
    }

    public void setSlot(int slot) {
        this.slot = slot;
    }

    public int getProjectId() {
        return projectId;
    }

    public void setProjectId(int projectId) {
        this.projectId = projectId;
    }
}
