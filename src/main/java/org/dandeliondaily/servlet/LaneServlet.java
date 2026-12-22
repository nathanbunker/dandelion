package org.dandeliondaily.servlet;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.dandeliondaily.lanes.service.LaneService;
import org.dandeliondaily.mcp.service.McpActionContextSupport;
import org.hibernate.Session;
import org.hibernate.Transaction;
import org.openimmunizationsoftware.pt.AppReq;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Project;
import org.openimmunizationsoftware.pt.model.WebUser;
import org.openimmunizationsoftware.pt.servlet.ClientServlet;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The Focused page's lanes (LaneService), as JSON.
 * <ul>
 * <li>GET: the lanes now, for the page's refresh (every 10 seconds while it is visible). With
 * projects=1, also the projects a lane can be picked from.</li>
 * <li>POST action=pick: slot (2-4), projectId (0 clears). Answers the lanes.</li>
 * <li>POST action=startStep: effortId. Brings the Effort's current step to today (making its
 * action if it has none) and answers actionNextId to switch to.</li>
 * <li>POST action=startQueued: projectId. Starts the project's next queued Effort at its first
 * step; answers actionNextId.</li>
 * </ul>
 */
public class LaneServlet extends ClientServlet {

    private static final long serialVersionUID = 1L;

    private final LaneService service = new LaneService();
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        AppReq appReq = new AppReq(request, response);
        try {
            if (appReq.isLoggedOut()) {
                write(response, refused("Sign in again."));
                return;
            }
            Map<String, Object> result = lanes(appReq);
            if ("1".equals(request.getParameter("projects"))) {
                result.put("projects", projects(appReq));
            }
            write(response, result);
        } catch (RuntimeException failed) {
            failed.printStackTrace();
            write(response, refused("The lanes couldn't be read: " + failed.getMessage()));
        } finally {
            appReq.close();
        }
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        AppReq appReq = new AppReq(request, response);
        try {
            if (appReq.isLoggedOut()) {
                write(response, refused("Sign in again."));
                return;
            }
            Session session = appReq.getDataSession();
            WebUser webUser = appReq.getWebUser();
            int workspaceId = workspaceId(appReq);
            String action = n(request.getParameter("action"));
            Map<String, Object> result;
            Transaction tx = session.beginTransaction();
            try {
                java.util.Date now = McpActionContextSupport.truncatedNow();
                ActionNext started = null;
                if ("pick".equals(action)) {
                    service.pick(session, webUser, workspaceId, parseInt(request.getParameter("slot")),
                            parseInt(request.getParameter("projectId")));
                } else if ("startStep".equals(action)) {
                    started = service.startStep(session, webUser, workspaceId,
                            parseInt(request.getParameter("effortId")), now);
                } else if ("startQueued".equals(action)) {
                    started = service.startNextQueued(session, webUser, workspaceId,
                            parseInt(request.getParameter("projectId")), now);
                } else {
                    throw new IllegalArgumentException("Unknown action.");
                }
                session.flush();
                tx.commit();
                result = lanes(appReq);
                if (started != null) {
                    result.put("actionNextId", Integer.valueOf(started.getActionNextId()));
                }
            } catch (IllegalArgumentException refused) {
                if (tx.isActive()) {
                    tx.rollback();
                }
                result = refused(refused.getMessage());
            } catch (RuntimeException failed) {
                if (tx.isActive()) {
                    tx.rollback();
                }
                failed.printStackTrace();
                result = refused("Nothing was saved: " + failed.getMessage());
            }
            write(response, result);
        } finally {
            appReq.close();
        }
    }

    private Map<String, Object> lanes(AppReq appReq) {
        ActionNext current = appReq.getCompletingAction();
        return service.build(appReq.getDataSession(), appReq.getWebUser(), workspaceId(appReq),
                new java.util.Date(), current == null ? 0 : current.getActionNextId());
    }

    private List<Map<String, Object>> projects(AppReq appReq) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (Project project : service.pickableProjects(appReq.getDataSession(), workspaceId(appReq))) {
            Map<String, Object> map = new LinkedHashMap<String, Object>();
            map.put("projectId", Integer.valueOf(project.getProjectId()));
            map.put("projectName", project.getProjectName());
            map.put("projectIcon", project.getProjectIcon() == null ? "" : project.getProjectIcon().trim());
            list.add(map);
        }
        return list;
    }

    private static int workspaceId(AppReq appReq) {
        return appReq.getActiveWorkspaceId() == null ? 0 : appReq.getActiveWorkspaceId().intValue();
    }

    private static Map<String, Object> refused(String message) {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("success", Boolean.FALSE);
        result.put("message", message);
        return result;
    }

    private void write(HttpServletResponse response, Map<String, Object> result) throws IOException {
        response.setContentType("application/json; charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write(mapper.writeValueAsString(result));
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(n(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
