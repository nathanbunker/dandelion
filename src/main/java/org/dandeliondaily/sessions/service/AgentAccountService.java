package org.dandeliondaily.sessions.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.AgentAccount;
import org.openimmunizationsoftware.pt.model.BillCode;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.servlet.ClientServlet;

/**
 * Which account (Personal, AIRA, ...) a Claude session runs in. A default, not a gate: the project's
 * own choice, else its bill code's, else Personal. Nothing is ever refused for lack of an account,
 * billable or not. Codex has one account, so it gets none. Callers own the transaction.
 */
public class AgentAccountService {

    public static final String PERSONAL = "personal";
    public static final int MAX_NAME_LENGTH = 60;

    @SuppressWarnings("unchecked")
    public List<AgentAccount> listActive(Session session) {
        return session.createQuery("from AgentAccount where activeFlag = 'Y' order by sortOrder, accountKey").list();
    }

    /** The active account with this key, or null. */
    public AgentAccount findActive(Session session, String accountKey) {
        if (accountKey == null || accountKey.length() == 0) {
            return null;
        }
        AgentAccount account = (AgentAccount) session.get(AgentAccount.class, accountKey);
        return account != null && "Y".equals(account.getActiveFlag()) ? account : null;
    }

    /** The account a new session of this agent on this project gets; null for an agent without accounts. */
    public String accountFor(Session session, Project project, String agentKey) {
        if (!AgentCatalogService.CLAUDE_CODE.equals(agentKey)) {
            return null;
        }
        if (project != null && findActive(session, project.getAgentAccountKey()) != null) {
            return project.getAgentAccountKey();
        }
        return billCodeAccount(session, project);
    }

    /** What the project gets when it makes no choice of its own: its bill code's account, else Personal. */
    public String billCodeAccount(Session session, Project project) {
        BillCode billCode = ClientServlet.resolveBillCode(session, project);
        String key = billCode == null ? null : billCode.getAgentAccountKey();
        return findActive(session, key) != null ? key : PERSONAL;
    }

    /** The account's name, or its key when it is no longer in the list. */
    public String displayName(Session session, String accountKey) {
        if (accountKey == null) {
            return null;
        }
        AgentAccount account = (AgentAccount) session.get(AgentAccount.class, accountKey);
        return account == null ? accountKey : account.getDisplayName();
    }

    /** {accountKey, name} for the PC, or null. */
    public Map<String, Object> toMap(Session session, String accountKey) {
        if (accountKey == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("accountKey", accountKey);
        map.put("name", displayName(session, accountKey));
        return map;
    }

    /** A posted choice: null for "not set", the key when it is a known account. */
    public String validate(Session session, String posted) {
        String key = posted == null ? "" : posted.trim();
        if (key.length() == 0) {
            return null;
        }
        if (findActive(session, key) == null) {
            throw new IllegalArgumentException("Unknown account \"" + key + "\".");
        }
        return key;
    }

    /** Lower-case letters, digits and dashes from a name: "Box House" is "box-house". */
    static String keyFor(String name) {
        String key = name.trim().toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        return key.length() > 30 ? key.substring(0, 30).replaceAll("-$", "") : key;
    }

    /** Adds a named account. */
    public AgentAccount add(Session session, String rawName) {
        String name = rawName == null ? "" : rawName.trim();
        String key = keyFor(name);
        if (key.length() == 0 || name.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Give the account a name of up to " + MAX_NAME_LENGTH + " characters.");
        }
        if (session.get(AgentAccount.class, key) != null) {
            throw new IllegalArgumentException("There is already an account \"" + key + "\".");
        }
        AgentAccount account = new AgentAccount();
        account.setAccountKey(key);
        account.setDisplayName(name);
        account.setActiveFlag("Y");
        account.setSortOrder(listActive(session).size() + 1);
        session.save(account);
        return account;
    }
}
