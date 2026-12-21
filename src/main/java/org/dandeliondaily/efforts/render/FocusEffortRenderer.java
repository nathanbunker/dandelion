package org.dandeliondaily.efforts.render;

import java.io.PrintWriter;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.dandeliondaily.efforts.service.EffortJson;
import org.dandeliondaily.efforts.service.EffortPlan;
import org.dandeliondaily.efforts.service.EffortService;
import org.dandeliondaily.shared.service.ActionThreadService;
import org.hibernate.Session;
import org.openimmunizationsoftware.pt.model.ActionNext;
import org.openimmunizationsoftware.pt.model.Effort;
import org.openimmunizationsoftware.pt.model.EffortFollowUp;
import org.openimmunizationsoftware.pt.model.EffortLog;
import org.openimmunizationsoftware.pt.model.EffortStep;
import org.openimmunizationsoftware.pt.model.WebUser;

/**
 * The Effort on the Focused Action page (docs/plans/Efforts and Lanes.md, Phase 3): a row in the
 * context strip and its drawer. When the current action is a step of an Effort, the row shows the
 * step, what's left and the budget, and the drawer holds the goal, "done when", due date, budget,
 * the steps (done ones folded, the current one marked, then Conclude), follow-ups and the log.
 * Small edits are made in the drawer (reword or move a step, add a follow-up, change the due date
 * or budget) through EffortServlet, which calls EffortService like MCP update_effort; larger plan
 * changes are left to an agent. When the action continues a thread but isn't in an Effort, the
 * row offers "Make it an Effort". Uses the page's drawer pattern (faOpenDrawer, faCloseDrawer).
 */
public class FocusEffortRenderer {

    public static final String DRAWER_ID = "fa-effort-drawer";
    private static final int LOG_LINES = 12;
    private static final DateTimeFormatter DUE = DateTimeFormatter.ofPattern("EEE MMM d");

    private final EffortService effortService = new EffortService();

    /** What the row and drawer show; build it once per page with {@link #load}. */
    public static class Data {
        ActionNext action;
        EffortService.View view;
        List<EffortLog> log;
        LocalDate today;
        /** Earlier steps of the action's thread, when it can be made an Effort; else 0. */
        int offerSteps;

        public boolean isShown() {
            return view != null || offerSteps > 0;
        }
    }

    public Data load(Session session, WebUser webUser, int workspaceId, ActionNext action,
            ActionThreadService.Thread history) {
        Data data = new Data();
        data.action = action;
        data.today = webUser.getLocalDateToday();
        if (action == null || action.isTemplate()) {
            return data;
        }
        Effort effort = action.getEffortId() == null ? null
                : effortService.find(session, webUser, workspaceId, action.getEffortId().intValue());
        if (effort != null) {
            data.view = effortService.read(session, effort);
            data.log = effortService.log(session, effort, LOG_LINES);
        } else if (action.getEffortId() == null && action.getTemplateActionNextId() == null && history != null
                && !history.isEmpty()) {
            // Offer it only when it can work: no earlier step already belongs to an Effort.
            boolean free = true;
            for (ActionThreadService.Step step : history.getSteps()) {
                ActionNext earlier = (ActionNext) session.get(ActionNext.class, Integer.valueOf(step.getActionNextId()));
                if (earlier != null && earlier.getEffortId() != null) {
                    free = false;
                }
            }
            data.offerSteps = free ? history.getSteps().size() : 0;
        }
        return data;
    }

    // ---- the context-strip row ----

    public void renderPanel(PrintWriter out, Data data) {
        if (data == null || !data.isShown()) {
            return;
        }
        out.println("          <section class=\"fa-panel fa-panel-effort\">");
        String label;
        if (data.view == null) {
            label = "Effort";
        } else {
            int toGoal = data.view.getPlan().stepsToGoal();
            String due = dueText(data.view.getEffort(), data.today);
            label = "Effort <span>(" + (toGoal == 0 ? "Conclude next" : toGoal + " to goal") + ")</span>"
                    + "<span class=\"fa-eff-head-meta" + (data.view.isBudgetWarning() ? " fa-eff-warn" : "") + "\">"
                    + esc(EffortJson.budgetText(data.view)) + (due.length() == 0 ? "" : " &middot; " + esc(due)) + "</span>";
        }
        out.println("            <button type=\"button\" class=\"fa-strip-row fa-panel-head\" data-drawer=\"" + DRAWER_ID
                + "\" title=\"The goal this step is for\" onclick=\"faOpenDrawer('" + DRAWER_ID + "')\">");
        out.println("              <span class=\"fa-strip-label\">" + label + "</span>");
        out.println("              <span class=\"fa-strip-chevron\">&rsaquo;</span>");
        out.println("            </button>");
        out.println("            <div class=\"fa-panel-body fa-panel-list\">");
        if (data.view == null) {
            item(out, 0, "", "This work continues " + data.offerSteps + " earlier step"
                    + (data.offerSteps == 1 ? "" : "s") + ". Make it an Effort?", "");
        } else {
            Effort effort = data.view.getEffort();
            EffortPlan plan = data.view.getPlan();
            EffortStep mine = mine(data);
            item(out, 0, "", effort.getEffortName(), mine == null ? "" : "step " + plan.number(mine) + " of "
                    + plan.visible().size());
            List<EffortStep> next = plan.upcoming(1);
            if (!next.isEmpty()) {
                item(out, 1, "Next", EffortPlan.KIND_CONCLUDE.equals(next.get(0).getStepKind()) ? "Conclude"
                        : next.get(0).getStepText(), "");
            }
        }
        out.println("            </div>");
        out.println("          </section>");
    }

    private static void item(PrintWriter out, int priority, String when, String main, String meta) {
        item(out, priority, when, main, meta, false);
    }

    private static void item(PrintWriter out, int priority, String when, String main, String meta, boolean warn) {
        out.println("              <div class=\"fa-panel-item" + (warn ? " fa-eff-warn" : "") + "\" data-fit-priority=\""
                + priority + "\" onclick=\"faOpenDrawer('" + DRAWER_ID + "')\">"
                + (when.length() == 0 ? "" : "<span class=\"fa-panel-when\">" + esc(when) + "</span>")
                + "<span class=\"fa-panel-main\">" + esc(main) + "</span>"
                + (meta.length() == 0 ? "" : "<span class=\"fa-panel-meta\">" + esc(meta) + "</span>") + "</div>");
    }

    // ---- the drawer ----

    public void renderDrawer(PrintWriter out, Data data) {
        if (data == null || !data.isShown()) {
            return;
        }
        String title = data.view == null ? "Make it an Effort" : "Effort: " + data.view.getEffort().getEffortName();
        out.println("      <aside id=\"" + DRAWER_ID + "\" class=\"fa-drawer\" aria-label=\"Effort\" aria-hidden=\"true\""
                + (data.view == null ? "" : " data-effort-id=\"" + data.view.getEffort().getEffortId()
                        + "\" data-as-of=\"" + esc(EffortJson.asOf(data.view.getEffort())) + "\"") + ">");
        out.println("        <div class=\"fa-drawer-head\">");
        out.println("          <h2 class=\"fa-section-title\">" + esc(title) + "</h2>");
        out.println("          <span id=\"fa-eff-status\" class=\"fa-notes-status\" role=\"status\"></span>");
        out.println("          <button type=\"button\" class=\"fa-modal-close\" title=\"Close (Esc)\" onclick=\"faCloseDrawer()\">&times;</button>");
        out.println("        </div>");
        out.println("        <div class=\"fa-drawer-body fa-eff-body\">");
        if (data.view == null) {
            renderOffer(out, data);
        } else {
            renderEffort(out, data);
        }
        out.println("        </div>");
        out.println("        <div class=\"fa-drawer-foot fa-eff-hint\">"
                + (data.view == null ? "The earlier steps become done steps and this action the current one. Add the "
                        + "steps still to come here or with an agent."
                        : "Bigger plan changes (add, split or drop steps) are easiest with an agent (update_effort).")
                + "</div>");
        out.println("      </aside>");
    }

    private void renderOffer(PrintWriter out, Data data) {
        String name = data.action.getNextDescription();
        out.println("          <form class=\"fa-eff-create\" onsubmit=\"return faEffCreate(event, "
                + data.action.getActionNextId() + ")\">");
        out.println("            <label>Name<input type=\"text\" name=\"name\" required maxlength=\""
                + EffortService.MAX_NAME + "\" value=\"" + esc(name == null ? "" : name) + "\"></label>");
        out.println("            <label>Goal<textarea name=\"goal\" rows=\"2\" placeholder=\"What this work is for\"></textarea></label>");
        out.println("            <label>Done when<textarea name=\"doneWhen\" rows=\"2\" placeholder=\"A condition you can check\"></textarea></label>");
        out.println("            <div class=\"fa-eff-pair\"><label>Due<input type=\"date\" name=\"dueDate\"></label>");
        if (data.action.isBillable()) {
            out.println("            <label>Budget (minutes)<input type=\"number\" name=\"budgetMinutes\" min=\"0\" step=\"15\"></label>");
        }
        out.println("            </div>");
        out.println("            <label>Steps still to come, one per line (optional)<textarea name=\"steps\" rows=\"4\"></textarea></label>");
        out.println("            <button type=\"submit\" class=\"fa-small-btn fa-eff-primary\">Make it an Effort</button>");
        out.println("          </form>");
    }

    private void renderEffort(PrintWriter out, Data data) {
        Effort effort = data.view.getEffort();
        EffortPlan plan = data.view.getPlan();
        EffortStep mine = mine(data);
        if (effort.getGoalText() != null) {
            out.println("          <div class=\"fa-eff-line\"><b>Goal</b> " + esc(effort.getGoalText()) + "</div>");
        }
        out.println("          <div class=\"fa-eff-line\"><b>Done when</b> "
                + esc(effort.getDoneWhenText() == null ? "not set" : effort.getDoneWhenText()) + "</div>");
        if (EffortService.STATUS_PAUSED.equals(effort.getEffortStatus())) {
            out.println("          <div class=\"fa-eff-line fa-eff-warn\">Paused</div>");
        }

        // Due date and budget.
        LocalDate due = EffortJson.toLocalDate(effort.getDueDate());
        out.println("          <div class=\"fa-eff-pair\">");
        out.println("            <label>Due<input type=\"date\" id=\"faEffDue\" value=\"" + (due == null ? "" : due)
                + "\" data-initial=\"" + (due == null ? "" : due) + "\"></label>");
        if (data.action.isBillable()) {
            out.println("            <label>Budget (minutes)<input type=\"number\" id=\"faEffBudget\" min=\"0\" step=\"15\" value=\""
                    + (effort.getBudgetMinutes() == null ? "" : effort.getBudgetMinutes()) + "\" data-initial=\""
                    + (effort.getBudgetMinutes() == null ? "" : effort.getBudgetMinutes()) + "\"></label>");
        }
        out.println("            <button type=\"button\" class=\"fa-small-btn\" onclick=\"faEffSaveFields()\">Save</button>");
        out.println("          </div>");
        out.println("          <div class=\"fa-eff-line" + (data.view.isBudgetWarning() ? " fa-eff-warn" : "") + "\">"
                + esc(EffortJson.budgetText(data.view)) + (dueText(effort, data.today).length() == 0 ? ""
                        : " &middot; " + esc(dueText(effort, data.today))) + "</div>");

        // Steps: done and dropped ones folded, then the rest in order with Conclude last.
        out.println("          <h3 class=\"fa-eff-h\">Steps <span>(" + plan.stepsToGoal() + " to goal)</span></h3>");
        int folded = 0;
        StringBuilder done = new StringBuilder();
        for (EffortStep step : plan.getSteps()) {
            boolean isDone = EffortPlan.STATE_DONE.equals(step.getStepState());
            boolean dropped = EffortPlan.STATE_DROPPED.equals(step.getStepState());
            if (isDone || dropped) {
                folded++;
                done.append("<li class=\"").append(dropped ? "fa-eff-dropped" : "fa-eff-done").append("\">")
                        .append(dropped ? "" : plan.number(step) + ". ").append(esc(step.getStepText()))
                        .append(dropped ? " <span class=\"fa-eff-tag\">dropped" + (step.getDropReason() == null ? ""
                                : ": " + esc(step.getDropReason())) + "</span>" : "")
                        .append("</li>");
            }
        }
        if (folded > 0) {
            out.println("          <details class=\"fa-eff-folded\"><summary>" + folded + " done or dropped</summary><ol class=\"fa-eff-steps\">"
                    + done + "</ol></details>");
        }
        out.println("          <ol class=\"fa-eff-steps\">");
        List<EffortStep> visible = plan.visible();
        for (int i = 0; i < visible.size(); i++) {
            EffortStep step = visible.get(i);
            if (EffortPlan.STATE_DONE.equals(step.getStepState())) {
                continue;
            }
            boolean conclude = EffortPlan.KIND_CONCLUDE.equals(step.getStepKind());
            boolean current = EffortPlan.STATE_CURRENT.equals(step.getStepState());
            int number = plan.number(step).intValue();
            boolean canUp = !conclude && i > 0 && !EffortPlan.STATE_DONE.equals(visible.get(i - 1).getStepState());
            boolean canDown = !conclude && i + 1 < visible.size()
                    && !EffortPlan.KIND_CONCLUDE.equals(visible.get(i + 1).getStepKind());
            out.println("            <li class=\"fa-eff-step" + (current ? " fa-eff-current" : "") + (conclude ? " fa-eff-conclude" : "")
                    + "\" data-step-id=\"" + step.getEffortStepId() + "\" data-number=\"" + number + "\">");
            out.println("              <span class=\"fa-eff-num\">" + number + ".</span>"
                    + "<span class=\"fa-eff-text\">" + esc(conclude ? "Conclude" : step.getStepText()) + "</span>"
                    + (step == mine ? " <span class=\"fa-eff-tag\">this action</span>"
                            : current ? " <span class=\"fa-eff-tag\">current</span>" : ""));
            if (!conclude) {
                out.println("              <span class=\"fa-eff-tools\">"
                        + (canUp ? "<button type=\"button\" title=\"Move up\" onclick=\"faEffMove(this, -1)\">&uarr;</button>" : "")
                        + (canDown ? "<button type=\"button\" title=\"Move down\" onclick=\"faEffMove(this, 1)\">&darr;</button>" : "")
                        + "<button type=\"button\" title=\"Reword\" onclick=\"faEffReword(this)\">&#9998;</button></span>");
            }
            out.println("            </li>");
        }
        out.println("          </ol>");

        // Follow-ups.
        int open = data.view.getOpenFollowUps();
        out.println("          <h3 class=\"fa-eff-h\">Follow-ups <span>(" + open + " open)</span></h3>");
        out.println("          <ul class=\"fa-eff-followups\">");
        for (EffortFollowUp followUp : data.view.getFollowUps()) {
            boolean isOpen = EffortService.FOLLOW_UP_OPEN.equals(followUp.getDisposition());
            out.println("            <li" + (isOpen ? "" : " class=\"fa-eff-done\"") + ">" + esc(followUp.getFollowUpText())
                    + (isOpen ? "" : " <span class=\"fa-eff-tag\">" + esc(followUp.getDisposition().toLowerCase()) + "</span>")
                    + "</li>");
        }
        out.println("          </ul>");
        out.println("          <input type=\"text\" id=\"faEffFollowUp\" class=\"fa-eff-add\" placeholder=\"Add a follow-up (not a step) and press Enter\""
                + " onkeydown=\"if (event.key === 'Enter') { event.preventDefault(); faEffAddFollowUp(); }\">");
        out.println("          <p class=\"fa-eff-hint\">Follow-ups are settled at Conclude.</p>");

        // Log.
        if (data.log != null && !data.log.isEmpty()) {
            out.println("          <details class=\"fa-eff-folded\"><summary>Log</summary><ul class=\"fa-eff-log\">");
            for (EffortLog line : data.log) {
                LocalDate when = EffortJson.toLocalDate(line.getEntryDate());
                out.println("            <li><span class=\"fa-eff-tag\">" + (when == null ? "" : when.format(DateTimeFormatter.ofPattern("MMM d")))
                        + "</span> " + esc(line.getLogText()) + "</li>");
            }
            out.println("          </ul></details>");
        }
    }

    // ---- script and styles (once per page) ----

    public void renderScript(PrintWriter out, Data data) {
        if (data == null || !data.isShown()) {
            return;
        }
        out.println("<script>");
        out.println("  function faEffStatus(text, isError) { var el = document.getElementById('fa-eff-status'); if (!el) { return; }"
                + " el.textContent = text; el.classList.toggle('fa-notes-status-error', !!isError); }");
        out.println("  function faEffPost(fields) {");
        out.println("    var params = new URLSearchParams(); for (var k in fields) { if (fields[k] !== null && fields[k] !== undefined) { params.append(k, fields[k]); } }");
        out.println("    return fetch('EffortServlet', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: params.toString() })");
        out.println("      .then(function(r) { return r.json(); });");
        out.println("  }");
        out.println("  // Saved: reload the page (its numbers and asOf come from the server) and reopen the drawer.");
        out.println("  function faEffDone(data) {");
        out.println("    if (!data || !data.success) { faEffStatus((data && data.message) || 'Not saved.', true); return; }");
        out.println("    try { sessionStorage.setItem('faReopenDrawer', '" + DRAWER_ID + "'); } catch (e) { }");
        out.println("    window.location.href = 'FocusedActionServlet';");
        out.println("  }");
        out.println("  function faEffApply(ops) {");
        out.println("    var drawer = document.getElementById('" + DRAWER_ID + "');");
        out.println("    faEffStatus('Saving...');");
        out.println("    faEffPost({ action: 'apply', effortId: drawer.getAttribute('data-effort-id'), asOf: drawer.getAttribute('data-as-of'),"
                + " operations: JSON.stringify(ops) }).then(faEffDone, function() { faEffStatus('Not saved.', true); });");
        out.println("  }");
        out.println("  function faEffStep(el) { var li = el.closest('li'); return { id: parseInt(li.getAttribute('data-step-id'), 10),"
                + " number: parseInt(li.getAttribute('data-number'), 10), li: li }; }");
        out.println("  function faEffMove(el, by) { var s = faEffStep(el); faEffApply([{ op: 'move_step', stepId: s.id, position: s.number + by }]); }");
        out.println("  function faEffReword(el) {");
        out.println("    var s = faEffStep(el); var span = s.li.querySelector('.fa-eff-text'); if (span.querySelector('input')) { return; }");
        out.println("    var old = span.textContent; var input = document.createElement('input'); input.type = 'text'; input.value = old; input.className = 'fa-eff-add';");
        out.println("    span.textContent = ''; span.appendChild(input); input.focus(); input.select();");
        out.println("    input.addEventListener('keydown', function(e) {");
        out.println("      if (e.key === 'Enter') { e.preventDefault(); if (input.value.trim() && input.value.trim() !== old) { faEffApply([{ op: 'reword_step', stepId: s.id, text: input.value.trim() }]); } else { span.textContent = old; } }");
        out.println("      if (e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); span.textContent = old; }");
        out.println("    });");
        out.println("  }");
        out.println("  function faEffAddFollowUp() { var box = document.getElementById('faEffFollowUp'); var text = box.value.trim();"
                + " if (text) { faEffApply([{ op: 'add_follow_up', text: text }]); } }");
        out.println("  function faEffSaveFields() {");
        out.println("    var op = { op: 'set' }, changed = false; var due = document.getElementById('faEffDue');");
        out.println("    if (due.value !== due.getAttribute('data-initial')) { op.dueDate = due.value; changed = true; }");
        out.println("    var budget = document.getElementById('faEffBudget');");
        out.println("    if (budget && budget.value !== budget.getAttribute('data-initial')) { op.budgetMinutes = budget.value === '' ? 0 : budget.value; changed = true; }");
        out.println("    if (!changed) { faEffStatus('Nothing changed.'); return; }");
        out.println("    faEffApply([op]);");
        out.println("  }");
        out.println("  function faEffCreate(event, actionNextId) {");
        out.println("    event.preventDefault(); var f = event.target; faEffStatus('Saving...');");
        out.println("    faEffPost({ action: 'create', fromActionNextId: actionNextId, name: f.name.value, goal: f.goal.value, doneWhen: f.doneWhen.value,"
                + " dueDate: f.dueDate.value, budgetMinutes: f.budgetMinutes ? f.budgetMinutes.value : '' }).then(function(data) {");
        out.println("      if (!data || !data.success) { faEffDone(data); return; }");
        out.println("      var steps = f.steps.value.split(/\\r?\\n/).map(function(t) { return t.trim(); }).filter(function(t) { return t; });");
        out.println("      if (!steps.length) { faEffDone(data); return; }");
        out.println("      faEffPost({ action: 'apply', effortId: data.effortId, asOf: data.asOf,"
                + " operations: JSON.stringify(steps.map(function(t) { return { op: 'add_step', text: t }; })) }).then(faEffDone);");
        out.println("    }, function() { faEffStatus('Not saved.', true); });");
        out.println("    return false;");
        out.println("  }");
        out.println("  window.addEventListener('load', function() {");
        out.println("    var id = null; try { id = sessionStorage.getItem('faReopenDrawer'); sessionStorage.removeItem('faReopenDrawer'); } catch (e) { }");
        out.println("    if (id === '" + DRAWER_ID + "' && document.getElementById(id) && typeof faOpenDrawer === 'function') { faOpenDrawer(id); }");
        out.println("  });");
        out.println("</script>");
    }

    public void printStyles(PrintWriter out) {
        // The row is a short summary: it takes its own height, not an equal share of the strip.
        out.println("  .fa-panel.fa-panel-effort { flex: 0 1 auto; min-height: 52px; }");
        out.println("  .fa-eff-head-meta { font-size: 12px; font-weight: 400; color: var(--fa-fg-8a968a); margin-right: 6px; white-space: nowrap; }");
        out.println("  .fa-eff-warn, .fa-eff-warn .fa-panel-main { color: #a86a00; }");
        out.println("  .fa-eff-body { font-size: 13.5px; }");
        out.println("  .fa-eff-line { margin: 4px 0; } .fa-eff-line b { font-weight: 600; margin-right: 4px; }");
        out.println("  .fa-eff-pair { display: flex; gap: 8px; align-items: flex-end; flex-wrap: wrap; margin: 8px 0 4px; }");
        out.println("  .fa-eff-pair label, .fa-eff-create label { display: flex; flex-direction: column; font-size: 12px; font-weight: 600; gap: 2px; }");
        out.println("  .fa-eff-create label { margin-bottom: 8px; } .fa-eff-create input, .fa-eff-create textarea { font: inherit; font-weight: 400; }");
        out.println("  .fa-eff-pair input { width: 140px; }");
        out.println("  .fa-eff-h { font-size: 13px; margin: 14px 0 4px; } .fa-eff-h span { font-weight: 400; color: var(--fa-fg-8a968a); }");
        out.println("  .fa-eff-steps { list-style: none; padding: 0; margin: 0; }");
        out.println("  .fa-eff-step { display: flex; align-items: baseline; gap: 6px; padding: 3px 4px; border-radius: 6px; }");
        out.println("  .fa-eff-step:hover { background: rgba(0,0,0,0.04); }");
        out.println("  .fa-eff-current { background: rgba(120,160,110,0.16); font-weight: 600; }");
        out.println("  .fa-eff-conclude .fa-eff-text { font-style: italic; }");
        out.println("  .fa-eff-num { min-width: 1.6em; color: var(--fa-fg-8a968a); } .fa-eff-text { flex: 1; }");
        out.println("  .fa-eff-tools { visibility: hidden; white-space: nowrap; } .fa-eff-step:hover .fa-eff-tools { visibility: visible; }");
        out.println("  .fa-eff-tools button { border: none; background: none; cursor: pointer; padding: 0 3px; color: inherit; }");
        out.println("  .fa-eff-tag { font-size: 11px; font-weight: 400; color: var(--fa-fg-8a968a); }");
        out.println("  .fa-eff-done, .fa-eff-dropped { color: var(--fa-fg-8a968a); } .fa-eff-dropped { text-decoration: line-through; }");
        out.println("  .fa-eff-folded { margin: 4px 0; } .fa-eff-folded summary { cursor: pointer; color: var(--fa-fg-8a968a); }");
        out.println("  .fa-eff-folded li { padding: 1px 4px; }");
        out.println("  .fa-eff-followups { margin: 0 0 6px; padding-left: 18px; }");
        out.println("  .fa-eff-add { width: 100%; box-sizing: border-box; font: inherit; }");
        out.println("  .fa-eff-hint { font-size: 12px; color: var(--fa-fg-8a968a); }");
        out.println("  .fa-eff-log { list-style: none; padding: 0; margin: 4px 0; font-size: 12.5px; }");
        out.println("  .fa-eff-primary { font-weight: 600; }");
    }

    // ---- helpers ----

    private static EffortStep mine(Data data) {
        if (data.action.getEffortStepId() == null) {
            return null;
        }
        return data.view.getPlan().find(data.action.getEffortStepId().intValue());
    }

    static String dueText(Effort effort, LocalDate today) {
        LocalDate due = EffortJson.toLocalDate(effort.getDueDate());
        if (due == null) {
            return "";
        }
        long days = ChronoUnit.DAYS.between(today, due);
        String when = days == 0 ? "due today" : days == 1 ? "due tomorrow" : days < 0 ? (-days) + "d overdue"
                : "due " + due.format(DUE);
        return when;
    }

    static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
