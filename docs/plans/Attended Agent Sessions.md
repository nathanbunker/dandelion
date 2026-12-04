## Plan: attended agent sessions, the Concurrent mode, and the Agent bar

Written 2026-12-04 from a design conversation with Nathan. Everything under "Decisions" is settled.
Builds on `Action Sessions and Agent Actions.md` (session links, launcher, bail/park/close-out) and
implements the **Concurrent** mode from `docs/action-attention-modes.md`.

### The need

Nathan now works alongside agents. He starts several development actions in Claude Code or Codex,
goes about his regular work, and checks in on them when he has time: the agent works, asks for
feedback, continues, and closes out, creating the next actions. He needs to:

- see which sessions are open, and which of them are waiting for him, by action id (to match
  windows);
- keep a queue of actions that are ready to start as attended sessions, separate from the switch
  bar;
- see the page update on its own when an agent closes out: the action drops off and its follow-ups
  appear.

These are neither unattended agent actions (`performedByAgent`, the overnight runner) nor ordinary
focus work.

### Decisions (settled)

**Concurrent is an attention mode on actions and templates**
- One field, separate from the verb (commitment and attention vary independently). Values for now:
  Focus (default) and Concurrent. Listen can come later.
- It is general: a concurrent action has every option any action has. It does not require a
  session. One that is never started stays in Ready until it is completed.
- Concurrent actions are **not shown in the switch bar** and are not picked by automatic
  next-action selection.
- **Estimates are attention time** (starting it plus checking in and reviewing), not how long the
  agent runs. They count toward the day's load like any other estimate. (MIGHT actions already show
  as things to do but don't count toward totals; nothing changes there, and concurrent MIGHTs behave
  the same.) Agents creating concurrent actions at close-out must
  estimate attention time (personal actions still carry no estimate).
- Close-out passes the mode on: next actions created from a concurrent action are concurrent by
  default, and can be changed in the close-out preview.

**Session state reports what a session is doing**
- States on the session link: `WORKING`, `WAITING` (needs Nathan), `ENDED` (window closed with no
  bail, park or close-out), plus the existing `BAILED` and `PARKED`. Today a closed window leaves
  the link `ACTIVE` (`LaunchService.java`, the session-end `touch` passes no state); that is fixed
  here.
- Claude Code hooks report state with one quick request each (no slow work in a hook):
  launch/`SessionStart` → WORKING, `UserPromptSubmit` → WORKING, `Stop` and `Notification` →
  WAITING, `SessionEnd` → ENDED.
- Codex: check whether its `notify` setting reports turn completion. Until it is confirmed, a
  session with no activity for a few hours shows as **stale**, with a one-click "mark ended".
- The launcher titles each Windows Terminal tab `#<actionId> · <project>` and passes the same text
  as Claude's `--name`, so the id in Dandelion matches the window.

**The Agent bar**
- On the Focused page only, layout C. (Layouts A and B are removed first; see Phase 0.)
- Sits below the switch bar. The action id is shown large on every tile. Groups:
  - **Needs you:** sessions in WAITING, longest-waiting first, with how long ("waiting 12m").
  - **Working:** sessions in WORKING, with age.
  - **Ready:** concurrent actions scheduled **today or earlier**, open, with no live session. Never
    later days.
  - **Closed:** actions closed since the page loaded, with the actions created by the close-out
    ("#798440 closed: #798470, #798471 created"), fading out.
- Clicking a tile opens that action on the Focused page (Start and Resume are there as now).
  **No "Start all":** Nathan starts each one himself after looking at it.
- **Live updates every 10 seconds** while the page is visible, slower when hidden: the page polls a
  small "events since N" endpoint. Closed tiles animate off; new Ready tiles slide in.
- **No browser notifications.**

**Events**
- A small per-user event table (action id, kind, short text, time), written by session-state
  updates and by `CloseOutService`. The UI and the MCP share that service, so an agent's close-out
  reaches the page with no extra work. Events are kept briefly (a few days).

### Phases

0. **Remove layouts A (Classic) and B (Timeline)** from the Focused page so the Agent bar is built
   once. The renderer branches on two booleans (`timeline`, `wrapUp`, about 14 places) plus the
   layout switcher and the saved preference, which defaults to A today; the default becomes C.
1. **Session states, hooks and tab titles.** Migration for the new states, hook scripts in
   `C:\brain\scripts\`, `ENDED` on session end, stale handling for Codex. Useful on its own.
   *Built 2026-12-04 (5.24.0, migration v5.19):* activity is its own field on the session link
   (`activity_state`, `activity_date`), not new values of `session_state`, so a Stop hook right
   after /bail can't erase BAILED (which drives "offer to finish or close out" on resume).
   WORKING comes from session-start, UserPromptSubmit and PostToolUse (so approving a permission
   flips it back); WAITING from Stop, Notification and PermissionRequest; ENDED from SessionEnd or
   the wrapper seeing the process exit (Codex too, so Codex needs no stale rule for ending).
   Codex 0.173 has UserPromptSubmit, PostToolUse, Stop and PermissionRequest hooks. Only the
   launch that owns the link can report; ENDED is final for a launch. Endpoint:
   `POST v1/launcher/launches/{id}/activity {state}`. Tab title and Claude `--name`:
   `#<id> · <project>`.
2. **Agent bar with Needs you / Working / Closed**, the event table and endpoint, and the 10-second
   refresh with animation.
   *Built 2026-12-04 (5.25.0, no migration):* no event table after all. The bar is built from stored
   state on each poll (`AgentBarService`): live sessions by activity, and Closed = actions with a
   reported session completed or cancelled in the last 30 minutes, with the open actions that
   follow them (`followsActionNextId`). So a completion from the web, the MCP or an agent shows the
   same way, with nothing for `CloseOutService` to write. Scoped to the page's active workspace,
   like the rest of the page. A session silent for 8 hours shows as stale with a × to mark it
   ended. Tiles link to the action (switching, like Up next).
3. **The Concurrent mode:** field on actions and templates (web form, `apply_changes`, reads,
   template generation), Ready group, kept out of the switch bar and next-action selection, mode
   carried through close-out, and close-out skills updated to estimate attention time.
   *Built 2026-12-04 (5.26.0, migration v5.20):* `action_next.attention_mode` (NULL/FOCUS or
   CONCURRENT; `ActionAttentionMode`). Set in the shared Edit Action dialog (next to Performed by,
   applied to linked twins), the Templates page, `apply_changes` create/update, `update_template`
   and close-out successors; read back as `attentionMode` in action reads, templates and the
   session brief. Template instances and linked copies copy it; follow-ups inherit it unless set
   (`ActionAttentionMode.inherit`, called from `ActionCompletionService.createFollowUp`, the
   sentence follow-up and `complete_action`'s `followUp`). Concurrent actions leave the switch
   bar, Up next and the automatic pick (Done, the queue filter), but stay on the day strip and in
   the day's load. Ready: open concurrent actions dated today or earlier with no live session,
   overdue first, MIGHT included and marked. The close-out command and skill on the PC say to
   keep the mode and estimate attention minutes.
4. **Day load:** make sure concurrent attention estimates are counted in the planning reads
   (`MCP-Feedback.md`, I-3).
   *Built 2026-12-04 (5.26.1, no migration):* the day strip and Plan Ahead already counted
   concurrent estimates like any other. `get_planning_context` (unfiltered) now returns `dayLoad`
   per day: availableMinutes, plannedMinutes split into meetingMinutes, focusMinutes and
   concurrentMinutes, openMinutes, mightMinutes and otherMinutes (not counted), unestimatedCount.
   It counts by the same rule as Plan Ahead's gauge (`TimeAdder.loadKind`, now shared).
   Production got 5.26.0 the same day (v5.19 and v5.20 applied) and the PC hooks were installed.

### Related idea, after this (not in scope)

**Minutes cleared today:** show how much estimated work disappeared from the day by completing or
cancelling actions (not by rescheduling), to make clearing the list feel like a game. It fits next
to the Closed group ("#798440 closed −45m"). To settle when it is designed: whether follow-up
actions created by a close-out are subtracted (net cleared) or shown separately (cleared vs added).
