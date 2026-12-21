package org.openimmunizationsoftware.pt.model;

import java.util.Date;

/**
 * A goal of a handful to a few dozen steps inside one project: goal, done when, due date, budget and a changing plan. Kept by EffortService.
 */
public class Effort implements java.io.Serializable {

    private static final long serialVersionUID = 1L;

    private int effortId;
    private int workspaceId;
    private int webUserId;
    private int projectId;
    private String effortName;
    private String goalText;
    private String doneWhenText;
    private Date dueDate;
    private Integer budgetMinutes;
    private String effortStatus;
    private Integer queuePosition;
    private String referenceUrl;
    private String outcomeText;
    private Date createdDate;
    private Date changedDate;
    private Date concludedDate;

    public int getEffortId() {
        return effortId;
    }

    public void setEffortId(int effortId) {
        this.effortId = effortId;
    }

    public int getWorkspaceId() {
        return workspaceId;
    }

    public void setWorkspaceId(int workspaceId) {
        this.workspaceId = workspaceId;
    }

    public int getWebUserId() {
        return webUserId;
    }

    public void setWebUserId(int webUserId) {
        this.webUserId = webUserId;
    }

    public int getProjectId() {
        return projectId;
    }

    public void setProjectId(int projectId) {
        this.projectId = projectId;
    }

    public String getEffortName() {
        return effortName;
    }

    public void setEffortName(String effortName) {
        this.effortName = effortName;
    }

    public String getGoalText() {
        return goalText;
    }

    public void setGoalText(String goalText) {
        this.goalText = goalText;
    }

    public String getDoneWhenText() {
        return doneWhenText;
    }

    public void setDoneWhenText(String doneWhenText) {
        this.doneWhenText = doneWhenText;
    }

    public Date getDueDate() {
        return dueDate;
    }

    public void setDueDate(Date dueDate) {
        this.dueDate = dueDate;
    }

    public Integer getBudgetMinutes() {
        return budgetMinutes;
    }

    public void setBudgetMinutes(Integer budgetMinutes) {
        this.budgetMinutes = budgetMinutes;
    }

    public String getEffortStatus() {
        return effortStatus;
    }

    public void setEffortStatus(String effortStatus) {
        this.effortStatus = effortStatus;
    }

    public Integer getQueuePosition() {
        return queuePosition;
    }

    public void setQueuePosition(Integer queuePosition) {
        this.queuePosition = queuePosition;
    }

    public String getReferenceUrl() {
        return referenceUrl;
    }

    public void setReferenceUrl(String referenceUrl) {
        this.referenceUrl = referenceUrl;
    }

    public String getOutcomeText() {
        return outcomeText;
    }

    public void setOutcomeText(String outcomeText) {
        this.outcomeText = outcomeText;
    }

    public Date getCreatedDate() {
        return createdDate;
    }

    public void setCreatedDate(Date createdDate) {
        this.createdDate = createdDate;
    }

    public Date getChangedDate() {
        return changedDate;
    }

    public void setChangedDate(Date changedDate) {
        this.changedDate = changedDate;
    }

    public Date getConcludedDate() {
        return concludedDate;
    }

    public void setConcludedDate(Date concludedDate) {
        this.concludedDate = concludedDate;
    }
}
