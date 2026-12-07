# Close-out preview fixes: proposal

Status: **proposal, waiting for Nathan's OK** (action 798865, 2026-12-07). No code has changed.

## Why

On 2026-12-04 (action 798854) a close-out created successor 798864 with `nextActionType: MIGHT`. The
preview's `after` showed description, date, status and estimate but not the type, and the apply result
returned only ids, so the agent had to run `search_actions` afterwards to confirm it was a MIGHT. It also
had to find the field name `nextActionType` in the MCP schema, because the close-out skill's JSON example
leaves it out.

Goal: from the preview and the apply result alone, an agent can see exactly what each row will be (or
became), including its type and the dashboard bucket it lands in.

## What I found in the code

| Item in the notes | Today |
|---|---|
| 1. Preview shows the type | `CloseOutService.rowMap` puts only description, scheduledDate, status, attentionMode, estimateMinutes in `after`; `before` has description, scheduledDate, status. No type, no bucket. |
| 2. Apply returns after-state | `apply` returns `closedActionNextId`, `successorActionNextIds`, `changedActionNextIds`: ids only, no `asOf`. |
| 3. Validate the type | **Already done.** Preview rejects an unknown type (`Unknown action type "Might".`, case-sensitive). Missing: the row doesn't say when WILL was used as the default. The accepted list leaves out GOAL and OVERDUE_TO, which apply_changes accepts. |
| 4. One set of type codes | close_out_action: free string, "default WILL". apply_changes `create_action`/`update_action`: enum of the 12 `ProjectNextActionType` codes. apply_changes `followUp`: free string, **"Defaults to W (will)"**, which is wrong: the code defaults to `WILL`, and `W` is rejected. `split_action.newActions`: free string, no hint. |
| 5. Skill | Claude `close-out.md` and Codex `dandelion-close-out/SKILL.md` (in `C:\brain\scripts\dandelion-sessions\commands`) show no `nextActionType` in the JSON example or in the "show the person" line. |
| 6. Brief | `SessionCommandService.brief` returns status, performedBy and attentionMode, but not `nextActionType` or `dashboardBucket`. |

Close-out successors can only set description, scheduledDate, notes, nextActionType, estimateMinutes and
attentionMode. They don't take deadline/target dates, performedBy, linkUrl or timeSlot (apply_changes'
`followUp` does). The preview should show what a successor will actually get, not add new inputs here.

## Proposed changes

### A. Server: close-out preview (CloseOutService, CloseOutJson)
1. Every row's `before` and `after` gets `nextActionType` and `dashboardBucket` (the same label
   `get_planning_context` and `search_actions` use, e.g. "Might"). New successors compute the bucket from
   a transient action, without saving it. Closed and cancelled rows get `dashboardBucket: null`.
2. A successor with no `nextActionType` shows `"nextActionType": "WILL", "nextActionTypeDefaulted": true`,
   so the agent can say "WILL (default)".
3. Successor `after` also shows `attentionMode` always (today only when set) and `notesLength` (not the
   whole notes), so the person sees the brief was carried.
4. Accept the same 12 codes as apply_changes (add GOAL, OVERDUE_TO) via one shared validator, and on an
   unknown value list the valid ones in the error: `Unknown action type "Might". Use one of: WILL, MIGHT, ...`.

### B. Server: close-out apply result
Keep the three id fields (existing agents read them) and add `rows`: for the closed action, each
successor and each changed row, the after-state read back from the database: `actionNextId`, `role`,
`asOf` (new), `description`, `nextActionType`, `dashboardBucket`, `scheduledDate`, `status`,
`estimateMinutes`, `attentionMode`. Same shape as the preview's `after`, so an agent can compare them
and use the new `asOf` for follow-up changes without another read.

### C. Server: one set of type codes in the MCP schemas
- close_out_action `successors[].nextActionType`: enum of the 12 codes, "default WILL".
- apply_changes `followUp.nextActionType` and `newActions[].nextActionType`: the same enum; fix
  "Defaults to W (will)" to "Defaults to WILL".
- One helper (e.g. `ProjectNextActionType.ALL` + `isValid`) used by both CloseOutService and
  McpApplyChangesService, so the lists can't drift again.

### D. Session brief (SessionCommandService.brief)
Add `nextActionType` and `dashboardBucket` to the brief's `action`. dsession.py passes the JSON through, so
it needs no change.

### E. Skills (dandelion-sessions, Claude and Codex close-out)
- JSON example: add `"nextActionType": "WILL"` to the successor, with one line: "the type sets the
  dashboard bucket; use MIGHT for if-there's-room work, COMMITTED_TO for must-do-that-day; omit for WILL".
- Step 5: show the type in each line, e.g. `Upgrade step 4: fix admin sign-in (33 chars, 20 min, MIGHT)`,
  and for rewrite/reschedule rows show the type when it differs before and after.
- Step 6: report from the apply `rows` (ids with their type and date), not just "done".
- Install with `update.ps1` as usual.

## Compatibility

- All changes add fields; nothing is removed or renamed. Old agents ignore the new keys.
- Turning the close-out `nextActionType` into an enum only changes the schema an MCP client sees; the
  server already rejected unknown values, so no valid call breaks. GOAL and OVERDUE_TO become accepted.
- The web close-out view (`CloseOutServlet`) reads the `Row` fields directly; it keeps working and could
  show the type later (not in this change).
- The installed skills and the server can update in either order: the new skill text only asks agents to
  show fields that, before the server deploy, are simply absent.

## Build actions after the OK

1. Server A-D, with tests in `SessionRulesTest` / `ActionSessionsPersistenceTest` (type in preview,
   defaulted flag, bad type lists valid codes, apply rows carry asOf and type). One release (5.30.x).
2. Skills E, installed with `update.ps1`, then one close-out run with a MIGHT successor to verify the
   preview and apply show it.

## Progress

- 2026-12-07 (action 799270): E written and installed (Claude `close-out.md` and Codex
  `dandelion-close-out/SKILL.md`, identical bodies; `install.py verify` passes). The 2026-12-06 local
  edit to the installed Claude close-out (personal/recurring flow, "no next action" by default) is now
  in the source for both. Not yet verified end to end: production was still 5.30.1 without A-D.
- 2026-12-07 (action 799269): A-D built in 5.30.3. `ProjectNextActionType.ALL`/`isValid`/`unknownMessage`
  is the one validator (CloseOutService and McpApplyChangesService; errors list the 12 codes). Preview rows
  carry `nextActionType` + `dashboardBucket` before/after (bucket from a transient copy for new and
  rescheduled/unblocked rows; null once closed/cancelled), `nextActionTypeDefaulted` and `notesLength` on new
  actions. Apply keeps the id fields and adds `rows` read back after flush/refresh. close_out_action,
  apply_changes followUp and split_action newActions use the enum ("Defaults to WILL"). Brief adds
  `nextActionType` + `dashboardBucket`. Tests: SessionRulesTest (codes + schema enums),
  ActionSessionsPersistenceTest (type/bucket in preview and apply, bad type lists codes, brief). The 9
  persistence tests that fail on a `--no-data` schema (agent registry, Gmail prep fixtures, a lock race)
  fail identically without this change. Deployed locally and staged for production; still to verify end to
  end after the production deploy: one close-out with a MIGHT successor.
- 2026-12-07: 5.30.3 deployed to production (no migration). A production close-out preview on 799269
  (not applied) showed type and bucket before/after, MIGHT -> "Might", and an omitted type as WILL with
  `nextActionTypeDefaulted: true`. The apply `rows` are covered by tests; first real close-out will show them.
- 2026-12-07 (action 799241, close-out personal-aware): the brief's `action` adds `billable` (project bill
  code, as PersonalProjectService), `timeSlot`, `templateManaged` and `generatedFromTemplateId`, so
  /close-out picks its personal/work and recurring/one-off flow without asking. A close-out successor with
  no estimate gets 20 only in a billable project; personal ones get 0. close_out_action and apply_changes'
  complete_action followUp descriptions carry the shared "most actions end with no next action" rule
  (`CloseOutActionTool.NEXT_ACTION_BALANCE`). Claude and Codex close-out step 2 now name the brief fields;
  installed with update.ps1 (`install.py verify` passes). Not changed: create_action / split_action still
  default personal estimates to 20. 5.30.4 deployed to production 2026-12-07 (no migration); the brief
  on production shows the new fields (this action: billable true, templateManaged false).
