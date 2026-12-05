## Plan: Left today in true order, planning by days, and "Not now"

Written 2026-12-05 from a design conversation with Nathan on action 798904. Everything under
"Decisions" is settled. Three development actions carry it out (see "Work").

### Background

- **Left today looked chaotic.** `FocusedActionServlet.buildUpNextData` rotates the strip to start
  at the current action (`remaining = allRows[current..] + allRows[..current]`). Switching to an
  action mid-list sends everything before it, including start-of-day items not yet done, to the
  end, behind the close-of-day items. The list under it is in the right (Today column) order.
- **The bucket rule exists three times:** `DashboardActionOrdering.getCompletionBucket` (public),
  and private copies in `DashboardCurrentActionService` and `DashboardNextColumnService`. They have
  drifted: the Next column copy has no billable-overdue rule, and only `DashboardActionOrdering`
  hides WOULD_LIKE_TO.
- **Agents plan by the clock.** Planning reads expose availableMinutes and meeting times, and the
  weekly triage workflow step 7 says "fit next week day by day to about 8 hours". Agents write notes
  like "start it first thing so it runs during meetings; review between meetings". Dandelion plans
  by days, not hours: Nathan's available hours are a daily total, and an agent never knows when he
  starts, stops or takes breaks.
- **Unwanted actions collect time.** After Done the next action in the list becomes current and a
  running timer moves to it. An action Nathan is avoiding (not a triage item) can collect 5-10
  minutes he never spent on it, and the rounding rules then report time on it. Switching away
  leaves it first, so it comes back after the next Done.

### Decisions (settled)

**The Today column's order is right; Left today must show it**
- Left today is drawn in the Today column order, with no rotation. The current action is
  highlighted where it falls. "Next" still labels the action Done will pick.
- One bucket rule: the private copies are removed and every caller uses `DashboardActionOrdering`.

**Agents plan by days**
- An agent decides which **day** an action belongs to and which **bucket**: Committed (it must be
  done today), Will, or Might. It never places work around meetings or at a time of day.
- Ordering within a bucket stays and is useful: order by value (what matters most to what Nathan
  is doing goes first), not by when it fits.
- Telling Nathan to get something done today so he's ready for tomorrow is the right kind of
  advice (it makes that action Committed).
- Meetings are still ordered by start time (`outlook-calendar-to-dandelion.md`); that order is real.
- First, Second, Penultimate and Last (process stage) are set on templates and fixed: two actions
  at the start and two at the end of the day that are never reprioritized. The MCP **reads** them
  (action reads, planning reads, templates) and never sets them.
- Concurrent doesn't change: it is a mode, not a time.
- No day-overload warning: the agent already sees the day load.

**Not now**
- First in the wrap-up ⋯ menu (with Blocked and Delete). Opens a short inline list; one click each,
  only the choices that mean something for this action:
  - **Later today:** to the end of its bucket for today. Shown when something else in its bucket
    comes after it.
  - **Make it Will** (from Committed) / **Make it Might** (from Will): one bucket down, to the end of
    that bucket, still today. One click, no confirmation, Committed included.
  - **Someday:** turns a Might into WOULD_LIKE_TO (not in Today). Shown for Might.
  - **Tomorrow:** the next day, same bucket.
  - **Pick a day…:** the existing Reschedule dialog.
- After a choice the page moves on as Done does, without completing anything; a running timer
  moves with it.
- Writes a one-line History entry ("Not now: Committed → Will", "Not now: moved to tomorrow"), with
  no reason required, so repeated pushing shows in the thread at weekly triage. No counter.
- Not offered on actions with a process stage (First, Second, Penultimate, Last): their place is
  fixed, and Nathan going back to triage items is fine. Reschedule stays available.
- One shared service (UI now, MCP later if wanted); linked-project twins change together.

### Work

1. **Left today order, one bucket rule, agent instructions, stage in reads.** Remove the rotation;
   merge the bucket copies into `DashboardActionOrdering`; return `processStage` in MCP action,
   planning and template reads; rewrite the MCP server instructions and the `get_planning_context`
   and `apply_changes`/`order_day` descriptions with the plan-by-days rule; change weekly triage
   step 7 (`C:\brain\system\workflows\weekly-triage.md`) to fit each day's total, choose the bucket,
   and push the rest to named days.
2. **Not now** on the Focused page, as above.
3. **Triage templates review.** Read Nathan's triage templates (weekly triage 795341, mail inbox
   788349, text triage 798785, and others with a First/Second stage) and the workflows they point
   to; draft updated instructions in line with planning by days; apply with his OK.
