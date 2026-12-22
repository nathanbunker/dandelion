# Linked actions as one action in MCP: design

Status: **approved by Nathan 2026-12-22, with all three recommendations** (action 799350); 5.41.0 deployed to
production 2026-12-22 (no migration). A production close-out preview of 798660, a linked action, showed one row and
one `confirmRow`. Still to do: a real `/close-out` of a linked action in production.

## Goal

A linked-project action (one copy on the private project, one on each shared project, joined by a SHARED
action set) is one action to agents, as it is to Nathan. The copies are an internal detail: the server keeps
them in step and never asks an agent to list, confirm or edit them. No skill text or agent workaround.

"The action" always means the copy in the MCP client's own workspace. In the local copy of production data
(2026-12-22) no linked action has two copies in the private workspace, so planning and search reads already
show it once.

## What I found

1. **Close-out shows and requires every copy**, as the notes say. It is worse than two rows: some linked
   actions have 14 copies, so closing one would show 14 rows and need 14 `confirmRows`.
2. **Most `apply_changes` writes reach only one copy.** This isn't in the notes, and it matters more:
   - One copy only: `reschedule_action`, `remove_action`, `split_action`, and `update_action` for
     description, type, estimate, link and performedBy.
   - All copies: `complete_action`, notes, attention mode, part of the day and blockedBy.
3. **The copies have drifted.** Of 13 linked actions with an open copy, 7 have different dates, 3 different
   types, and 8 are cancelled on the private side but still open on the shared project. Some trace straight
   to MCP: 798804 was removed on 2026-12-04, and its copy 798805 is still open on IVC Practices.
4. **Some web paths also write one copy:** the dashboard's reschedule endpoint, Plan Ahead card moves and
   edits, and phone/mobile moves and edits. The dashboard edit form, Not now and Done write all of them.
5. **Brief, bail and park are fine.** They write every copy where they should and return one id.
6. **The close-out command needs no change.** Neither its text nor its source mentions copies.

## Design

### A. Close-out: one row per action (`CloseOutService`)
- One row each for the completed action, a rewrite, reschedule, cancel or merge, a merge survivor, and an
  unblocked action. The "(linked)" and "(linked twin)" labels go away.
- `confirmRows` has one entry per row. The apply result (`rows`, `changedActionNextIds`) lists only the
  action itself, and each new next action once.
- The writes don't change: every copy is still completed, rewritten, moved or cancelled in the same
  transaction.

### B. The server checks the copies itself
- The `asOf` inside a `confirmRows` entry becomes the newest change time across all copies. Agents already
  send `confirmRows` back unchanged, so they notice nothing. If any copy changes after the preview, apply
  refuses and names the action.
- The row's own `asOf` stays the action's own, so it still works for later edits.
- Rejected: refusing when a copy is newer than the action. Change times already differ on 11 of the 13
  (`order_day`, for one, updates only one copy), so valid close-outs would fail.

### C. `apply_changes` writes every copy
- `update_action`, `reschedule_action` and `remove_action` apply to all copies. Three things stay per
  copy: billable, completion order, and part of the day (personal copies only).
- `split_action` cancels all copies, and each replacement is linked across the same projects, as a
  follow-up already is.

### D. `apply_changes` results
- Remove `followUpLinkedActionNextIds`.
- Replace `linkedActions` (returned when an agent asked to share an action) with `sharedWithProjects`:
  project id and name, no action ids. The reads already use that name. The agent can confirm that sharing
  worked without getting ids it shouldn't use.
- The "Already shared with X (action #N)" warning drops the number.
- `blocks` lists a waiting linked action once.

### E. Close-out web page
- The preview gets one row per action through A.
- On the project rows, change "Linked with X; changes apply to both" to "Also on X". It is worth keeping
  because other people can see the shared project.

### F. Docs
- `docs/MCP-Feedback.md`: record the rule "copies are an internal detail; every write reaches all of them,
  and no result lists them".
- Update the `close_out_action` and `apply_changes` tool descriptions and `docs/MCP-Codex-Setup.md`.

## Compatibility

No migration. Two result fields go away (`followUpLinkedActionNextIds`, `linkedActions`). A close-out
previewed before the deploy and applied after it is refused once with "Preview again".

## Tests and check

- Persistence tests with a linked action: one preview row and one `confirmRow`; apply closes all copies; a
  copy changed after the preview is refused; merge, unblock and next action each show once.
- `apply_changes`: update, reschedule, remove and split reach every copy; results carry no copy ids.
- Release as 5.41.0. Then do one real `/close-out` on a linked action in production: one row, one
  `confirmRow`, both copies closed.

## Added while building: unlinked projects

Nathan's rule when approving: copies stay in sync unless the projects are unlinked. Nothing did that before;
copies stayed joined after a link was removed. Building Bridges, for example, moved to another shared workspace
and its old InteropHub copies are still joined to it. `SharedActionSiblings.resolve` now follows only links that
still exist (direct, tag or all-projects), so every path that uses it obeys the rule, not just MCP. Closing a
project doesn't unlink it. Linking again resumes the sync.

## Decisions (all approved)

1. **Include C (writes reach every copy)?** Recommended: yes. If the copies are hidden while edits still
   miss them, the drift becomes invisible.
2. **Fix the web paths in finding 4 now?** Recommended: as a separate action right after this one, to keep
   this release to MCP and close-out. The phone's single-copy move was a deliberate choice in the code, so
   it needs its own yes.
3. **Clean up the copies that have already drifted?** Recommended: yes, separately. You would get the list
   to approve first, since these are open actions on shared projects other people can see.
