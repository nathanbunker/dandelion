package org.openimmunizationsoftware.pt.model;

import java.util.Date;

/**
 * One step of an Effort's plan. position orders all rows; the numbers people see skip dropped steps. Kept by EffortService.
 */
public class EffortStep implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private int effortStepId;
    private int effortId;
    private int position;
    private String stepText;
    private String stepState;
    private String stepKind;
    private Integer actionNextId;
    private Date doneDate;
    private String dropReason;

    public int getEffortStepId() {
        return effortStepId;
    }

    public void setEffortStepId(int effortStepId) {
        this.effortStepId = effortStepId;
    }

    public int getEffortId() {
        return effortId;
    }

    public void setEffortId(int effortId) {
        this.effortId = effortId;
    }

    public int getPosition() {
        return position;
    }

    public void setPosition(int position) {
        this.position = position;
    }

    public String getStepText() {
        return stepText;
    }

    public void setStepText(String stepText) {
        this.stepText = stepText;
    }

    public String getStepState() {
        return stepState;
    }

    public void setStepState(String stepState) {
        this.stepState = stepState;
    }

    public String getStepKind() {
        return stepKind;
    }

    public void setStepKind(String stepKind) {
        this.stepKind = stepKind;
    }

    public Integer getActionNextId() {
        return actionNextId;
    }

    public void setActionNextId(Integer actionNextId) {
        this.actionNextId = actionNextId;
    }

    public Date getDoneDate() {
        return doneDate;
    }

    public void setDoneDate(Date doneDate) {
        this.doneDate = doneDate;
    }

    public String getDropReason() {
        return dropReason;
    }

    public void setDropReason(String dropReason) {
        this.dropReason = dropReason;
    }
}
