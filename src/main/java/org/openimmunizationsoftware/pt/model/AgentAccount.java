package org.openimmunizationsoftware.pt.model;

import java.io.Serializable;

/**
 * A named account an agent session can run in (Personal, AIRA). Only the key and name are stored
 * here; the PC's config maps the key to a settings folder. Table agent_account (src/db/v5.27.sql).
 */
public class AgentAccount implements Serializable {

    private static final long serialVersionUID = 1L;

    private String accountKey;
    private String displayName;
    private String activeFlag;
    private int sortOrder;

    public String getAccountKey() {
        return accountKey;
    }

    public void setAccountKey(String accountKey) {
        this.accountKey = accountKey;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getActiveFlag() {
        return activeFlag;
    }

    public void setActiveFlag(String activeFlag) {
        this.activeFlag = activeFlag;
    }

    public int getSortOrder() {
        return sortOrder;
    }

    public void setSortOrder(int sortOrder) {
        this.sortOrder = sortOrder;
    }

}
