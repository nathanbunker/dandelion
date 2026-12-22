package org.dandeliondaily.lanes.render;

import java.io.PrintWriter;
import java.util.Map;

import org.dandeliondaily.lanes.service.LaneService;
import org.openimmunizationsoftware.pt.AppReq;
import org.openimmunizationsoftware.pt.SoftwareVersion;
import org.openimmunizationsoftware.pt.model.ActionNext;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Lanes on the Focused page (docs/plans/Efforts and Lanes.md, phase 4): row 1 (the five lanes) in
 * the top bar where the switch bar was, row 2 (the selected lane's actions) under it where the
 * Agent bar was, and the Today's lanes drawer in the left column. The markup is empty boxes that
 * js/focus-lanes.js fills from the lanes printed here (LaneService.build) and then reads again from
 * LaneServlet, so the page and the refresh draw the same way.
 */
public class FocusLanesRenderer {

    public static final String DRAWER_ID = "fa-lanes-drawer";

    private final LaneService service = new LaneService();
    private final ObjectMapper mapper = new ObjectMapper();

    /** Row 1, inside the top bar. */
    public void renderLanes(PrintWriter out) {
        out.println("  <link rel=\"stylesheet\" type=\"text/css\" href=\"css/focus-lanes.css?v=" + version() + "\" />");
        out.println("  <nav id=\"fa-lanes\" class=\"fa-lanes\" aria-label=\"Today's lanes (Alt+1 to Alt+5)\"></nav>");
    }

    /** Row 2, under the top bar, with the lanes now and the script that draws them. */
    public void renderRow(PrintWriter out, AppReq appReq, ActionNext current) {
        out.println("  <section id=\"fa-lane-row\" class=\"fa-lane-row\" aria-label=\"This lane's actions\"></section>");
        out.println("<script>window.faLanesInitial = " + initialJson(appReq, current) + ";</script>");
        out.println("<script src=\"js/focus-lanes.js?v=" + version() + "\"></script>");
    }

    /** The Today's lanes drawer, in the left column with the other drawers. */
    public void renderDrawer(PrintWriter out) {
        out.println("      <aside id=\"" + DRAWER_ID + "\" class=\"fa-drawer\" aria-label=\"Today's lanes\" aria-hidden=\"true\">");
        out.println("        <div class=\"fa-drawer-head\">");
        out.println("          <h2 class=\"fa-section-title\">Today's lanes</h2>");
        out.println("          <span id=\"fa-ld-status\" class=\"fa-notes-status\" role=\"status\"></span>");
        out.println("          <button type=\"button\" class=\"fa-modal-close\" title=\"Close (Esc)\" onclick=\"faCloseDrawer()\">&times;</button>");
        out.println("        </div>");
        out.println("        <div id=\"fa-ld-body\" class=\"fa-drawer-body fa-ld-body\"></div>");
        out.println("        <div class=\"fa-drawer-foot fa-ld-hint\">Lanes 2 to 4 are work projects picked for the day;"
                + " each day starts with the last day's picks. Alt+1 to Alt+5 choose a lane.</div>");
        out.println("      </aside>");
    }

    private String initialJson(AppReq appReq, ActionNext current) {
        try {
            int workspaceId = appReq.getActiveWorkspaceId() == null ? 0 : appReq.getActiveWorkspaceId().intValue();
            Map<String, Object> lanes = service.build(appReq.getDataSession(), appReq.getWebUser(), workspaceId,
                    new java.util.Date(), current == null ? 0 : current.getActionNextId());
            return mapper.writeValueAsString(lanes).replace("</", "<\\/");
        } catch (Exception e) {
            // The page still works; the script reads the lanes from LaneServlet instead.
            e.printStackTrace();
            return "null";
        }
    }

    private static String version() {
        return SoftwareVersion.VERSION.replaceAll("[^0-9A-Za-z.\\-]", "");
    }
}
