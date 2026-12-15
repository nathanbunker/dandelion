package org.dandeliondaily.focus.render;

import java.io.PrintWriter;

/**
 * The Agent bar on the Focused Action page, under the switch bar (docs/plans/Attended Agent
 * Sessions.md). Three groups of tiles, each with the action number large so it can be matched to
 * a terminal tab titled "#id · project": Needs you (the agent finished a turn or wants
 * permission), Working, Ready (concurrent actions due today or earlier that aren't running: click
 * one, look at it, then Start it) and Closed (recently completed, with the actions that follow).
 *
 * The page asks FocusedActionServlet?action=agentBar (AgentBarService) on load, then every 10
 * seconds while visible and every minute while hidden, at once when it becomes visible again.
 * Tiles are keyed by action number: new ones slide in, gone ones fade out, and one that changes
 * group leaves one and enters the other. The bar is hidden when every group is empty. A stale tile
 * (no report for hours) has a "Mark ended" button. No browser notifications, on purpose.
 */
public class FocusAgentBarRenderer {

    private static final String SWITCH_URL = "FocusedActionServlet?action=switchAction&completingActionNextId=";

    public void render(PrintWriter out) {
        printStyles(out);
        out.println("  <section id=\"fa-agentbar\" class=\"fa-agentbar\" aria-label=\"Agent sessions\" hidden>");
        group(out, "needs", "Needs you");
        group(out, "working", "Working");
        group(out, "ready", "Ready");
        group(out, "closed", "Closed");
        out.println("  </section>");
        printScript(out);
    }

    private void group(PrintWriter out, String key, String label) {
        out.println("    <div id=\"fa-ab-" + key + "\" class=\"fa-ab-group fa-ab-group-" + key + "\" hidden>");
        out.println("      <span class=\"fa-ab-label\">" + label + "</span>");
        out.println("      <div id=\"fa-ab-" + key + "-tiles\" class=\"fa-ab-tiles\"></div>");
        out.println("    </div>");
    }

    private void printStyles(PrintWriter out) {
        out.println("<style>");
        out.println("  .fa-agentbar { flex: 0 0 auto; display: flex; align-items: stretch; gap: 14px; margin: -2px 50px 8px 0; min-width: 0; overflow-x: auto; scrollbar-width: thin; }");
        out.println("  .fa-agentbar[hidden], .fa-ab-group[hidden] { display: none; }");
        out.println("  .fa-ab-group { display: flex; align-items: center; gap: 6px; min-width: 0; flex: 0 0 auto; }");
        out.println("  .fa-ab-label { writing-mode: vertical-rl; transform: rotate(180deg); font-size: 10px; font-weight: 700; letter-spacing: .06em; text-transform: uppercase; color: var(--fa-fg-6b7d68); }");
        out.println("  .fa-ab-group-needs .fa-ab-label { color: var(--fa-fg-9a5b00); }");
        out.println("  .fa-ab-tiles { display: flex; gap: 6px; }");
        out.println("  .fa-ab-tile { position: relative; display: grid; grid-template-columns: auto minmax(0, 1fr); grid-template-rows: auto auto; column-gap: 8px; align-items: center; width: 230px; box-sizing: border-box; padding: 5px 9px; border: 1px solid var(--fa-bd-ced8cb); border-radius: 8px; background: var(--fa-bg-ffffffd9); color: var(--fa-fg-243b24); text-decoration: none; box-shadow: 0 2px 6px rgba(0,0,0,0.04); transition: opacity .6s; }");
        out.println("  a.fa-ab-tile:hover { border-color: var(--fa-bd-7f9b7f); background: var(--fa-bg-ffffff); }");
        out.println("  .fa-ab-id { grid-row: 1 / span 2; font: 700 17px/1 ui-monospace, Consolas, monospace; color: var(--fa-fg-1f2f1f); }");
        out.println("  .fa-ab-desc { font-size: 13px; font-weight: 600; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }");
        out.println("  .fa-ab-meta { font-size: 11px; color: var(--fa-fg-5b6b58); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }");
        out.println("  .fa-ab-meta a { color: var(--fa-fg-2a6f2a); font-weight: 700; text-decoration: none; }");
        out.println("  .fa-ab-meta a:hover { text-decoration: underline; }");
        out.println("  .fa-ab-group-needs .fa-ab-tile { border-color: var(--fa-bd-e0a640); background: var(--fa-bg-fff6e3); box-shadow: 0 0 0 2px var(--fa-sh-f6d9a0); }");
        out.println("  .fa-ab-group-needs .fa-ab-id { color: var(--fa-fg-8a4f00); }");
        out.println("  .fa-ab-group-working .fa-ab-tile { border-color: var(--fa-bd-b9c8e6); background: var(--fa-bg-f3f6fd); }");
        out.println("  .fa-ab-group-working .fa-ab-meta::before { content: ''; display: inline-block; width: 7px; height: 7px; margin-right: 5px; border-radius: 50%; background: var(--fa-bg-4a72c4); vertical-align: 0; animation: fa-ab-pulse 1.6s ease-in-out infinite; }");
        out.println("  .fa-ab-group-ready .fa-ab-tile { border-style: dashed; border-color: var(--fa-bd-a9bba6); background: var(--fa-bg-fbfdfa); }");
        out.println("  .fa-ab-group-ready .fa-ab-id { color: var(--fa-fg-4a6350); }");
        out.println("  .fa-ab-group-ready .fa-ab-might { font-style: italic; }");
        out.println("  .fa-ab-overdue { color: var(--fa-fg-aa3333); font-weight: 600; }");
        out.println("  .fa-ab-group-closed .fa-ab-tile { width: auto; min-width: 230px; max-width: 380px; border-color: var(--fa-bd-b7d3b2); background: var(--fa-bg-eff7ed); }");
        out.println("  .fa-ab-group-closed .fa-ab-meta { overflow: visible; }");
        out.println("  .fa-ab-group-closed .fa-ab-id { color: var(--fa-fg-2f7a2f); text-decoration: line-through; text-decoration-thickness: 2px; }");
        out.println("  .fa-ab-current { outline: 2px solid var(--fa-bd-2f8c2f); outline-offset: 1px; }");
        out.println("  .fa-ab-stale { opacity: .6; border-style: dashed; }");
        out.println("  .fa-ab-group-working .fa-ab-stale .fa-ab-meta::before { animation: none; background: var(--fa-bg-9aa79a); }");
        out.println("  .fa-ab-end { position: absolute; top: 2px; right: 3px; padding: 0 4px; border: 0; background: transparent; color: var(--fa-fg-7a6a5a); font-size: 13px; line-height: 1; cursor: pointer; }");
        out.println("  .fa-ab-end:hover { color: var(--fa-fg-aa3333); }");
        out.println("  .fa-ab-enter { animation: fa-ab-in .45s ease-out; }");
        out.println("  .fa-ab-leave { animation: fa-ab-out .45s ease-in forwards; pointer-events: none; }");
        out.println("  @keyframes fa-ab-in { from { opacity: 0; transform: translateY(-8px) scale(.94); } to { opacity: 1; transform: none; } }");
        out.println("  @keyframes fa-ab-out { from { opacity: 1; transform: none; } to { opacity: 0; transform: translateY(8px) scale(.9); } }");
        out.println("  @keyframes fa-ab-pulse { 0%, 100% { opacity: 1; } 50% { opacity: .25; } }");
        out.println("  @media (prefers-reduced-motion: reduce) { .fa-ab-enter, .fa-ab-leave, .fa-ab-group-working .fa-ab-meta::before { animation: none; } }");
        out.println("</style>");
    }

    private void printScript(PrintWriter out) {
        out.println("<script>");
        out.println("  var faAgentBar = { timer: null, busy: false, hideTimer: null };");
        out.println("  var FA_AB_SWITCH = '" + SWITCH_URL + "';");
        out.println("  var FA_AB_CLOSED_MS = 30 * 60000;");
        out.println("  function faAbAgent(key) { return key === 'codex' ? 'Codex' : key === 'claude-code' ? 'Claude' : (key || 'Agent'); }");
        out.println("  function faAbAge(ms) {");
        out.println("    var m = Math.floor(Math.max(0, ms) / 60000);");
        out.println("    if (m < 1) { return 'just now'; }");
        out.println("    if (m < 60) { return m + 'm'; }");
        out.println("    var h = Math.floor(m / 60); return h + 'h' + (m % 60 && h < 10 ? ' ' + (m % 60) + 'm' : '');");
        out.println("  }");
        out.println("  function faAbSpan(cls, text) { var s = document.createElement('span'); s.className = cls; if (text != null) { s.textContent = text; } return s; }");
        out.println("  function faAbCurrentId() { return window.faState ? faState.actionNextId : 0; }");
        out.println("  function faAbTile(group, t) {");
        out.println("    var current = t.actionNextId === faAbCurrentId();");
        out.println("    var el = document.createElement(group === 'closed' || current ? 'div' : 'a');");
        out.println("    if (el.tagName === 'A') { el.href = FA_AB_SWITCH + t.actionNextId; }");
        out.println("    el.className = 'fa-ab-tile' + (current ? ' fa-ab-current' : '');");
        out.println("    el.setAttribute('data-id', String(t.actionNextId));");
        out.println("    el.appendChild(faAbSpan('fa-ab-id', '#' + t.actionNextId));");
        out.println("    el.appendChild(faAbSpan('fa-ab-desc', (t.projectIcon ? t.projectIcon + ' ' : '') + (t.description || '')));");
        out.println("    el.appendChild(faAbSpan('fa-ab-meta'));");
        out.println("    return el;");
        out.println("  }");
        out.println("  function faAbUpdate(el, group, t, now) {");
        out.println("    el.title = (t.projectName ? t.projectName + ': ' : '') + (t.description || '') + (el.tagName === 'A' ? '  (click to switch to it)' : '');");
        out.println("    var meta = el.querySelector('.fa-ab-meta'); meta.textContent = '';");
        out.println("    var old = el.querySelector('.fa-ab-end'); if (old) { old.parentNode.removeChild(old); }");
        out.println("    el.classList.toggle('fa-ab-stale', !!t.stale);");
        out.println("    if (group === 'closed') {");
        out.println("      var age = now - (t.closedAt || now);");
        out.println("      el.style.opacity = String(1 - 0.45 * Math.min(1, age / FA_AB_CLOSED_MS));");
        out.println("      meta.appendChild(document.createTextNode((t.cancelled ? 'cancelled ' : 'closed ') + faAbAge(age) + (age >= 60000 ? ' ago' : '')));");
        out.println("      var f = t.followers || [];");
        out.println("      meta.appendChild(document.createTextNode(f.length ? ' \\u2192 ' : ' \\u00b7 nothing new'));");
        out.println("      for (var i = 0; i < f.length; i++) {");
        out.println("        if (i) { meta.appendChild(document.createTextNode(', ')); }");
        out.println("        var a = document.createElement('a'); a.href = FA_AB_SWITCH + f[i].actionNextId; a.textContent = '#' + f[i].actionNextId;");
        out.println("        a.title = f[i].description || ''; meta.appendChild(a);");
        out.println("      }");
        out.println("      return;");
        out.println("    }");
        out.println("    if (group === 'ready') {");
        out.println("      var parts = [];");
        out.println("      if (t.agentKey) { parts.push(faAbAgent(t.agentKey)); }");
        out.println("      if (t.might) { parts.push('might'); }");
        out.println("      if (t.estimateMinutes) { parts.push(t.estimateMinutes + 'm of you'); }");
        out.println("      meta.textContent = parts.length ? parts.join(' \u00b7 ') : 'ready to start';");
        out.println("      if (t.overdueDays > 0) { meta.appendChild(document.createTextNode(' \u00b7 ')); meta.appendChild(faAbSpan('fa-ab-overdue', t.overdueDays === 1 ? 'yesterday' : t.overdueDays + 'd late')); }");
        out.println("      el.classList.toggle('fa-ab-might', !!t.might);");
        out.println("      return;");
        out.println("    }");
        out.println("    var since = faAbAge(now - (t.activityAt || now));");
        out.println("    var text = faAbAgent(t.agentKey) + ' \\u00b7 ';");
        out.println("    if (t.stale) { text += 'no word for ' + since; }");
        out.println("    else { text += (group === 'needs' ? 'waiting ' : 'working ') + since; }");
        out.println("    if (t.sessionState === 'BAILED') { text += ' \\u00b7 bailed'; } else if (t.sessionState === 'PARKED') { text += ' \\u00b7 parked'; }");
        out.println("    meta.textContent = text;");
        out.println("    if (t.stale) {");
        out.println("      var end = document.createElement('button'); end.type = 'button'; end.className = 'fa-ab-end'; end.textContent = '\\u00d7';");
        out.println("      end.title = 'Its window is gone: mark the session ended';");
        out.println("      end.addEventListener('click', function(e) { e.preventDefault(); e.stopPropagation(); faAbMarkEnded(t.actionNextId); });");
        out.println("      el.appendChild(end);");
        out.println("    }");
        out.println("  }");
        out.println("  function faAbGroup(group, list, now) {");
        out.println("    var box = document.getElementById('fa-ab-' + group + '-tiles'); var wrap = document.getElementById('fa-ab-' + group);");
        out.println("    if (!box) { return 0; }");
        out.println("    var existing = {}; var kids = box.children;");
        out.println("    for (var k = 0; k < kids.length; k++) { if (!kids[k].getAttribute('data-leaving')) { existing[kids[k].getAttribute('data-id')] = kids[k]; } }");
        out.println("    var wanted = {};");
        out.println("    for (var i = 0; i < list.length; i++) {");
        out.println("      var t = list[i]; var id = String(t.actionNextId); wanted[id] = true;");
        out.println("      var el = existing[id];");
        out.println("      if (!el) { el = faAbTile(group, t); el.classList.add('fa-ab-enter');");
        out.println("        el.addEventListener('animationend', function() { this.classList.remove('fa-ab-enter'); }); }");
        out.println("      faAbUpdate(el, group, t, now);");
        out.println("      box.appendChild(el);");
        out.println("    }");
        out.println("    var leaving = 0;");
        out.println("    for (var key in existing) {");
        out.println("      if (wanted[key]) { continue; }");
        out.println("      (function(gone) { gone.setAttribute('data-leaving', '1'); gone.classList.remove('fa-ab-enter'); gone.classList.add('fa-ab-leave');");
        out.println("        setTimeout(function() { if (gone.parentNode) { gone.parentNode.removeChild(gone); } faAbTidy(); }, 460); })(existing[key]);");
        out.println("      leaving++;");
        out.println("    }");
        out.println("    if (list.length) { wrap.hidden = false; }");
        out.println("    return list.length + leaving;");
        out.println("  }");
        out.println("  // Hides empty groups, and the bar when nothing is left, once leaving tiles are gone.");
        out.println("  function faAbTidy() {");
        out.println("    var any = false; var groups = ['needs', 'working', 'ready', 'closed'];");
        out.println("    for (var g = 0; g < groups.length; g++) {");
        out.println("      var wrap = document.getElementById('fa-ab-' + groups[g]); var box = document.getElementById('fa-ab-' + groups[g] + '-tiles');");
        out.println("      var has = box && box.children.length > 0; if (wrap) { wrap.hidden = !has; } any = any || has;");
        out.println("    }");
        out.println("    var bar = document.getElementById('fa-agentbar'); if (bar) { bar.hidden = !any; }");
        out.println("  }");
        out.println("  function faAbRender(d) {");
        out.println("    var now = d.serverNow || Date.now();");
        out.println("    var shown = faAbGroup('needs', d.needsYou || [], now) + faAbGroup('working', d.working || [], now)"
                + " + faAbGroup('ready', d.ready || [], now) + faAbGroup('closed', d.closed || [], now);");
        out.println("    var bar = document.getElementById('fa-agentbar'); if (bar && shown) { bar.hidden = false; }");
        out.println("    faAbTidy();");
        out.println("    if (typeof faFitPanels === 'function') { faFitPanels(); }");
        out.println("  }");
        out.println("  function faAbSchedule() { clearTimeout(faAgentBar.timer); faAgentBar.timer = setTimeout(faAbFetch, document.hidden ? 60000 : 10000); }");
        out.println("  function faAbFetch() {");
        out.println("    if (faAgentBar.busy) { return; } faAgentBar.busy = true;");
        out.println("    fetch('FocusedActionServlet?action=agentBar', { credentials: 'same-origin', cache: 'no-store' })");
        out.println("      .then(function(r) { return r.json(); })");
        out.println("      .then(function(d) { if (d && d.success) { faAbRender(d); } })");
        out.println("      .catch(function() { })");
        out.println("      .then(function() { faAgentBar.busy = false; faAbSchedule(); });");
        out.println("  }");
        out.println("  function faAbMarkEnded(id) {");
        out.println("    var body = new URLSearchParams(); body.append('action', 'markSessionEnded'); body.append('actionNextId', String(id));");
        out.println("    fetch('FocusedActionServlet', { method: 'POST', credentials: 'same-origin',");
        out.println("      headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'X-Dandelion-Launch': '1' }, body: body.toString() })");
        out.println("      .catch(function() { }).then(function() { faAgentBar.busy = false; faAbFetch(); });");
        out.println("  }");
        out.println("  document.addEventListener('visibilitychange', function() { if (!document.hidden) { faAbFetch(); } else { faAbSchedule(); } });");
        out.println("  if (document.readyState === 'loading') { document.addEventListener('DOMContentLoaded', faAbFetch); } else { faAbFetch(); }");
        out.println("</script>");
    }
}
