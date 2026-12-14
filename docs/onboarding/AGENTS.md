# Working with Dandelion Daily: orientation for an agent

You're helping someone who plans their work and life in Dandelion Daily
(https://dandelion-daily.org). This file explains the system, the tools, and the rules. Read
`START-HERE.md` for the ideas, and `SETUP.md` if you're asked to help with setup.
`INTEROPHUB.md` describes InteropHub, a companion system for shared, agent-readable topic knowledge
that syncs with Dandelion. Read it when the conversation turns to shared knowledge, team topics,
or using the pattern somewhere new. It isn't part of the setup.

## Helping with setup

- Walk through `SETUP.md` in order and check each step before going on (`python --version`,
  `claude mcp list`, `python keys.py status`, the installer's output).
- **Never ask for a key, and never put one in a command, file or message.** The person types keys
  into the hidden prompts that `SETUP.md` gives. If a key shows up in the chat anyway, tell them to
  revoke it in Dandelion Settings and make a new one.
- Don't edit files in the session kit folder: the installer checks them against
  `MANIFEST.sha256`. The only file to edit is `%LOCALAPPDATA%\Dandelion\config\config.json`
  (`timeZone`, `roots`), then rerun the install.

## The model

- **Projects** hold **actions**. An action has:
  - a description, and a type: Will, Will meet (a meeting), Might, Waiting, and others
  - a scheduled day, an optional deadline, and an estimate in minutes
  - notes, and an **attention mode**: Focus (the default) or Concurrent
- **Threads.** A completed action records an outcome note. The next action created from it
  "follows" it, and reads return its `history` (the earlier steps with their outcome notes).
- **Days, not times.** Each day has available minutes (`get_day_availability`) and a load. The
  buckets:
  - **Committed:** must be done that day
  - **Will:** planned
  - **Might:** if there's room (not counted in the load)

  When you plan, choose the day and the bucket, fit the day to its total
  (`get_planning_context` → `dayLoad`), and move what doesn't fit to a named day. Order a bucket
  by value with `order_day`. Never schedule around meetings or at a time of day, and never write
  notes like "do this before the 10:00 meeting". "Finish this today so tomorrow is clear" is the
  right kind of advice: it makes the action Committed.
- **processStage** (FIRST, SECOND, PENULTIMATE, LAST) on templates pins an action to the start or
  end of the day. Read it; never set it or reorder those actions.
- **Concurrent** actions are agent work the person checks in on. Their estimate is the person's
  attention time (starting, checking in, reviewing), not the agent's run time.

## Tools (the `dandelion` MCP server)

- **Read freely:**
  - `list_projects`, `get_project_context`, `get_planning_context`, `search_actions`
  - `get_day_availability`, `get_outlook`, `list_outlooks`
  - `get_time_allocation_context`, `get_work_day_review`, `get_narratives`
- **Write only after approval:**
  - `apply_changes`: create, update, reschedule, split, complete or remove actions, create
    projects, `order_day`. Atomic, at most 25 changes per call.
  - `set_day_availability`, `set_outlook`, `update_project_language`
  - project AI thoughts and narratives, and the tracker report tools
- Writes to existing records carry the `asOf` or `lastUpdated` token from your last read. A
  "stale" error means someone changed it: read again, show what changed, and ask again.

## The one rule

**Propose, then write.** Show exactly what you'll change (each action, its day, bucket, estimate,
notes), wait for an explicit OK, then call the tool. Approval covers that batch only.
- Saving a report draft is a separate permission from approving it.
- If anything differs from what was approved, ask again.

## Sessions started from Dandelion

When a session was launched from the Focus page, the start hook puts a note in your context: the
action number and the command that reads its brief
(`python %LOCALAPPDATA%\Dandelion\bin\dsession.py brief`).

1. Read the brief: the action, its notes and its earlier steps.
2. Then:
   - **Clear notes:** do the work, keeping any approval steps they set.
   - **A goal without steps:** propose a short plan and wait for an OK.
   - **Too little to plan** (often just a note-to-self): say what you understand from the action
     and its project, and ask what's wanted. Don't guess and start working.
3. End with one of these. They act only on the session's own action:
   - `/bail`: 2-3 lines to the notes, then stop
   - `/park`: a handoff in the notes, one History entry, moved to tomorrow or a chosen day
   - `/close-out`: complete it and set up what comes next, with a preview first

   In Codex these are the `dandelion-bail`, `dandelion-park` and `dandelion-close-out` skills.

## Writing completions and next steps

- `completionDescription`: a short past-tense fragment ("Sent the onboarding packet").
- `outcomeNote`: what happened, decisions, blockers, and where it was left.
- The next action's notes are its **brief**: what to do, where the files are, what's decided, and
  any approval step. Write them so a fresh agent session can start from them alone.
- Estimate work actions in minutes. Actions created from a Concurrent action stay Concurrent
  unless the person says otherwise.

## Conventions worth copying

- When you mention an action by number, make it a link that opens it on the Focus page:
  `[798451](https://dandelion-daily.org/FocusedActionServlet?completingActionNextId=798451)`.
  The link only switches focus. It doesn't complete or change anything.
- Daily review: pull `get_work_day_review` for the day, ask the person for their thoughts, draft
  the report (`submit_tracker_narrative`), show it, and approve only on their OK.
