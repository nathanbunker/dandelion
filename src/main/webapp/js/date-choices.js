/*
 * The quick date choices offered wherever an action's date is picked: the Edit Action box
 * (js/action-editor.js) and the Reschedule box (js/action-reschedule.js). One list, so the two
 * can't drift. Loaded before either script; safe to load more than once.
 */
(function () {
  'use strict';
  if (window.DateChoices) { return; }

  var WEEKDAYS = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
  // Kept out of the source as a literal so the file stays ASCII whatever charset it is read with.
  var DOT = ' ' + String.fromCharCode(183) + ' ';

  function parseIso(iso) {
    var p = (iso || '').split('-');
    if (p.length !== 3) { return null; }
    return new Date(parseInt(p[0], 10), parseInt(p[1], 10) - 1, parseInt(p[2], 10));
  }
  function toIso(d) {
    var m = String(d.getMonth() + 1); var day = String(d.getDate());
    return d.getFullYear() + '-' + (m.length < 2 ? '0' + m : m) + '-' + (day.length < 2 ? '0' + day : day);
  }
  function addDays(d, n) { return new Date(d.getFullYear(), d.getMonth(), d.getDate() + n); }
  /** The same day next month, or that month's last day when it is shorter (Jan 31 -> Feb 28). */
  function addMonth(d) {
    var last = new Date(d.getFullYear(), d.getMonth() + 2, 0).getDate();
    return new Date(d.getFullYear(), d.getMonth() + 1, Math.min(d.getDate(), last));
  }
  /** Today in the user's time zone: the server's date when the page gave one, else the browser's. */
  function today(serverIso) {
    var fromServer = parseIso(serverIso);
    if (fromServer) { return fromServer; }
    var now = new Date();
    return new Date(now.getFullYear(), now.getMonth(), now.getDate());
  }
  function describe(iso, base) {
    var d = parseIso(iso);
    if (!d) { return 'No date'; }
    var diff = Math.round((d - base) / 86400000);
    var label = WEEKDAYS[d.getDay()] + ' ' + (d.getMonth() + 1) + '/' + d.getDate();
    if (diff === 0) { return label + DOT + 'today'; }
    if (diff === 1) { return label + DOT + 'tomorrow'; }
    if (diff < 0) { return label + DOT + (-diff) + (diff === -1 ? ' day ago' : ' days ago'); }
    return label + DOT + 'in ' + diff + ' days';
  }
  /** [{label, iso}]: Today, Tomorrow, the work days after that this week, +1 week, +2 weeks, Next month. */
  function list(base) {
    var chips = [{ label: 'Today', date: base }, { label: 'Tomorrow', date: addDays(base, 1) }];
    for (var i = 2; i <= 6; i++) {
      var d = addDays(base, i);
      if (d.getDay() !== 0 && d.getDay() !== 6) { chips.push({ label: WEEKDAYS[d.getDay()], date: d }); }
    }
    chips.push({ label: '+1 week', date: addDays(base, 7) });
    chips.push({ label: '+2 weeks', date: addDays(base, 14) });
    chips.push({ label: 'Next month', date: addMonth(base) });
    return chips.map(function (c) { return { label: c.label, iso: toIso(c.date) }; });
  }
  /** Fills box with one button per choice; onPick(iso) runs on a click. */
  function render(box, base, className, onPick) {
    box.innerHTML = '';
    list(base).forEach(function (choice) {
      var b = document.createElement('button');
      b.type = 'button';
      b.className = className;
      b.textContent = choice.label;
      b.setAttribute('data-date', choice.iso);
      b.title = describe(choice.iso, base);
      b.addEventListener('click', function () { onPick(choice.iso); });
      box.appendChild(b);
    });
  }

  window.DateChoices = {
    WEEKDAYS: WEEKDAYS, DOT: DOT,
    parseIso: parseIso, toIso: toIso, addDays: addDays, addMonth: addMonth, today: today,
    describe: describe, list: list, render: render
  };
})();
