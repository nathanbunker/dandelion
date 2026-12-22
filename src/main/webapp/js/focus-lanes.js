/*
 * Lanes on the Focused page (docs/plans/Efforts and Lanes.md, phase 4). Row 1 (#fa-lanes) has the
 * five lanes, keys Alt+1..5: Work hygiene, the three projects picked for the day, Other. Row 2
 * (#fa-lane-row) shows the selected lane's actions; clicking one switches to it (and moves a
 * running clock with it), as the switch bar did. The Today's lanes drawer (#fa-lanes-drawer) picks
 * the projects and starts an Effort's step or the next queued Effort.
 *
 * Data comes from LaneServlet (LaneService): first window.faLanesInitial from the page, then a
 * fresh read every 10 seconds while the page is visible (every minute while hidden), at once when
 * it becomes visible again. The page's clock refresh calls faLanesClock() to keep the current
 * action's minutes and "timing" mark up to date.
 */
(function () {
  var SWITCH = 'FocusedActionServlet?action=switchAction&completingActionNextId=';
  var L = { data: window.faLanesInitial || null, sel: 0, timer: null, busy: false, projects: null, last: '' };

  function el(tag, cls, text) {
    var e = document.createElement(tag);
    if (cls) { e.className = cls; }
    if (text != null) { e.textContent = text; }
    return e;
  }
  function agentName(key) { return key === 'codex' ? 'Codex' : key === 'claude-code' ? 'Claude' : (key || 'Agent'); }
  function age(ms) {
    var m = Math.floor(Math.max(0, ms) / 60000);
    if (m < 1) { return 'just now'; }
    if (m < 60) { return m + 'm'; }
    var h = Math.floor(m / 60);
    return h + 'h' + (m % 60 && h < 10 ? ' ' + (m % 60) + 'm' : '');
  }
  function minutes(m) {
    m = Math.max(0, Math.round(m || 0));
    return m < 60 ? m + 'm' : Math.floor(m / 60) + 'h' + (m % 60 ? ' ' + (m % 60) + 'm' : '');
  }
  function lane(n) {
    var lanes = (L.data && L.data.lanes) || [];
    for (var i = 0; i < lanes.length; i++) { if (lanes[i].lane === n) { return lanes[i]; } }
    return null;
  }
  function state() { return window.faState || {}; }

  // ---- row 1 ----

  function counts(c, out) {
    var span = el('span', 'fa-lane-counts');
    if (c.needsYou) { span.appendChild(el('b', 'fa-lane-c-needs', '\u25C6 ' + c.needsYou)); }
    if (c.working) { span.appendChild(el('b', 'fa-lane-c-working', '\u25CF ' + c.working)); }
    span.appendChild(el('b', 'fa-lane-c-ready', '\u25CB ' + (c.ready || 0)));
    out.appendChild(span);
  }

  function laneTile(d) {
    var t = el('button', 'fa-lane');
    t.type = 'button';
    t.setAttribute('data-lane', String(d.lane));
    t.appendChild(el('span', 'fa-lane-key', String(d.lane)));
    var name = el('span', 'fa-lane-name');
    if (d.projectIcon) { name.appendChild(el('span', 'fa-lane-icon', d.projectIcon)); }
    name.appendChild(document.createTextNode(d.label || ''));
    t.appendChild(name);
    var meta = el('span', 'fa-lane-meta');
    var title = d.label || '';
    if (d.kind === 'hygiene') {
      meta.appendChild(document.createTextNode((d.doneToday || 0) + ' of ' + (d.total || 0) + ' today'));
      var next = firstOpen(d);
      if (next) { meta.appendChild(document.createTextNode(' \u00B7 ' + next.description)); }
      title = 'Work hygiene: work actions made from templates, from every project';
    } else if (d.kind === 'empty') {
      t.classList.add('fa-lane-empty');
      meta.textContent = 'Choose a project';
      title = 'No project picked for this lane: click to pick one';
    } else if (d.kind === 'project' && d.nothingToday) {
      t.classList.add('fa-lane-amber');
      meta.textContent = '\u26A0 Nothing today';
      title = d.label + ': nothing scheduled today. Click to start a step.';
    } else {
      counts(d.counts || {}, meta);
      if (d.kind === 'other') {
        title = 'Other: unpicked work and personal items';
        if (d.personalCount) { meta.appendChild(document.createTextNode(' ' + d.personalCount + ' personal')); }
      }
    }
    if (d.kind === 'project' && d.runningEffort) {
      var e = d.runningEffort;
      var eff = 'Effort \u00B7 ' + (e.stepsToGoal === 0 ? 'Conclude next' : e.stepsToGoal + ' to goal');
      meta.appendChild(document.createTextNode(' \u00B7 ' + eff));
      title += '\nEffort "' + e.name + '"' + (e.stepNumber ? ', step ' + e.stepNumber + ' of ' + e.stepCount : '');
    }
    t.appendChild(meta);
    t.title = title + '  (Alt+' + d.lane + ')';
    t.addEventListener('click', function () {
      faLanesSelect(d.lane);
      if (d.kind === 'empty' || (d.kind === 'project' && d.nothingToday)) { faLanesOpenDrawer(d.lane); }
    });
    return t;
  }

  function firstOpen(d) {
    var tiles = d.tiles || [];
    for (var i = 0; i < tiles.length; i++) { if (!tiles[i].done) { return tiles[i]; } }
    return null;
  }

  function renderLanes() {
    var box = document.getElementById('fa-lanes');
    if (!box || !L.data) { return; }
    box.textContent = '';
    var here = L.data.currentLane;
    (L.data.lanes || []).forEach(function (d) {
      var t = laneTile(d);
      if (d.lane === L.sel) { t.classList.add('fa-lane-sel'); }
      if (d.lane === here && L.data.currentActionNextId) { t.classList.add('fa-lane-here'); }
      box.appendChild(t);
    });
    var pick = el('button', 'fa-lane-pickbtn', 'Lanes\u2026');
    pick.type = 'button';
    pick.title = "Today's lanes: pick projects, start an Effort's step";
    pick.addEventListener('click', function () { faLanesOpenDrawer(); });
    box.appendChild(pick);
  }

  // ---- row 2 ----

  function groupOf(t, other) {
    var s = t.agent && t.agent.state;
    if (t.done || s === 'closed') { return 'Closed'; }
    if (s === 'needs') { return 'Needs you'; }
    if (s === 'working') { return 'Working'; }
    if (!other) { return ''; }
    if (t.personal) { return t.partOfDay === 'morning' ? 'Morning' : 'Afternoon'; }
    return t.projectName || 'Work';
  }

  function tileEl(t) {
    var current = t.actionNextId === L.data.currentActionNextId;
    var s = t.agent && t.agent.state;
    var closed = t.done || s === 'closed';
    var e = el(closed || current ? 'div' : 'a', 'fa-lt');
    if (e.tagName === 'A') { e.href = SWITCH + t.actionNextId; }
    if (s && !closed) { e.classList.add('fa-lt-' + s); }
    if (closed) { e.classList.add('fa-lt-closed'); }
    if (t.personal) { e.classList.add('fa-lt-personal'); }
    if (t.type === 'MIGHT') { e.classList.add('fa-lt-might'); }
    if (t.type === 'WOULD_LIKE_TO') { e.classList.add('fa-lt-would'); }
    if (t.agent && t.agent.stale) { e.classList.add('fa-lt-stale'); }
    if (current) {
      e.classList.add('fa-lt-current');
      e.id = 'fa-lane-current';
      if (state().runningClock) { e.classList.add('fa-lt-running'); }
    }
    e.appendChild(el('span', 'fa-lt-id', '#' + t.actionNextId));
    e.appendChild(el('span', 'fa-lt-desc', (t.projectIcon ? t.projectIcon + ' ' : '') + (t.description || '')));
    var meta = el('span', 'fa-lt-meta');
    var parts = [];
    var now = L.data.serverNow || Date.now();
    if (current) {
      meta.appendChild(document.createTextNode('this action \u00B7 '));
      var time = el('span', null, minutes(state().spentMinutes));
      time.id = 'fa-lane-current-time';
      meta.appendChild(time);
      meta.appendChild(document.createTextNode(' today'));
    }
    if (closed && t.agent) {
      var ago = now - (t.agent.closedAt || now);
      parts.push((t.agent.cancelled ? 'cancelled ' : 'closed ') + age(ago) + (ago >= 60000 ? ' ago' : ''));
    } else if (s === 'needs' || s === 'working') {
      var since = age(now - (t.agent.activityAt || now));
      var text = agentName(t.agent.agentKey) + ' \u00B7 ' + (t.agent.stale ? 'no word for ' + since
        : (s === 'needs' ? 'waiting ' : 'working ') + since);
      if (t.agent.sessionState === 'BAILED') { text += ' \u00B7 bailed'; } else if (t.agent.sessionState === 'PARKED') { text += ' \u00B7 parked'; }
      parts.push(text);
    } else if (s === 'ready') {
      parts.push(t.agent.agentKey ? agentName(t.agent.agentKey) + ' \u00B7 ready' : 'ready to start');
    }
    if (t.effort) {
      var ef = t.effort;
      parts.push({ eff: 'Effort \u00B7 ' + (ef.stepNumber ? 'step ' + ef.stepNumber + ' of ' + ef.stepCount + ' \u00B7 ' : '')
        + (ef.stepsToGoal === 0 ? 'Conclude next' : ef.stepsToGoal + ' to goal') });
    } else if (t.threadStep) {
      parts.push('thread \u00B7 step ' + t.threadStep);
    }
    if (t.type === 'MIGHT') { parts.push('might'); }
    if (t.type === 'WOULD_LIKE_TO') { parts.push('would like'); }
    if (!closed && t.overdueDays > 0) { parts.push({ late: t.overdueDays === 1 ? 'yesterday' : t.overdueDays + 'd late' }); }
    parts.forEach(function (p, i) {
      if (i || current) { meta.appendChild(document.createTextNode(' \u00B7 ')); }
      if (typeof p === 'string') { meta.appendChild(document.createTextNode(p)); }
      else if (p.eff) { meta.appendChild(el('span', 'fa-lt-eff', p.eff)); }
      else { meta.appendChild(el('span', 'fa-lt-late', p.late)); }
    });
    if (closed && t.agent) {
      var f = t.agent.followers || [];
      meta.appendChild(document.createTextNode(f.length ? ' \u2192 ' : ' \u00B7 nothing new'));
      f.forEach(function (x, i) {
        if (i) { meta.appendChild(document.createTextNode(', ')); }
        var a = el('a', null, '#' + x.actionNextId);
        a.href = SWITCH + x.actionNextId;
        a.title = x.description || '';
        meta.appendChild(a);
      });
    }
    e.appendChild(meta);
    e.title = (t.projectName ? t.projectName + ': ' : '') + (t.description || '')
      + (t.effort ? '\nEffort "' + t.effort.name + '"' : '') + (e.tagName === 'A' ? '\n(click to switch to it)' : '');
    if (t.agent && t.agent.stale && !closed) {
      var end = el('button', 'fa-lt-end', '\u00D7');
      end.type = 'button';
      end.title = 'Its window is gone: mark the session ended';
      end.addEventListener('click', function (ev) { ev.preventDefault(); ev.stopPropagation(); markEnded(t.actionNextId); });
      e.appendChild(end);
    }
    return e;
  }

  function renderRow() {
    var row = document.getElementById('fa-lane-row');
    var d = lane(L.sel);
    if (!row || !d) { return; }
    row.textContent = '';
    var tiles = d.tiles || [];
    if (!tiles.length) {
      var none = el('span', 'fa-lane-none', d.kind === 'empty' ? 'No project picked for lane ' + d.lane + '.'
        : 'Nothing in ' + (d.label || 'this lane') + ' today.');
      if (d.kind === 'empty' || d.kind === 'project') {
        var b = el('button', null, d.kind === 'empty' ? 'Pick a project' : 'Today\u2019s lanes');
        b.type = 'button';
        b.addEventListener('click', function () { faLanesOpenDrawer(d.lane); });
        none.appendChild(b);
      }
      row.appendChild(none);
      return;
    }
    var other = d.kind === 'other';
    var group = null;
    tiles.forEach(function (t) {
      var g = groupOf(t, other);
      if (g !== group) {
        if (g) { row.appendChild(el('span', 'fa-lt-label' + (g === 'Needs you' ? ' fa-lt-label-needs' : ''), g)); }
        group = g;
      }
      row.appendChild(tileEl(t));
    });
  }

  function render(force) {
    if (!L.data) { return; }
    var json = JSON.stringify(L.data.lanes) + '|' + L.sel + '|' + L.data.currentActionNextId;
    if (!force && json === L.last) { return; }
    L.last = json;
    renderLanes();
    renderRow();
    if (typeof window.faFitPanels === 'function') { window.faFitPanels(); }
  }

  window.faLanesSelect = function (n) {
    if (!lane(n)) { return; }
    L.sel = n;
    render(true);
  };

  /** Called by the page's clock refresh: the current action's minutes and whether it is timing. */
  window.faLanesClock = function () {
    var time = document.getElementById('fa-lane-current-time');
    if (time) { time.textContent = minutes(state().spentMinutes); }
    var tile = document.getElementById('fa-lane-current');
    if (tile) { tile.classList.toggle('fa-lt-running', !!state().runningClock); }
  };

  // ---- refresh ----

  function schedule() { clearTimeout(L.timer); L.timer = setTimeout(load, document.hidden ? 60000 : 10000); }
  function accept(d) {
    if (!d || !d.success) { return false; }
    var projects = d.projects;
    L.data = d;
    if (projects) { L.projects = projects; }
    if (!lane(L.sel)) { L.sel = d.currentLane || 1; }
    render(false);
    return true;
  }
  function load() {
    if (L.busy) { return; }
    L.busy = true;
    fetch('LaneServlet', { credentials: 'same-origin', cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(accept)
      .catch(function () { })
      .then(function () { L.busy = false; schedule(); });
  }
  function post(fields) {
    var body = new URLSearchParams();
    for (var k in fields) { body.append(k, String(fields[k])); }
    return fetch('LaneServlet', { method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' }, body: body.toString() })
      .then(function (r) { return r.json(); });
  }
  function markEnded(id) {
    var body = new URLSearchParams();
    body.append('action', 'markSessionEnded');
    body.append('actionNextId', String(id));
    fetch('FocusedActionServlet', { method: 'POST', credentials: 'same-origin',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded', 'X-Dandelion-Launch': '1' }, body: body.toString() })
      .catch(function () { }).then(function () { L.busy = false; load(); });
  }

  // ---- the Today's lanes drawer ----

  function status(text, bad) {
    var s = document.getElementById('fa-ld-status');
    if (s) { s.textContent = text || ''; s.style.color = bad ? 'var(--fa-fg-aa3333)' : ''; }
  }

  function todayTile(id) {
    var lanes = (L.data && L.data.lanes) || [];
    for (var i = 0; i < lanes.length; i++) {
      var tiles = lanes[i].tiles || [];
      for (var j = 0; j < tiles.length; j++) { if (tiles[j].actionNextId === id && !tiles[j].done) { return tiles[j]; } }
    }
    return null;
  }

  function button(text, onClick) {
    var b = el('button', 'fa-ld-btn', text);
    b.type = 'button';
    b.addEventListener('click', function () { b.disabled = true; onClick(b); });
    return b;
  }

  function start(fields, b) {
    status('Starting\u2026');
    post(fields).then(function (d) {
      if (!d || !d.success) { status((d && d.message) || 'Not started.', true); if (b) { b.disabled = false; } return; }
      window.location.href = SWITCH + d.actionNextId;
    }).catch(function () { status('Not started: the server did not answer.', true); if (b) { b.disabled = false; } });
  }

  function slotBox(d) {
    var box = el('div', 'fa-ld-lane' + (d.kind === 'project' && d.nothingToday ? ' fa-ld-amber' : ''));
    box.id = 'fa-ld-lane-' + d.lane;
    var head = el('div', 'fa-ld-head');
    head.appendChild(el('span', 'fa-ld-key', String(d.lane)));
    var select = el('select');
    select.setAttribute('aria-label', 'Project for lane ' + d.lane);
    var none = el('option', null, '\u2014 no project \u2014');
    none.value = '0';
    select.appendChild(none);
    var found = false;
    (L.projects || []).forEach(function (p) {
      var o = el('option', null, (p.projectIcon ? p.projectIcon + ' ' : '') + p.projectName);
      o.value = String(p.projectId);
      if (p.projectId === d.projectId) { o.selected = true; found = true; }
      select.appendChild(o);
    });
    if (d.projectId && !found) {
      var cur = el('option', null, d.projectName);
      cur.value = String(d.projectId);
      cur.selected = true;
      select.appendChild(cur);
    }
    select.addEventListener('change', function () {
      status('Saving\u2026');
      select.disabled = true;
      post({ action: 'pick', slot: d.lane, projectId: select.value }).then(function (r) {
        if (!r || !r.success) { status((r && r.message) || 'Not saved.', true); select.disabled = false; return; }
        accept(r);
        status('Saved.');
        renderDrawer();
      }).catch(function () { status('Not saved: the server did not answer.', true); select.disabled = false; });
    });
    head.appendChild(select);
    box.appendChild(head);
    if (d.kind !== 'project') { return box; }

    var sub = el('div', 'fa-ld-sub');
    if (d.nothingToday) { sub.appendChild(el('div', 'fa-ld-warn', '\u26A0 Nothing scheduled today in this lane.')); }
    var e = d.runningEffort;
    var queue = d.queuedEfforts || [];
    if (e) {
      var line = el('div');
      line.appendChild(el('b', null, 'Effort: '));
      line.appendChild(document.createTextNode(e.name + (e.status === 'PAUSED' ? ' (paused)' : '')));
      sub.appendChild(line);
      if (e.stepNumber) {
        sub.appendChild(el('div', null, 'Step ' + e.stepNumber + ' of ' + e.stepCount + ': '
          + (e.conclude ? 'Conclude' : e.stepText) + ' \u00B7 '
          + (e.stepsToGoal === 0 ? 'Conclude next' : e.stepsToGoal + ' to goal')));
      }
      var already = e.stepActionNextId ? todayTile(e.stepActionNextId) : null;
      if (already) {
        sub.appendChild(button('Go to today\u2019s step', function () { window.location.href = SWITCH + e.stepActionNextId; }));
      } else {
        sub.appendChild(button(e.status === 'PAUSED' ? 'Resume: start today\u2019s step' : 'Start today\u2019s step',
          function (b) { start({ action: 'startStep', effortId: e.effortId }, b); }));
      }
    } else {
      sub.appendChild(el('div', 'fa-ld-muted', queue.length ? 'No running Effort.'
        : 'No Efforts. Make one from a thread ("Make it an Effort") or with an agent.'));
    }
    if (queue.length) {
      sub.appendChild(el('div', null, 'Queued:'));
      var ol = el('ol', 'fa-ld-queue');
      queue.forEach(function (q) { ol.appendChild(el('li', null, q.name)); });
      sub.appendChild(ol);
      if (!e) {
        sub.appendChild(button('Start \u201C' + queue[0].name + '\u201D', function (b) {
          start({ action: 'startQueued', projectId: d.projectId }, b);
        }));
      }
    }
    box.appendChild(sub);
    return box;
  }

  function renderDrawer() {
    var body = document.getElementById('fa-ld-body');
    if (!body || !L.data) { return; }
    body.textContent = '';
    var from = L.data.picksFrom;
    body.appendChild(el('p', 'fa-ld-note', L.data.picksAreToday ? 'Today\u2019s picks. Change them any time: actions don\u2019t move, they just show under Other.'
      : from ? 'These are the picks from ' + from + '. Changing one keeps them for today.'
        : 'Pick up to three work projects to keep moving today.'));
    var h = lane(1);
    body.appendChild(el('div', 'fa-ld-lane fa-ld-lane-fixed', '1 \u00B7 Work hygiene: work actions made from templates, from every project'
      + (h ? ' (' + (h.doneToday || 0) + ' of ' + (h.total || 0) + ' today)' : '') + '.'));
    for (var n = 2; n <= 4; n++) {
      var d = lane(n);
      if (d) { body.appendChild(slotBox(d)); }
    }
    body.appendChild(el('div', 'fa-ld-lane fa-ld-lane-fixed', '5 \u00B7 Other: everything else, meaning work in projects not picked, and personal Morning and Afternoon items.'));
  }

  window.faLanesOpenDrawer = function (focusLane) {
    var open = function () {
      renderDrawer();
      if (typeof window.faOpenDrawer === 'function') { window.faOpenDrawer('fa-lanes-drawer'); }
      var body = document.getElementById('fa-ld-body');
      if (body) { body.scrollTop = 0; }
      var target = focusLane ? document.querySelector('#fa-ld-lane-' + focusLane + ' select') : null;
      if (target) { target.focus(); }
    };
    if (L.projects) { open(); return; }
    status('');
    fetch('LaneServlet?projects=1', { credentials: 'same-origin', cache: 'no-store' })
      .then(function (r) { return r.json(); })
      .then(function (d) { accept(d); open(); })
      .catch(function () { open(); });
  };

  // ---- keys and start ----

  document.addEventListener('keydown', function (e) {
    if (!e.altKey || e.ctrlKey || e.metaKey || e.shiftKey) { return; }
    var match = /^(?:Digit|Numpad)([1-5])$/.exec(e.code || '');
    if (!match) { return; }
    e.preventDefault();
    window.faLanesSelect(parseInt(match[1], 10));
  });
  document.addEventListener('visibilitychange', function () { if (!document.hidden) { load(); } else { schedule(); } });

  function init() {
    if (L.data) {
      L.sel = L.data.currentLane || 1;
      render(true);
      schedule();
    } else {
      load();
    }
  }
  if (document.readyState === 'loading') { document.addEventListener('DOMContentLoaded', init); } else { init(); }
})();
