package org.openimmunizationsoftware.pt.model;

import java.util.Date;

/**
 * One line of an Effort's log: a step done, split or dropped, a budget change, the outcome. Kept by EffortService.
 */
public class EffortLog implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private int effortLogId;
    private int effortId;
    private Date entryDate;
    private String logKind;
    private String logText;
    private Integer effortStepId;

    public int getEffortLogId() {
        return effortLogId;
    }

    public void setEffortLogId(int effortLogId) {
        this.effortLogId = effortLogId;
    }

    public int getEffortId() {
        return effortId;
    }

    public void setEffortId(int effortId) {
        this.effortId = effortId;
    }

    public Date getEntryDate() {
        return entryDate;
    }

    public void setEntryDate(Date entryDate) {
        this.entryDate = entryDate;
    }

    public String getLogKind() {
        return logKind;
    }

    public void setLogKind(String logKind) {
        this.logKind = logKind;
    }

    public String getLogText() {
        return logText;
    }

    public void setLogText(String logText) {
        this.logText = logText;
    }

    public Integer getEffortStepId() {
        return effortStepId;
    }

    public void setEffortStepId(Integer effortStepId) {
        this.effortStepId = effortStepId;
    }
}
