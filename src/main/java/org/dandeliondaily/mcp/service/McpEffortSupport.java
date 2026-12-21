package org.dandeliondaily.mcp.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.dandeliondaily.efforts.service.EffortJson;
import org.dandeliondaily.efforts.service.EffortService;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.WebUser;

/** The Efforts list the context reads (get_project_context, get_planning_context) carry. */
public final class McpEffortSupport {

    private static final EffortService SERVICE = new EffortService();

    private McpEffortSupport() {
    }

    /** The user's active, paused and queued Efforts, optionally for some projects, as summaries. */
    public static List<Map<String, Object>> efforts(Session session, WebUser webUser, int workspaceId,
            List<Integer> projectIds) {
        LocalDate today = LocalDate.now(webUser.getZoneId());
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (EffortService.View view : SERVICE.list(session, webUser, workspaceId, projectIds,
                EffortService.OPEN_STATUSES)) {
            list.add(EffortJson.summary(view, today));
        }
        return list;
    }
}
