package org.openimmunizationsoftware.pt.manager;

import org.dandeliondaily.shared.service.ActionBlockerService;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.WebUser;

/** Kept for the older servlets; the rules live in {@link ActionBlockerService}. */
public class ProjectActionBlockerManager {

    private static final ActionBlockerService BLOCKERS = new ActionBlockerService();

    private ProjectActionBlockerManager() {
        // utility class
    }

    /**
     * The blocker was completed or cancelled: actions whose last blocker it was come back today.
     * Returns the most important one, or null.
     */
    public static ActionNext unblockActionsBlockedBy(Session dataSession, WebUser webUser,
            ActionNext blockerAction) {
        if (dataSession == null || webUser == null) {
            return null;
        }
        return BLOCKERS.actionClosed(dataSession, webUser, blockerAction);
    }
}
