## Plan: Efforts and Lanes

Status: **design settled; Phase 1 built in 5.37.0, reviewed and deployed to production 2026-12-21 with v5.24; Phase 2 built in 5.38.0, reviewed and deployed to production 2026-12-21 with v5.25; Phase 3 built in 5.39.0 and deployed to production 2026-12-22 (no migration). Phase 4 built in 5.40.0 with v5.26 (2026-12-22, local and staged, not deployed), awaiting review.** This plan comes from Dandelion action
[799740](https://dandelion-daily.org/FocusedActionServlet?completingActionNextId=799740) (2026-12-21). The
design was worked out with Nathan in that session. Treat the decisions below as settled. The background
(how multi-step work runs today and the options that were weighed) is at the end. Mockup with real data (a
private page only Nathan can see): https://claude.ai/artifact/LGBmXRs9Xyy5nGuZDjEfNv

**The idea in one paragraph.** An **Effort** is a goal that takes a handful to a few dozen steps over days or
weeks. It sits between an action (a day's work) and a project (a 3–12 month area). It holds a goal with a
"done when", a due date, a time budget, and a plan of steps that changes as the work goes. Only the current
step is ever a real action. On FocusServlet, the two top rows (the switch bar and the Agent bar) become
**Lanes**: Work hygiene, three work projects picked for the day, and Other. That way Nathan keeps a few
threads moving every day in the gaps, without losing track of where each one is.

---

### Decisions (settled 2026-12-21)

**The Effort record**
- **Name: Effort.** It belongs to exactly one project. It may move to another project, but never spans two.
- **The plan lives only in Dandelion.** It isn't on the drive and isn't mirrored anywhere. Agents read and
  edit it through the MCP and `dsession`. A long design document in a repo can be linked as reference, but it
  doesn't hold the step list.
- **Fields:** name, project, goal, **done when** (a condition you can check), due date, time budget
  (minutes), status (queued / active / paused / concluded / dropped), steps, follow-ups, log, and an optional
  reference link.
- **Budget = Nathan's attention only**, the same as action estimates, so agent run time doesn't count. The
  display reads "used of budget" and turns amber past 80%. Nothing is ever blocked.
- **Personal Efforts** have a goal and a due date but no budget. Efforts are mainly a work tool. Personal
  Efforts never get a lane.
- **Billing:** an Effort takes its project's bill code and has nothing of its own.
- **Sharing:** Efforts are private for now. Keep the design open to sharing them with a shared project
  later, but don't design or build that yet.

**Steps**
- **An ordered list with plain whole numbers that Dandelion works out from each step's position.** Steps
  never get numbers like 3a or 3-1. When a step turns out to be several, the agent replaces it with several,
  and the steps after it move along. Each step has a hidden fixed id, so actions and log entries point at the
  step, not its number.
- **No nesting.** If a step grows its own goal, that becomes a new Effort, made at Conclude.
- **The display leads with "N steps to goal"**, with "step X of Y" in smaller text.
- **Steps to goal** must each be needed to meet "done when". The agent checks this before adding a step.
- **There is exactly one fixed last step, Conclude**, which can't be removed. In it you confirm "done when"
  is met, write the outcome, and decide each follow-up.
- **Follow-ups are a separate list.** They aren't steps and don't count toward the goal. At Conclude, each
  one becomes a project action, a new Effort, a project capture, or is dropped.
- **Every close-out asks "Is the goal met?"** If yes, the remaining steps are marked dropped (goal met), not
  done, and the next action is Conclude.
- **The log** records each step done, each split or drop (by the step's text), budget changes, and the
  outcome.

**Lanes on FocusServlet**
- **The switch bar (the last four worked-on items) and the Agent bar are replaced by two rows.** The clock,
  the drawers on the left, meetings down the right, Left today along the bottom, and the work form don't
  change.
- **Row 1 has five lanes, with keys 1–5:**
  1. **Work hygiene**, always first: all template-made work actions, from any project. The tile shows "N of M
     today" and the next item.
  2–4. **Three work projects, picked per day.** Each tile shows how the lane is moving: ◆ needs you,
     ● working, ○ ready. When the project has a running Effort, it also shows "Effort · N to goal". A picked
     lane with nothing today turns amber ("⚠ Nothing today"), and that is the alert to schedule a step.
  5. **Other**, always last: everything else, meaning unpicked work and personal items.
- **Every action today sits in exactly one lane:** a work template action goes to Work hygiene; a non-template
  action in a picked project goes to that lane; anything else goes to Other. A template action in a picked
  project still goes to Work hygiene. A non-template action in Work Hygiene goes to Other (Nathan can adjust
  this later).
- **Personal items** go only to Other, in their own group. Only Morning and Afternoon items show. An item
  with no time slot is treated as Afternoon. Wake and Evening items never show on FocusServlet. Personal
  items never raise a "nothing today" warning. Personal template actions (prayers, YNAB) are personal, so
  they go to Other, not to Work hygiene.
- **Row 2 shows what's in the selected lane.** That covers Effort tiles (current step state plus "N to
  goal"), follow-on threads without an Effort ("thread · step N"), and single actions. It includes Might and
  Would-like items: Nathan often picks a Might because it interests him. Clicking a tile switches to that
  action, as the Agent bar and switch bar do now. Agent state comes from the same stored session state the
  Agent bar uses (`AgentBarService`). The selected lane defaults to the current action's lane.
- **In Other, row 2** puts agents that need you and working agents first, then work grouped by project, then
  personal grouped as Morning and Afternoon.
- **Picking lanes:** the **Today's lanes** drawer starts with yesterday's three picks. For each pick, it
  shows the running Effort and its queue, with a button to start today's step or to start the next queued
  Effort. It opens on its own when you click an amber lane. Picks can change at any time: actions don't move,
  they just show under Other.
- **The Effort drawer** (a context-strip row on the left, shown when the current action belongs to an Effort)
  shows the goal and "done when", due date, budget used, steps (done ones folded, current marked, then
  Conclude), and the follow-up count. For an action in a follow-on thread without an Effort, the row offers
  **Make it an Effort**.
- **Queues:** each project keeps an ordered queue of Efforts that are defined but not started. When an
  Effort concludes, Conclude offers the next queued Effort in that project as what follows.

**Weekly picture**
- The weekly review shows, for each project, the Efforts concluded that week, the running ones, and the
  queue. That is where queues get reordered and new Efforts defined. The weekly report reports concluded
  Efforts with their outcomes.

---

### Phases

Each phase can be deployed on its own. Following CLAUDE.md, the UI and the MCP call the same services.

#### Phase 1: the Effort record, service and MCP

- **Migration `src/db/v5.24.sql`**, each table paired with a model, `*.hbm.xml` and a line in
  `hibernate.cfg.xml`:
  - `effort`: id, workspace_id, web_user_id (owner), project_id, name, goal_text, done_when_text, due_date,
    budget_minutes (null for personal), status, queue_position (for queued), reference_url, outcome_text,
    created/changed/concluded dates.
  - `effort_step`: id, effort_id, position, step_text, state (TODO / CURRENT / DONE / DROPPED), kind (STEP /
    CONCLUDE), action_next_id (the action that did it, if any), done_date, drop_reason.
  - `effort_follow_up`: id, effort_id, text, disposition (OPEN / ACTION / EFFORT / CAPTURE / DROPPED),
    target_id.
  - `effort_log`: id, effort_id, entry_date, kind, text.
  - `action_next.effort_id` (nullable) and `effort_step_id` (nullable).
- **`EffortService`** (in `org.dandeliondaily.efforts.service`): create (adds the Conclude step on its own),
  read with computed numbers (steps to goal, step X of Y, minutes used from the actions' logged time, the
  same minutes `ActionThreadService` sums, and budget left), edit the plan (add, split, reword, reorder,
  drop, each writing a log line), set the current step, queue and reorder, pause, drop. The service enforces
  the rules: Conclude stays last and can't be removed, positions stay 1..N, and an action belongs to at most
  one Effort.
- **DAO** in `org.openimmunizationsoftware.pt.doa`.
- **MCP:**
  - new tools `get_effort`, `list_efforts` (by project and status) and `update_effort` (a list of plan
    operations, like `apply_changes`);
  - `get_project_context` and `get_planning_context` list active and queued Efforts with steps to goal,
    budget left and due date;
  - actions returned by the MCP carry `effortId` and the step.
- **`dsession brief`** includes the Effort (goal, done when, the current step, the next steps, budget), so an
  agent starting a step knows where it is.
- **Make it an Effort from a thread:** turn an existing follow-on chain into an Effort, with the chain's
  closed steps as DONE steps and its open action as CURRENT.
- **Verify:** create an Effort locally through the MCP, then split a step, drop one and reorder. Check that
  the numbers and log come out right, and that the Funding Diversification and admin-reorg threads convert.

**Phase 1 as built (5.37.0).** Migration `src/db/v5.24.sql`; models `Effort`, `EffortStep`, `EffortFollowUp`,
`EffortLog`; `EffortDao`; `org.dandeliondaily.efforts.service`: `EffortPlan` (the plan rules, in memory,
unit-tested), `EffortService` (create, make from a thread, edit, read) and `EffortJson` (one JSON shape for
the MCP, the context reads, actions and the brief). MCP tools `get_effort`, `list_efforts`, `update_effort`.
Choices made while building, open to review:
- Dropped steps stay in the plan (for the record) but have no number; positions given to add or move are
  the numbers people see.
- `split_step` keeps the step's id on its first piece, so an action pointing at it stays pointed at it.
- `nextSteps` includes Conclude when it's next.
- Concluding isn't possible yet: `set_status` refuses CONCLUDED (that's Phase 2's Conclude).
- Moving an Effort to another project isn't built yet.
- Making an Effort from a thread needs the thread's open action. The 14-step Funding Diversification
  thread is fully closed (it ended at 799492), so it can't convert; the open Funding Diversification action
  (799606) is a separate 3-step thread, which converted. The 13-step admin-reorg thread (799657) converted
  as 12 DONE steps plus the current one.
- The session brief's `effort` was checked by a unit test, not end to end (the local brief endpoint needs
  launcher credentials).

#### Phase 2: close-out moves the Effort along

- `CloseOutService` (used by the web close-out preview and the MCP `close_out_action`): when the action
  closed belongs to an Effort, the preview asks **"Goal met?"** and shows the step that comes next.
  - **Not met:** mark the step DONE, make the next step CURRENT, and create its action today as a follow-on
    with `effortId` and `effortStepId` set (or Might today if the day is full, under the existing rules). The
    agent may edit the plan in the same close-out.
  - **Met:** mark the remaining steps DROPPED (goal met), and make Conclude current.
  - **Conclude:** record the outcome, settle each follow-up (create the action, Effort or capture), set the
    Effort to concluded, and offer to start the project's next queued Effort.
  - Write a log line for each.
- Update the `close-out` and `park` skills and the MCP guidance text so agents use this path.
- **Verify:** run a 3-step Effort through to Conclude locally, both from the web and through the MCP.

**Phase 2 as built (5.38.0).** `org.dandeliondaily.efforts.service.EffortCloseOut` holds the rules;
`CloseOutService` calls it, so the web close-out, MCP `close_out_action` and `/close-out` behave the
same. The close-out JSON has a new `effort` part: `goalMet`, `operations`, `outcome`, `followUps`,
`startNextQueued`. Migration `src/db/v5.25.sql` only adds an index (see below). Choices made while
building, open to review:
- Closing a plan step without `effort.goalMet` is refused with a message telling the agent to ask
  "Is the goal met?". The web form asks it as a required yes/no.
- The next step's action: when the close-out gives successors, the first one becomes the step's action;
  when it gives none, Dandelion makes one from the step's text for today, MIGHT when today's open
  time is less than its estimate (WILL otherwise). Its brief names the Effort and the step and carries
  the outcome note. `noSuccessor` leaves the step current with no action.
- Goal not met with no steps left before Conclude is refused: add a step or say the goal is met.
- Goal met drops the steps left with the reason "goal met"; Conclude becomes current and the next
  action is "Conclude <Effort name>".
- A close-out can carry plan edits, limited to add, split, reword, move and drop step, add follow-up
  and note. Status, budget and the rest stay in `update_effort`.
- Conclude refuses `goalMet: false`, needs every open follow-up settled, and takes the outcome note as
  the outcome when `effort.outcome` is blank. ACTION follow-ups become WILL actions (undated unless
  given a date), CAPTURE ones undated WOULD_LIKE_TO actions; both follow the Conclude action. EFFORT
  makes a new queued Effort named by the follow-up. Dandelion has no separate project capture, so
  CAPTURE is an action.
- `startNextQueued` starts the project's first queued Effort: ACTIVE, its first step current, and
  that step's action made for today like any next step. The preview names the queued Effort in
  `nextQueuedEffort` so the agent can ask.
- The preview's `confirmRows` includes `{effortId, asOf}`; apply refuses when the Effort changed since
  the preview or the ref is missing.
- The session brief's `effort` has a `howToClose` line; `/close-out` and `/park` (in
  `~/.claude/commands`) were updated by hand, since their installer isn't in this repo.
- Found while testing: `bill_entry` had no index on `action_next_id`, so each Effort's minutes-used sum
  scanned the whole table (about 1 second per Effort locally) and `get_planning_context` for one day
  took 42 seconds locally (4 with the index). `v5.25.sql` adds `idx_bill_entry_action`.
- Verified locally: through the MCP, a 3-step Effort went step 1 (not met, auto next action, MIGHT)
  -> step 2 (met, agent's own successor, step 3 dropped) -> Conclude (follow-up as an action, next
  queued Effort started); unsettled follow-ups, a missing goalMet and a missing Effort confirm ref are
  refused. Through the web form, the queued Effort went step 1 (not met) -> step 2 (met) -> Conclude.
  An ordinary close-out is unchanged.

#### Phase 3: the Effort on FocusServlet (context row and drawer)

- A new **Effort** row in the context strip, shown when the current action belongs to an Effort (or to a
  follow-on thread, with "Make it an Effort"). The drawer uses the existing drawer pattern (see
  `Focused Action Redesign.md`) and its own renderer class, not more code in
  `FocusedActionPageRenderer`.
- Small edits in the drawer: reword or reorder steps, add a follow-up, change the due date or budget. Larger
  plan edits are done with the agent.
- A section on the project page listing its Efforts (active, queued with a drag order, recently concluded).
- **Verify:** on the local deploy, using a converted real thread.

**Phase 3 as built (5.39.0).** No schema change. `org.dandeliondaily.efforts.render.FocusEffortRenderer`
draws the Effort row, its drawer and its script; `FocusedActionPageRenderer` only calls it.
`ProjectEffortsRenderer` draws the project page section. Both write through a new
`EffortServlet` (POST, JSON), which calls `EffortService` as MCP `update_effort` does and refuses a
stale page (the Effort's asOf). Choices made while building, open to review:
- **The row** sits between Notes and History. Its heading shows steps to goal, budget used and the
  due date (amber past 80% of the budget); below that, the Effort's name with "step X of Y", then the
  next step. It takes its own height rather than an equal share, and the page's fit script hides the
  "Next" line first when space is short. On a short window (about 800px) the left column already
  scrolled with Notes and History; it still does.
- **The drawer** shows the goal and done-when, due date and budget (editable, saved together, only
  what changed), the steps (done and dropped ones folded, the current one marked "this action" or
  "current", Conclude last in italics), the follow-ups with an add box, and the last 12 log lines.
  Each to-do step has move up/down and reword buttons on hover; move stops at done steps and at
  Conclude. Adding, splitting and dropping steps are left to an agent, as planned. After a save the
  page reloads and the drawer reopens.
- **Make it an Effort:** when the action continues a thread and no action in it belongs to an Effort,
  the row offers it. The drawer form takes name (the action's text by default), goal, done when, due
  date, budget (work only) and optional steps still to come, one per line.
- **Project page:** an Efforts section under Project Information, shown only when the project has
  any: running Efforts (step, time, due), the queue (drag to reorder; saved as queue_position), and
  Efforts concluded in the last 30 days with their outcome. New Efforts aren't created here.
- Verified locally: the converted admin-reorg thread (Effort 4) shows the row and drawer; move,
  reword, follow-up, due date and budget saved (and a stale page refused); the offer appeared on a
  real 4-step thread and made Effort 8 from it, and was hidden on a thread already in an Effort;
  the project page listed running and queued Efforts and a drag in Chrome reordered the queue.

#### Phase 4: Lanes replace the switch bar and the Agent bar

- **Migration:** `day_lane` (web_user_id, lane_date, slot 2–4, project_id), so picks are kept per day. The
  defaults come from the last day that has picks.
- **`LaneService`** sorts today's actions into lanes by the rule above, including the personal Morning /
  Afternoon / no-slot filter, and adds the agent state from `AgentBarService`'s stored state. The MCP
  `get_planning_context` returns the same lanes.
- **Row 1** (five lane tiles, keys 1–5) and **row 2** (the selected lane's tiles) replace `fa-switch-bar` and
  the Agent bar. Check first what the switch bar does besides switching (such as returning after a meeting,
  or the switch-blocked flash), and keep those behaviors.
- The **Today's lanes** drawer: pick or swap projects, see each pick's running Effort and queue, start
  today's step or the next queued Effort.
- **Phase 0 check, done first:** whether today's page shows personal items with no time slot. They should
  show, treated as Afternoon.
- **Verify:** on the local deploy against today's data, checking that each action is in exactly one lane, and
  that a picked project with nothing today turns amber. Then try it on production; Nathan expects to judge
  the layout there.

**Phase 4 as built (5.40.0, migration v5.26).** `day_lane` keeps each day's picks (web user, workspace,
date, slot 2–4, project). A day with no picks shows the last earlier day's; changing one writes all of
today's. `LaneService` (org.dandeliondaily.lanes.service) sorts and starts; `LaneServlet` (GET the lanes,
POST pick / startStep / startQueued) and MCP `get_planning_context` (a `lanes` part when the range
includes today and nothing is filtered) both read `LaneService.build`. The page draws the lanes with
`js/focus-lanes.js` and `css/focus-lanes.css` (palette colours, so dark mode follows), from the lanes
printed with the page and then a fresh read every 10 seconds (every minute while hidden), as the Agent
bar did. Choices made while building, open to review:
- **Phase 0 check:** personal items with no time slot already show, as Afternoon
  (`DashboardActionOrdering.getPersonalBucket`). The lanes use that same rule, so overdue Wake and Evening
  items come in as Morning and Afternoon, as on the dashboard.
- **The day's actions** are the Today column's (`buildOrderedCycleList`), plus Would-like items dated
  today or earlier, any action with a live agent session (whatever its date), the current action, and
  agent sessions closed in the last 30 minutes (shown done, with the actions that follow them).
  **Meetings are in no lane:** they keep their place on the right and in the day strip.
- **Row 1:** Work hygiene shows "N of M today" and the next item; a picked lane shows ◆ needs you,
  ● working, ○ ready and "Effort · N to goal"; with nothing open today it turns amber ("⚠ Nothing today")
  and clicking it opens the drawer; an empty slot says "Choose a project"; Other shows its counts and
  personal count. A dot marks the current action's lane. A "Lanes…" button opens the drawer.
- **Row 2** groups agents that need you, then working agents, then the rest in the day's order, closed
  last. In Other the rest is grouped by project, then personal Morning, then Afternoon, each with a small
  side label. Tiles show the agent state, "Effort · step X of Y · N to goal" or "thread · step N",
  might / would like, and days late; the current one shows its minutes today and "timing". Stale agent
  tiles keep the × (mark the session ended).
- **Kept from the old rows:** Alt+1..5 now chooses a lane (it used to jump to a switch slot); clicking a
  tile goes through switchAction, so a running clock moves with it and the action comes to today. The
  switch bar's slot tracking, the Agent bar (FocusAgentBarRenderer, the agentBar endpoint) and
  FocusSwitchSlotService are removed. The "refused while typing" flash went with the slot keys: choosing
  a lane doesn't leave the page.
- **Today's lanes drawer:** a project list (active work projects) per slot; picking a project already in
  another slot swaps the two. For each pick: the running (or paused) Effort with its current step and
  **Start today's step** (moves the step's open action to today, or makes a work action for the step and
  links it), or **Go to today's step** when it is already in today's lanes; the queue, and **Start
  "name"** for the next queued Effort when none is running. Both then switch to the step's action.
- Verified locally on today's data (copy of production): all 97 of the day's actions in exactly one lane;
  picks, a swap and a refused personal project; a picked project with nothing today amber in the page and
  in MCP; Start on a queued Effort made and linked step 1's action and logged it; Start today's step
  moved an overdue step action to today; in Chrome, the amber lane opened the drawer, a pick in the drawer
  updated the lanes, Alt+5 chose Other, and a tile switched the action and its lane.

#### Phase 5: the weekly picture

- The weekly review (the `dandelion-reports` skill and `get_work_day_review`): for each project, the Efforts
  concluded, running and queued, and work projects not picked all week.
- The weekly report lists concluded Efforts with their outcomes.
- **Verify:** by running a weekly review after a week of use.

#### Later, not planned yet

- Sharing Efforts with shared projects.
- A per-template switch, "show in its project's lane", if a work template ever belongs there.
- Personal Efforts on a phone surface.

---

## Background: how this was decided

The sections below are the original review and options, kept as the record of why. The option chosen is
C. A, B and D were set aside: A (pre-created blocked actions) is too heavy for plans that change; B (a plan
file on disk) can't be seen by FocusServlet; D (nested projects) would mean redesigning every screen to tell
short projects from long ones, and shared projects already cover grouping.

### 1. The problem

An **action** is what Nathan might do in a day. A **project** is an area he works in for 3 to 12 months.
Much of his work is in between: a goal that takes a handful to a few dozen steps over days or weeks, with
an agent helping at each step. Dandelion only sees the step in front of it, not the goal, the plan, or
how far along it is.

What Nathan wants from the middle level:

- a **goal**, and when it has to be done by
- a **plan** with numbered steps that can change as the work goes, without replanning in Dandelion every time
- knowing the **current step** and the steps coming up
- a **time budget**: how much of his time the whole thing could and should take, set against the time
  actually spent
- a **progress log**
- on **FocusServlet**, his main working surface: which step he's on, what's next, the goal, and time spent
  and remaining
- not having to schedule and estimate every step up front: one thread he can pick up by one end

---

### 2. How the work runs today

1. Nathan and an agent write a plan and save it as markdown (usually `docs/plans/*.md` in the repo, or a
   file in the brain or project folder).
2. He asks for one action, for the first step only.
3. He starts the step through an Action Session. The agent works, Nathan gives feedback and approves, the
   plan file is updated, and **close-out** creates the next action as a follow-on of this one
   (`followsActionNextId`).
4. Repeat until the plan is done.

**This is common.** In the local copy of production there are 218 follow-on links since this started on
2026-11-04. Most threads are 2 or 3 steps, but 7 ran 8 or more:

| First step | Project | Steps | Days worked |
|---|---|---|---|
| create plan of fixes to make | Repository | 25 | 4 |
| Inventory Funding Diversification materials | Funding Diversification | 14 | 7 (Nov 25 – Dec 17) |
| create a plan on how to improve the admin screens | InteropHub | 13 | 4 |
| Build Small Group Topic Reference type | InteropHub | 13 | 4 |
| Buy the Kinquery server and set up Zoho | Family and Friends | 9 | 2 |
| setup Tietgen work | Family and Friends | 9 | 2 |
| Claim the Kinquery name and domain | Family and Friends | 8 | 2 |

The Funding Diversification thread shows the pattern: an inventory, then "propose, then set up", then a
run of "Build topic 202 / 204 / 205 / … / 212", one step at a time over three weeks. Nearly every step's
notes name a `.md` file. The plan was in that file, and Dandelion saw only a chain of single actions.

**Where it breaks:**

- **The goal can't be seen.** On FocusServlet the step looks like any other action. The goal is somewhere
  in a markdown file Dandelion can't read.
- **"Where am I?" can't be seen.** FocusServlet already shows the thread's *earlier* steps (via
  `ActionThreadService`), but nothing ahead: not the steps left, the step number, or the end.
- **No budget or deadline for the whole.** Estimates and dates are per step. Nothing says "this should take
  about 6 hours and be done by Jan 15", so nothing can say "4.5 hours used, about 1.5 left, on track".
- **The first step is the only handle.** A thread has no name of its own. It's identified by its first
  action's description, which is often "create a plan…".
- **Planning reads can't see it.** `get_planning_context`, the daily report and Plan Ahead see steps, not
  efforts. A three-week effort is invisible in planning.

---

### 3. What Dandelion already has

| Piece | What it gives | What it lacks for this |
|---|---|---|
| **Follow-on chain** (`followsActionNextId`, `ActionThreadService`, shown on FocusServlet and in MCP) | A real thread: earlier steps with what was done, outcome notes and minutes. Close-out already creates the next step. | Only looks backward. No name, goal, budget, deadline or plan. The thread exists only as a chain of links. |
| **Waits on / blocking** (`action_next_blocker`, `ActionBlockerService`) | Create later steps now, with no date. When the step before is done, the next comes back today on its own. Close-out previews what it would unblock. Up to 10 blockers per action. | Every later step has to exist as an action, so changing the plan means editing, cancelling, reordering and re-linking actions. Not used yet (0 rows locally). |
| **Action fields** (`nextDeadlineDate`, `nextTargetDate`, `nextTimeEstimate`, `goalStatus`) | A deadline, a target date, an estimate and a goal status on one action. | They describe one day's step, not the whole effort. |
| **Project fields** (`outcomeText`, `successCriteriaText`, `currentFocusText`, status, folders, narratives, AI thoughts, captures, review cadence) | Most of what a "goal holder" needs: outcome, success criteria, current focus, a log (narratives) and closing. | Projects are long-lived areas, flat (they can't be nested), and tied to billing, workspaces and InteropHub sync. No budget or step plan. |
| **action_set** | Links the twins of one action recorded in two spaces. | Not for linking across time. Ruled out. |
| **Templates** | Recurring work. | Recurring, not one-off sequences. |

So the parts are there: a backward thread, forward blocking, goal-like fields on projects. Nothing holds the
effort as a whole.

---

### 4. Options

#### Option A: Pre-create the steps as blocked actions (the idea Nathan set aside)

When the plan is made, create every step as an action, each waiting on the one before. Only the first has
a date.

- **Gets:** upcoming steps are visible ("waits on" lists them), each step comes up today on its own when the
  one before is done, and it all works today with almost no new code.
- **Costs:** the plan lives in Dandelion as actions, so **every plan change is action surgery**: rename,
  cancel, insert, re-order, re-link. Plans change a lot (the Repository thread grew to 25 steps). Each step
  needs a description now, and cancelled or replaced steps pile up. Still no goal, budget or deadline for
  the whole, still no name for the thread, and the markdown plan and the actions can drift apart.
- **Could be made easier:** a "replace remaining steps" operation (give the new list of steps, and Dandelion
  cancels, renames and creates actions to match). That's a real feature, and it still leaves the
  goal-and-budget gap.
- **Verdict:** good for a short, fixed sequence. A poor fit for plans that change as you work, which is the
  usual case here.

#### Option B: A plan file plus the thread (the lightest new thing)

Keep the plan in markdown. Formalize the thread that already exists and have Dandelion read the plan.

- Add a `planRef` to the thread: a path or URL of the plan file. Plans follow a convention: a goal line, a
  due date, a budget, and a numbered step list with done marks.
- FocusServlet shows "Step 5 of 9 · next: …" from the plan, and adds up time from the follow-on chain.
- **Gets:** the plan stays as easy to change as it is now, and the agent edits it exactly as it does today.
- **Costs:** **Dandelion's server can't read files on Nathan's PC.** The plan would have to be pushed to
  Dandelion (by close-out or `dsession`), so there are two copies that can drift. The goal and budget sit
  in a file format Dandelion has to parse. Planning reads and reports still see no "effort" record. A
  thread still has no identity apart from its first action.
- **Verdict:** closest to how it works now, but it leans on a file Dandelion doesn't own. It works best as a
  *step on the way* to Option C.

#### Option C: A new middle-level record (working name **Effort**; see open questions for names)

A small new record under a project:

| Field | Purpose |
|---|---|
| name, project | e.g. "Funding Diversification topics", in Funding Diversification |
| goal (and optional success criteria) | what done looks like |
| due date | when it has to be done |
| time budget (minutes) | how much of Nathan's time it should take overall |
| plan (markdown text, kept in Dandelion) | numbered steps, freely editable by Nathan or an agent; versions kept |
| current step | which plan step the open action is for |
| status | active / paused / done / dropped |
| log | progress entries (close-out writes one per step, like History) |

Actions get an `effortId`. **Only the next step is ever a real action**, which is what Nathan does now.
Close-out (UI and MCP, one shared service) marks the step done in the plan, writes a log line, moves the
current step on and creates the next action. Time spent is the sum of the effort's actions' time. Budget
left is the budget minus that.

- **FocusServlet:** a new row in the context strip, *"Effort: Funding Diversification topics, step 5 of 9 ·
  3h 10m of 6h · due Jan 15"*. It opens a drawer with the goal, the plan with the current step marked, and
  the log.
- **MCP:** `get_planning_context` lists active efforts with their next step, budget left and due date, so
  planning can see "this effort is behind" without counting steps. `close_out_action` takes an
  "update plan" edit.
- **Markdown still works:** the plan *is* markdown, just held in Dandelion. A repo design note
  (`docs/plans/X.md`) can still be the deep design. The effort's plan is the short list of steps and a
  link to it.
- **Gets:** everything on Nathan's list, a name and identity for the thread, a plan that changes without
  action surgery, and planning and reports that can see efforts.
- **Costs:** a new table, model and service, UI (FocusServlet drawer, a small effort page or panel on the
  project page) and MCP changes. Deciding where the plan's authoritative copy lives (see open questions).
  One more concept for Nathan, and for future users, to learn.

#### Option D: Nested projects (a short-lived child project)

Let a project have a parent. An effort becomes a child project, closed when the goal is done.

- **Gets:** reuses a lot right away: outcome and success criteria (the goal), current focus, narratives
  (the log), captures, AI thoughts, folders, a closed status, the project's action list. Feels natural: "a
  small project inside a big one."
- **Costs:**
  - Projects are **flat everywhere today**: project lists, the dashboard, Plan Ahead, reports and the daily
    or weekly narrative, billing (`billCode`, budgets, time allocation), workspaces, linked-project twins
    and InteropHub sync all assume one level. Each would need a rule for children (inherit the bill code?
    roll time up? show children or hide them?). That's a wide change.
  - **Still missing the new parts:** a time budget, a due date and a step plan with a current step. Those
    would have to be added to projects as well, so D is really "C's fields on a project, plus nesting."
  - Short-lived projects would clutter project lists and project reviews unless they're hidden or folded
    under their parent.
  - The review cadence, narratives and so on are built for long areas. Most would be noise on a
    two-week effort.
- **Verdict:** appealing because of reuse, but nesting is the expensive part, and it doesn't give the plan,
  step or budget for free. Worth it only if Nathan wants nesting for other reasons too (for example,
  sub-areas of AIRA work).

#### Comparison

| | A blocked actions | B plan file + thread | C Effort record | D nested project |
|---|---|---|---|---|
| Plan easy to change | ✗ action surgery | ✓ | ✓ | depends (needs C's plan field) |
| Goal, due date, budget | ✗ | in the file | ✓ | goal ✓, the rest needs adding |
| Current and upcoming steps on FocusServlet | ✓ (as actions) | ✓ (parsed) | ✓ | needs adding |
| Only the next step on the schedule | ✗ (all exist, undated) | ✓ | ✓ | ✓ |
| Visible to planning and reports | as single actions | ✗ | ✓ | ✓ as projects |
| Size of change | small | small to medium | medium | large |
| New concept to learn | none | small | yes | none, but projects get more complex |

---
