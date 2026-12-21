package org.dandeliondaily.servlet;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.dandeliondaily.efforts.service.EffortJson;
import org.dandeliondaily.efforts.service.EffortService;
import org.dandeliondaily.mcp.service.McpActionContextSupport;
import org.hibernate.Session;
import org.hibernate.Transaction;
import org.openimmunizationsoftware.pt.AppReq;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.WebUser;
import org.openimmunizationsoftware.pt.servlet.ClientServlet;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Small Effort edits from the web pages (the Focused page's Effort drawer and the project page's
 * Efforts section), through the same EffortService as MCP update_effort. POST only; answers JSON
 * {success, message, asOf}.
 * <ul>
 * <li>action=apply: effortId, asOf (the Effort's, from the page), operations (a JSON array of
 * update_effort operations: op, stepId, text, position, reason, dueDate ("" clears),
 * budgetMinutes (0 clears)). Refused when the Effort changed since the page was built.</li>
 * <li>action=create: fromActionNextId (make it from that action's thread) or projectId, name,
 * goal, doneWhen, dueDate, budgetMinutes.</li>
 * </ul>
 */
public class EffortServlet extends ClientServlet {

    private static final long serialVersionUID = 1L;

    private final EffortService service = new EffortService();
    private final ObjectMapper mapper = new ObjectMapper();

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        AppReq appReq = new AppReq(request, response);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        try {
            if (appReq.isLoggedOut()) {
                result.put("success", Boolean.FALSE);
                result.put("message", "Sign in again.");
                write(response, result);
                return;
            }
            Session session = appReq.getDataSession();
            WebUser webUser = appReq.getWebUser();
            int workspaceId = appReq.getActiveWorkspaceId() == null ? 0 : appReq.getActiveWorkspaceId().intValue();
            String action = n(request.getParameter("action"));
            Transaction tx = session.beginTransaction();
            try {
                java.util.Date now = McpActionContextSupport.truncatedNow();
                Effort effort;
                if ("create".equals(action)) {
                    effort = service.create(session, webUser, workspaceId, createRequest(request), now);
                    result.put("message", "Effort created.");
                } else if ("apply".equals(action)) {
                    effort = service.require(session, webUser, workspaceId, parseInt(request.getParameter("effortId")));
                    String asOf = n(request.getParameter("asOf"));
                    String current = EffortJson.asOf(effort);
                    if (!asOf.equals(current)) {
                        throw new IllegalArgumentException("This Effort changed since the page was loaded. "
                                + "Reload the page and try again.");
                    }
                    List<String> written = service.apply(session, webUser, workspaceId, effort,
                            operations(request.getParameter("operations")), now);
                    result.put("message", written.isEmpty() ? "Saved." : String.join(" ", written));
                } else {
                    throw new IllegalArgumentException("Unknown action.");
                }
                session.flush();
                tx.commit();
                result.put("success", Boolean.TRUE);
                result.put("effortId", Integer.valueOf(effort.getEffortId()));
                result.put("asOf", EffortJson.asOf(effort));
            } catch (IllegalArgumentException refused) {
                if (tx.isActive()) {
                    tx.rollback();
                }
                result.put("success", Boolean.FALSE);
                result.put("message", refused.getMessage());
            } catch (RuntimeException failed) {
                if (tx.isActive()) {
                    tx.rollback();
                }
                failed.printStackTrace();
                result.put("success", Boolean.FALSE);
                result.put("message", "Nothing was saved: " + failed.getMessage());
            }
            write(response, result);
        } finally {
            appReq.close();
        }
    }

    private void write(HttpServletResponse response, Map<String, Object> result) throws IOException {
        response.setContentType("application/json; charset=UTF-8");
        response.getWriter().write(mapper.writeValueAsString(result));
    }

    private EffortService.CreateRequest createRequest(HttpServletRequest request) {
        EffortService.CreateRequest create = new EffortService.CreateRequest();
        int from = parseInt(request.getParameter("fromActionNextId"));
        int projectId = parseInt(request.getParameter("projectId"));
        create.fromActionNextId = from > 0 ? Integer.valueOf(from) : null;
        create.projectId = projectId > 0 ? Integer.valueOf(projectId) : null;
        create.name = request.getParameter("name");
        create.goal = request.getParameter("goal");
        create.doneWhen = request.getParameter("doneWhen");
        create.dueDate = date(request.getParameter("dueDate"));
        int budget = parseInt(request.getParameter("budgetMinutes"));
        create.budgetMinutes = budget > 0 ? Integer.valueOf(budget) : null;
        String status = n(request.getParameter("status")).trim();
        create.status = status.length() == 0 ? null : status;
        return create;
    }

    /** The operations JSON: the update_effort shape, limited to the fields the pages send. */
    List<EffortService.Operation> operations(String json) {
        JsonNode array;
        try {
            array = mapper.readTree(json == null ? "[]" : json);
        } catch (Exception e) {
            throw new IllegalArgumentException("The edit couldn't be read.");
        }
        if (array == null || !array.isArray()) {
            throw new IllegalArgumentException("The edit couldn't be read.");
        }
        List<EffortService.Operation> operations = new ArrayList<EffortService.Operation>();
        for (JsonNode node : array) {
            EffortService.Operation op = new EffortService.Operation();
            op.op = text(node, "op");
            op.stepId = integer(node, "stepId");
            op.text = text(node, "text");
            op.position = integer(node, "position");
            op.reason = text(node, "reason");
            if (node.has("dueDate")) {
                String due = n(text(node, "dueDate")).trim();
                if (due.length() == 0) {
                    op.clearDueDate = true;
                } else {
                    op.dueDate = date(due);
                }
            }
            op.budgetMinutes = integer(node, "budgetMinutes");
            op.status = text(node, "status");
            operations.add(op);
        }
        return operations;
    }

    private static String text(JsonNode node, String field) {
        return node.hasNonNull(field) ? node.get(field).asText() : null;
    }

    private static Integer integer(JsonNode node, String field) {
        if (!node.hasNonNull(field)) {
            return null;
        }
        String value = node.get(field).asText().trim();
        if (value.length() == 0) {
            return null;
        }
        try {
            return Integer.valueOf(Integer.parseInt(value));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("\"" + field + "\" must be a whole number.");
        }
    }

    private static LocalDate date(String value) {
        String text = n(value).trim();
        if (text.length() == 0) {
            return null;
        }
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("Dates are yyyy-mm-dd.");
        }
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(n(value).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
