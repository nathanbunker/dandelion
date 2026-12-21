package org.openimmunizationsoftware.pt.model;

import java.util.Date;

/**
 * Something an Effort turned up that isn't a step toward its goal; settled at Conclude. Kept by EffortService.
 */
public class EffortFollowUp implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private int effortFollowUpId;
    private int effortId;
    private String followUpText;
    private String disposition;
    private Integer targetId;
    private Date createdDate;

    public int getEffortFollowUpId() {
        return effortFollowUpId;
    }

    public void setEffortFollowUpId(int effortFollowUpId) {
        this.effortFollowUpId = effortFollowUpId;
    }

    public int getEffortId() {
        return effortId;
    }

    public void setEffortId(int effortId) {
        this.effortId = effortId;
    }

    public String getFollowUpText() {
        return followUpText;
    }

    public void setFollowUpText(String followUpText) {
        this.followUpText = followUpText;
    }

    public String getDisposition() {
        return disposition;
    }

    public void setDisposition(String disposition) {
        this.disposition = disposition;
    }

    public Integer getTargetId() {
        return targetId;
    }

    public void setTargetId(Integer targetId) {
        this.targetId = targetId;
    }

    public Date getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Date createdDate) {
        this.createdDate = createdDate;
    }
}
