-- 5.24.0: what a live agent session is doing, for the Agent bar on the Focused page.
-- Separate from session_state (ACTIVE, BAILED, PARKED: how the session was left), which a
-- Stop hook right after /bail must not overwrite.
--   activity_state: WORKING (the agent is running), WAITING (it finished a turn or wants
--   permission: needs the person), ENDED (its window closed). NULL: no report yet (sessions
--   from before 5.24.0, and runner handoffs), treated as not live.
--   activity_date: when activity_state last changed.
-- Reported by the PC hooks through the launcher API (session-start, activity, session-end).
ALTER TABLE action_session
  ADD COLUMN activity_state VARCHAR(10) NULL AFTER session_state,
  ADD COLUMN activity_date DATETIME NULL AFTER activity_state;
