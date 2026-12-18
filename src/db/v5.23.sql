-- 5.36.0: moved count (docs/plans/Moved Count.md).
-- moved_count: how many times an open, non-template action's date went from a real date to a
-- later one. Kept by ActionMoveInterceptor; clearing the date, earlier dates, same-day changes
-- and template carry-forward don't count.
-- first_scheduled_date: the first real date the action was given, set once.
ALTER TABLE action_next
  ADD COLUMN moved_count INT NOT NULL DEFAULT 0,
  ADD COLUMN first_scheduled_date DATE NULL;

-- No backfill of the count: everyone starts at 0. Open, dated actions start with their current
-- date as the first scheduled date.
UPDATE action_next
   SET first_scheduled_date = next_action_date
 WHERE next_action_status IN ('R', 'P')
   AND next_action_date IS NOT NULL;
