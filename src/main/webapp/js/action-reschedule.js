/*
 * The one Reschedule box, shared by every page (see ActionRescheduleRenderer). One click on a
 * quick choice or a calendar day moves the action. Needs js/date-choices.js loaded first.
 *
 *   ActionReschedule.configure({ endpoint: 'DandelionDashboardServlet',
 *                                onRescheduled: function (data, actionNextId) { ... } });
 *   ActionReschedule.open(actionNextId);
 *   ActionReschedule.open(actionNextId, { onPick: function (iso) { ... } });
 *
 * With onPick the box only chooses the day: it closes and hands the day (yyyy-MM-dd) to onPick
 * instead of moving the action itself (the Focused page's Not now moves it).
 */
(function () {
  'use strict';

  var D = window.DateChoices;
  var WEEKS_SHOWN = 6;
  var WEEKS_STEP = 5;
  var MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec'];

  var settings = { endpoint: 'DandelionDashboardServlet', onRescheduled: null };
  var state = { id: 0, current: '', weekOffset: 0, busy: false, loadSeq: 0, onPick: null };

  function el(id) { return document.getElementById(id); }

  function post(params, label) {
    var body = new URLSearchParams();
    Object.keys(params).forEach(function (k) { body.append(k, params[k] == null ? '' : String(params[k])); });
    return fetch(settings.endpoint, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8' },
      body: body.toString()
    }).then(function (response) {
      return response.text().then(function (text) {
        if (!response.ok) { throw new Error(label + ' failed (HTTP ' + response.status + ')'); }
        try { return JSON.parse(text); } catch (e) { throw new Error(label + ' returned an unexpected response'); }
      });
    });
  }

  // The reschedule endpoints speak MM/dd/yyyy.
  function isoToUser(iso) { var p = (iso || '').split('-'); return p.length === 3 ? p[1] + '/' + p[2] + '/' + p[0] : ''; }
  function userToIso(user) {
    var p = (user || '').split('/');
    if (p.length !== 3 || p[2].trim().length !== 4) { return ''; }
    var m = p[0].trim(); var d = p[1].trim();
    return p[2].trim() + '-' + (m.length < 2 ? '0' + m : m) + '-' + (d.length < 2 ? '0' + d : d);
  }

  function today() {
    var overlay = el('arOverlay');
    return D.today(overlay ? overlay.getAttribute('data-today') : null);
  }

  function showError(message) {
    var box = el('arError');
    if (!box) { return; }
    box.textContent = message || '';
    box.hidden = !message;
  }

  function setBusy(busy) {
    state.busy = busy;
    var modal = document.querySelector('#arOverlay .ar-modal');
    if (modal) { modal.classList.toggle('ar-busy', busy); }
  }

  function markCurrent() {
    var nodes = document.querySelectorAll('#arOverlay [data-date]');
    for (var i = 0; i < nodes.length; i++) {
      nodes[i].classList.toggle('ar-current-date', !!state.current && nodes[i].getAttribute('data-date') === state.current);
    }
    var cur = el('arCurrent');
    if (cur) { cur.textContent = state.current ? 'Now ' + D.describe(state.current, today()) : ''; }
  }

  function renderCalendar() {
    var box = el('arCalendar');
    if (!box) { return; }
    var base = today();
    var start = D.addDays(base, -base.getDay() + state.weekOffset * 7);
    var end = D.addDays(start, WEEKS_SHOWN * 7 - 1);
    var html = '<table><tr>';
    ['S', 'M', 'T', 'W', 'T', 'F', 'S'].forEach(function (h) { html += '<th>' + h + '</th>'; });
    html += '</tr>';
    for (var w = 0; w < WEEKS_SHOWN; w++) {
      html += '<tr>';
      for (var d = 0; d < 7; d++) {
        var day = D.addDays(start, w * 7 + d);
        var iso = D.toIso(day);
        // The month shows on the first cell and on each 1st, so the grid reads without a header.
        var text = (day.getDate() === 1 || (w === 0 && d === 0)) ? MONTHS[day.getMonth()] + ' ' + day.getDate()
          : String(day.getDate());
        var cls = ['ar-day'];
        if (day.getTime() === base.getTime()) { cls.push('ar-today'); }
        if (day.getDay() === 0 || day.getDay() === 6) { cls.push('ar-weekend'); }
        if (day < base) {
          html += '<td><span class="' + cls.join(' ') + ' ar-past">' + text + '</span></td>';
        } else {
          html += '<td><button type="button" class="' + cls.join(' ') + '" data-date="' + iso + '" title="'
            + D.describe(iso, base) + '">' + text + '</button></td>';
        }
      }
      html += '</tr>';
    }
    html += '</table>';
    box.innerHTML = html;
    var range = el('arRange');
    if (range) {
      range.textContent = MONTHS[start.getMonth()] + ' ' + start.getDate() + ' - ' + MONTHS[end.getMonth()] + ' '
        + end.getDate() + (end.getFullYear() !== base.getFullYear() ? ', ' + end.getFullYear() : '');
    }
    var prev = el('arPrev');
    if (prev) { prev.disabled = state.weekOffset <= 0; }
    markCurrent();
  }

  function open(actionNextId, options) {
    var id = parseInt(actionNextId, 10);
    var overlay = el('arOverlay');
    if (!id || !overlay) { return; }
    state.id = id;
    state.onPick = options && typeof options.onPick === 'function' ? options.onPick : null;
    state.current = '';
    state.weekOffset = 0;
    setBusy(false);
    showError('');
    el('arDescription').textContent = '';
    el('arDate').value = '';
    D.render(el('arChips'), today(), 'ar-chip', pick);
    renderCalendar();
    overlay.hidden = false;
    document.body.classList.add('ar-open');
    // The box is usable at once; the description and current date fill in when they arrive.
    var seq = ++state.loadSeq;
    post({ action: 'loadRescheduleData', actionNextId: id }, 'Loading the action').then(function (data) {
      if (seq !== state.loadSeq || state.id !== id) { return; }
      if (!data || !data.success) { showError((data && data.message) || 'Could not load the action.'); return; }
      el('arDescription').textContent = data.description || '';
      state.current = userToIso(data.nextActionDate || '');
      markCurrent();
    }).catch(function (err) { if (seq === state.loadSeq) { showError(err.message); } });
  }

  function close() {
    var overlay = el('arOverlay');
    if (overlay) { overlay.hidden = true; }
    document.body.classList.remove('ar-open');
    state.id = 0;
    state.onPick = null;
    state.loadSeq++;
  }

  function isOpen() { var overlay = el('arOverlay'); return !!overlay && !overlay.hidden; }

  function pick(iso) {
    if (state.busy || !state.id) { return; }
    var day = D.parseIso(iso);
    if (!day) { showError('Pick a date.'); return; }
    if (day < today()) { showError('Pick today or a later date.'); return; }
    if (iso === state.current) { close(); return; }
    if (state.onPick) { var onPick = state.onPick; close(); onPick(iso); return; }
    var id = state.id;
    setBusy(true);
    showError('');
    post({ action: 'rescheduleAction', actionNextId: id, nextActionDate: isoToUser(iso) }, 'Rescheduling').then(function (data) {
      if (!data || !data.success) { setBusy(false); showError((data && data.message) || 'Could not reschedule the action.'); return; }
      close();
      setBusy(false);
      if (typeof settings.onRescheduled === 'function') { settings.onRescheduled(data, id, iso); }
      else { window.location.reload(); }
    }).catch(function (err) { setBusy(false); showError(err.message); });
  }

  function init() {
    var overlay = el('arOverlay');
    if (!overlay) { return; }
    overlay.addEventListener('mousedown', function (e) { if (e.target === overlay) { close(); } });
    el('arClose').addEventListener('click', close);
    el('arPrev').addEventListener('click', function () {
      state.weekOffset = Math.max(0, state.weekOffset - WEEKS_STEP); renderCalendar();
    });
    el('arNext').addEventListener('click', function () { state.weekOffset += WEEKS_STEP; renderCalendar(); });
    el('arCalendar').addEventListener('click', function (e) {
      var b = e.target.closest ? e.target.closest('button[data-date]') : null;
      if (b) { pick(b.getAttribute('data-date')); }
    });
    el('arMove').addEventListener('click', function () { pick(el('arDate').value); });
    el('arDate').addEventListener('keydown', function (e) {
      if (e.key === 'Enter') { e.preventDefault(); pick(el('arDate').value); }
    });
    document.addEventListener('keydown', function (e) {
      if (isOpen() && e.key === 'Escape') { e.preventDefault(); e.stopPropagation(); close(); }
    }, true);
  }

  window.ActionReschedule = {
    configure: function (options) {
      Object.keys(options || {}).forEach(function (k) { settings[k] = options[k]; });
    },
    open: open,
    close: close
  };

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
