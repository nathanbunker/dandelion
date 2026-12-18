# Moved Count: plan

Action [799607](https://dandelion-daily.org/FocusedActionServlet?completingActionNextId=799607), 2026-12-18. Plan agreed; build in an agent session.

**Status:** built in 5.36.0 (action [799642](https://dandelion-daily.org/FocusedActionServlet?completingActionNextId=799642)),
verified locally, WAR staged; production deploy needs `-Migration v5.23`. The optional
`action_change_log` row per move was left out. See `docs/MCP-Feedback.md`, "Moved count in 5.36.0".

## Why

Since 5.34.0 the MCP guidance says: "If an action has already been moved twice, don't move it again:
ask the person to do it now, drop it, or keep it as WOULD_LIKE_TO." Agents can only find that out by
counting `[Replan]` / `[Triage]` / `[Moved]` lines in the notes (104 actions have such lines), which
is unreliable. Dandelion should keep the count itself.

## What the code has today

- `action_change_log` exists, but it can't give the count:
  - MCP `apply_changes` writes 2,299 rows since 2026-09-30, but only `update_action` with no patch and
    no from/to dates.
  - Sundial (the personal app) writes `move` rows whose reason says "Moved from 2026-12-12 Afternoon to
    2026-12-14 Afternoon" (148 rows since 2026-11-12).
  - The dashboard, Plan Ahead, Focused Action and close-out paths don't log at all.
- `setNextActionDate` is called from 62 places across about 35 services. No bulk HQL update changes
  `next_action_date`, so every date change goes through a Hibernate entity update.
- Template instances are carried to the next working day by `TemplateGenerationService` (line ~228).
- Hibernate is 3.6, configured once in `CentralControl`. It supports an `Interceptor` whose
  `onFlushDirty` sees each entity's old and new values.

## Proposal

### What counts as a move

A move is a change of `next_action_date` **from a real date to a later date**, while the action is
open (not complete or cancelled), and the action is not a template instance (`template_action_next_id`
is null). It counts the same whoever makes it: dashboard, Plan Ahead, Sundial, MCP.

Not counted:
- Setting a first date (null to a date), or pulling an action earlier.
- Moving within the same day (bucket, order or time-slot changes).
- Template carry-forward. Routine instances aren't ideas being put off.
- An overdue action simply sitting overdue. Dandelion doesn't rewrite overdue dates for normal actions;
  it only counts when someone actually moves it.

Clearing the date to "no date" (backlog / WOULD_LIKE_TO) does not count: it's one of the three
outcomes the guidance asks for, not a deferral.

### Where it's stored

Two new columns on `action_next` (migration `v5.23.sql`, plus `ActionNext.java` / `.hbm.xml`):
- `moved_count` int not null default 0
- `first_scheduled_date` date null: the first real date the action was given, set once.

Kept current by **one Hibernate interceptor** registered in `CentralControl`: in `onFlushDirty`, if
`nextActionDate` went later under the rules above, increment `movedCount`; if `firstScheduledDate` is
null and a date is set, fill it. One hook means the 62 call sites can't drift and new screens get it
for free. (Deriving the count from `action_change_log` was rejected: most paths don't write it, and
making them all write dated patches is a far bigger change for the same result.)

Also have the interceptor's increment write one `action_change_log` row (`change_summary = 'move'`,
reason "Moved from X to Y") so there's a trail when a count looks wrong. Optional; cheap.

### Where it shows

- MCP reads: `movedCount` and `firstScheduledDate` on every action in `get_planning_context`,
  `search_actions`, `get_project_context` and the session brief. Omit `movedCount` when 0 to keep
  payloads small.
- MCP guidance: replace "has already been moved twice" with "has `movedCount` of 2 or more".
- `apply_changes`: no warning and no block. The count is only made visible.
- Dashboard: a small badge on the action (e.g. "moved 2x") once the count reaches 2, in the first
  release.

### Backfill

Start at 0 on release, with `first_scheduled_date` set to the current date for open actions. Neither
history source is complete (MCP rows have no dates; the dashboard never logged), so a backfill would be
partial and misleading. No seeding from the notes tags: everyone starts at zero.

## Build steps (one agent session)

1. Migration `v5.23.sql`; `ActionNext` field + mapping.
2. `ActionMoveInterceptor` registered in `CentralControl`; unit test for the rules (later / earlier /
   same day / null / template instance / closed).
3. Expose the fields in the MCP read DTOs and the brief; update the MCP guidance text.
4. Dashboard badge.
5. Bump version, deploy locally, move an action twice from the dashboard and once over local MCP,
   check the count; note in `docs/MCP-Feedback.md`.

## Decisions (Nathan, 2026-12-18)

1. Clearing the date (to backlog) is not a move.
2. Template instances are excluded.
3. No backfill: every action starts at 0.
4. Dashboard badge is in the first release.
5. `apply_changes` gives no warning; the count is only shown.
