package org.openimmunizationsoftware.pt.model;

import java.util.Date;

/**
 * One "waits on" link: the blocked action stays off the day until every one of its blockers
 * is completed or cancelled. Managed by ActionBlockerService.
 */
public class ActionNextBlocker implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private int actionNextBlockerId;
    private int blockedActionNextId;
    private int blockerActionNextId;
    private Date createdDate;

    public int getActionNextBlockerId() {
        return actionNextBlockerId;
    }

    public void setActionNextBlockerId(int actionNextBlockerId) {
        this.actionNextBlockerId = actionNextBlockerId;
    }

    public int getBlockedActionNextId() {
        return blockedActionNextId;
    }

    public void setBlockedActionNextId(int blockedActionNextId) {
        this.blockedActionNextId = blockedActionNextId;
    }

    public int getBlockerActionNextId() {
        return blockerActionNextId;
    }

    public void setBlockerActionNextId(int blockerActionNextId) {
        this.blockerActionNextId = blockerActionNextId;
    }

    public Date getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Date createdDate) {
        this.createdDate = createdDate;
    }
}
