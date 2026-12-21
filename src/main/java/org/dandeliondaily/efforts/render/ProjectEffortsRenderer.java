package org.dandeliondaily.efforts.render;

import java.io.PrintWriter;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

import org.dandeliondaily.efforts.service.EffortJson;
import org.dandeliondaily.efforts.service.EffortPlan;
import org.dandeliondaily.efforts.service.EffortService;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.EffortStep;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * The project page's Efforts section (docs/plans/Efforts and Lanes.md, Phase 3): running Efforts
 * with their step and budget, the queue in order (drag to reorder, saved through EffortServlet as
 * queue_position, as MCP update_effort does), and Efforts concluded in the last 30 days with their
 * outcome. Shows nothing when the project has no Efforts.
 */
public class ProjectEffortsRenderer {

    public static final int CONCLUDED_DAYS = 30;

    private final EffortService effortService = new EffortService();

    public void render(PrintWriter out, Session session, WebUser webUser, int workspaceId, int projectId) {
        List<Integer> projects = Collections.singletonList(Integer.valueOf(projectId));
        List<EffortService.View> running = effortService.list(session, webUser, workspaceId, projects,
                Arrays.asList(EffortService.STATUS_ACTIVE, EffortService.STATUS_PAUSED));
        List<EffortService.View> queued = effortService.list(session, webUser, workspaceId, projects,
                Collections.singletonList(EffortService.STATUS_QUEUED));
        LocalDate today = webUser.getLocalDateToday();
        List<EffortService.View> concluded = new ArrayList<EffortService.View>();
        for (EffortService.View view : effortService.list(session, webUser, workspaceId, projects,
                Collections.singletonList(EffortService.STATUS_CONCLUDED))) {
            LocalDate when = EffortJson.toLocalDate(view.getEffort().getConcludedDate());
            if (when != null && !when.isBefore(today.minusDays(CONCLUDED_DAYS))) {
                concluded.add(view);
            }
        }
        if (running.isEmpty() && queued.isEmpty() && concluded.isEmpty()) {
            return;
        }
        Collections.sort(queued, new Comparator<EffortService.View>() {
            public int compare(EffortService.View a, EffortService.View b) {
                return position(a) - position(b);
            }
        });

        printStyles(out);
        out.println("<table class=\"boxed-fill pe-efforts\">");
        out.println("  <tr><th class=\"title\" colspan=\"4\">Efforts <span id=\"peStatus\" class=\"pe-status\"></span></th></tr>");
        if (!running.isEmpty()) {
            out.println("  <tr class=\"boxed\"><th class=\"boxed\">Running</th><th class=\"boxed\">Step</th>"
                    + "<th class=\"boxed\">Time</th><th class=\"boxed\">Due</th></tr>");
            for (EffortService.View view : running) {
                Effort effort = view.getEffort();
                EffortPlan plan = view.getPlan();
                EffortStep current = plan.current();
                String step = current == null ? "no current step"
                        : "step " + plan.number(current) + " of " + plan.visible().size() + ": " + current.getStepText();
                out.println("  <tr class=\"boxed\"><td class=\"boxed\"><b>" + FocusEffortRenderer.esc(effort.getEffortName())
                        + "</b>" + (EffortService.STATUS_PAUSED.equals(effort.getEffortStatus()) ? " <i>(paused)</i>" : "")
                        + (effort.getGoalText() == null ? "" : "<div class=\"pe-sub\">" + FocusEffortRenderer.esc(effort.getGoalText())
                                + "</div>")
                        + "</td><td class=\"boxed\">" + plan.stepsToGoal() + " to goal<div class=\"pe-sub\">"
                        + FocusEffortRenderer.esc(step) + "</div></td><td class=\"boxed"
                        + (view.isBudgetWarning() ? " pe-warn" : "") + "\">" + FocusEffortRenderer.esc(EffortJson.budgetText(view))
                        + "</td><td class=\"boxed\">" + FocusEffortRenderer.esc(FocusEffortRenderer.dueText(effort, today))
                        + "</td></tr>");
            }
        }
        if (!queued.isEmpty()) {
            out.println("  <tr class=\"boxed\"><th class=\"boxed\" colspan=\"4\">Queued <span class=\"pe-sub\">(drag to "
                    + "reorder; when a running Effort concludes, close-out offers the first one)</span></th></tr>");
            out.println("  <tr class=\"boxed\"><td class=\"boxed\" colspan=\"4\"><ol id=\"peQueue\" class=\"pe-queue\">");
            for (EffortService.View view : queued) {
                Effort effort = view.getEffort();
                out.println("    <li draggable=\"true\" data-effort-id=\"" + effort.getEffortId() + "\" data-as-of=\""
                        + FocusEffortRenderer.esc(EffortJson.asOf(effort)) + "\"><span class=\"pe-grip\">&#8942;&#8942;</span> <b>"
                        + FocusEffortRenderer.esc(effort.getEffortName()) + "</b> <span class=\"pe-sub\">"
                        + view.getPlan().stepsToGoal() + " steps" + (effort.getBudgetMinutes() == null ? ""
                                : " &middot; " + EffortService.minutesText(effort.getBudgetMinutes()))
                        + (FocusEffortRenderer.dueText(effort, today).length() == 0 ? ""
                                : " &middot; " + FocusEffortRenderer.esc(FocusEffortRenderer.dueText(effort, today)))
                        + "</span></li>");
            }
            out.println("  </ol></td></tr>");
        }
        if (!concluded.isEmpty()) {
            out.println("  <tr class=\"boxed\"><th class=\"boxed\" colspan=\"4\">Concluded in the last " + CONCLUDED_DAYS
                    + " days</th></tr>");
            for (EffortService.View view : concluded) {
                Effort effort = view.getEffort();
                LocalDate when = EffortJson.toLocalDate(effort.getConcludedDate());
                out.println("  <tr class=\"boxed\"><td class=\"boxed\">" + FocusEffortRenderer.esc(effort.getEffortName())
                        + "</td><td class=\"boxed\" colspan=\"2\">" + FocusEffortRenderer.esc(effort.getOutcomeText())
                        + "</td><td class=\"boxed\">" + when + "<div class=\"pe-sub\">"
                        + FocusEffortRenderer.esc(EffortJson.budgetText(view)) + "</div></td></tr>");
            }
        }
        out.println("</table>");
        out.println("<br/>");
        if (!queued.isEmpty()) {
            renderQueueScript(out);
        }
    }

    private static int position(EffortService.View view) {
        Integer position = view.getEffort().getQueuePosition();
        return position == null ? Integer.MAX_VALUE : position.intValue();
    }

    private void renderQueueScript(PrintWriter out) {
        out.println("<script>");
        out.println("(function() {");
        out.println("  var list = document.getElementById('peQueue'); if (!list) { return; } var dragged = null;");
        out.println("  list.addEventListener('dragstart', function(e) { dragged = e.target.closest('li'); dragged.classList.add('pe-dragging');"
                + " e.dataTransfer.effectAllowed = 'move'; });");
        out.println("  list.addEventListener('dragover', function(e) { e.preventDefault(); var over = e.target.closest('li');"
                + " if (!over || over === dragged) { return; } var r = over.getBoundingClientRect();"
                + " list.insertBefore(dragged, (e.clientY - r.top) > r.height / 2 ? over.nextSibling : over); });");
        out.println("  list.addEventListener('dragend', function() {");
        out.println("    if (!dragged) { return; } dragged.classList.remove('pe-dragging');");
        out.println("    var items = Array.prototype.slice.call(list.children); var position = items.indexOf(dragged) + 1;");
        out.println("    var status = document.getElementById('peStatus'); status.textContent = 'Saving...';");
        out.println("    var params = new URLSearchParams({ action: 'apply', effortId: dragged.getAttribute('data-effort-id'),"
                + " asOf: dragged.getAttribute('data-as-of'), operations: JSON.stringify([{ op: 'queue_position', position: position }]) });");
        out.println("    fetch('EffortServlet', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },"
                + " body: params.toString() }).then(function(r) { return r.json(); }).then(function(data) {");
        out.println("      if (data && data.success) { window.location.reload(); } else { status.textContent = (data && data.message) || 'Not saved.'; }");
        out.println("    }, function() { status.textContent = 'Not saved.'; });");
        out.println("    dragged = null;");
        out.println("  });");
        out.println("})();");
        out.println("</script>");
    }

    private void printStyles(PrintWriter out) {
        out.println("<style>");
        out.println(".pe-sub { font-size: 12px; color: #66765f; font-weight: 400; } .pe-warn { color: #a86a00; }");
        out.println(".pe-status { font-size: 12px; font-weight: 400; margin-left: 8px; }");
        out.println(".pe-queue { margin: 4px 0; padding-left: 24px; } .pe-queue li { padding: 4px 6px; margin: 2px 0; border: 1px solid #d8e0d6;"
                + " border-radius: 6px; background: #fbfcfa; cursor: grab; } .pe-grip { color: #9aa79a; } .pe-dragging { opacity: 0.5; }");
        out.println("</style>");
    }
}
