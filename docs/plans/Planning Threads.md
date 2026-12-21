## Thinking: a level between an action and a project

Status: **direction chosen (Option C, "Effort"), details still open.** This note comes from Dandelion
action [799740](https://dandelion-daily.org/FocusedActionServlet?completingActionNextId=799740) (2026-12-21).
It describes how Nathan works through multi-step work today, what Dandelion already has for it, and the
options for a new middle-level concept. No code or data has changed.

### Decisions (settled 2026-12-21)

- **New concept: Effort** (Option C). It sits between an action and a project. "Effort" is the name.
- **The plan lives in one place: in Dandelion.** Not on the drive, not mirrored. FocusServlet needs the
  current step and what's ahead, not the whole plan. Agents read and edit the plan through the MCP or
  `dsession`. A long design document in a repo (like `docs/plans/*.md` for code work) can be linked from an
  Effort as reference, but it doesn't hold the step list.
- **Not A** (pre-created blocked actions): too heavy for plans that change. Blocking stays for real
  dependencies on other people or things.
- **Not B** (plan file on disk): FocusServlet can't see a file on the drive.
- **Not D** (nested projects): projects are heavy, and nesting would mean redesigning every screen to tell
  long-term projects from short-term ones. Nesting hasn't been needed: shared projects cover grouping, and
  will cover sharing later.

---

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

### 5. Leaning (for discussion, not decided)

**Option C, built small**, possibly reached through B:

- Start with the record holding name, goal, due date, budget, plan markdown, current step, status and log,
  plus `effortId` on actions. Show it as one row and drawer on FocusServlet, and have close-out move the
  step on. That alone answers "which step am I on, what's next, what's it for, how much time is used and
  left."
- Turn existing follow-on chains into efforts only when Nathan wants to (the 7 long threads above are the
  test set).
- Keep A's blocking for what it's good at: a real dependency on someone or something else, not plan steps.
- Leave nesting (D) as a separate question about areas, not about efforts.

---

### 6. Open questions for Nathan

1. ~~Name~~: settled, **Effort**.
2. ~~Where the plan lives~~: settled, **in Dandelion only**.
3. **Budget meaning.** Nathan's attention only (like action estimates), so agent run time doesn't count?
   Should Dandelion warn at, say, 80% of budget?
4. **Personal efforts.** Personal actions have no estimates. Does a personal effort have a budget, or only
   a goal and a due date?
5. **Does an effort ever span projects?** (The Kinquery threads ran in "Family and Friends". Is an effort
   always inside one project?)
6. **How formal are the steps?** Free markdown where Dandelion just finds the numbered list, or real step
   rows (number, text, done) that the agent edits one by one?
7. **Billing.** Does an effort take its project's bill code, with no billing of its own? (Assumed yes.)
8. ~~Nesting projects~~: settled, not wanted. Shared projects cover it.
9. **Efforts in shared projects.** When a project is shared later, are its Efforts visible to the people
   it's shared with? (Assumed yes, like its actions.)
