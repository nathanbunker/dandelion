-- 5.32.0: an action can wait on several actions (docs/MCP-Feedback.md, "Blocked by").
-- One row per (blocked action, blocker). A blocked action has no scheduled date, so it stays
-- off the dashboard; when its LAST blocker is completed or cancelled, its row goes and it
-- comes back on that day. Replaces action_next.blocked_by_id, which held only one blocker.
CREATE TABLE action_next_blocker (
  action_next_blocker_id INT NOT NULL AUTO_INCREMENT,
  blocked_action_next_id INT NOT NULL,
  blocker_action_next_id INT NOT NULL,
  created_date DATETIME NOT NULL,
  PRIMARY KEY (action_next_blocker_id),
  UNIQUE KEY uq_action_next_blocker (blocked_action_next_id, blocker_action_next_id),
  KEY idx_action_next_blocker_blocker (blocker_action_next_id)
);

-- Carry over the blocks that still hold: an open action waiting on an open action.
INSERT INTO action_next_blocker (blocked_action_next_id, blocker_action_next_id, created_date)
SELECT blocked.action_next_id, blocked.blocked_by_id, NOW()
  FROM action_next blocked
  JOIN action_next blocker ON blocker.action_next_id = blocked.blocked_by_id
 WHERE blocked.next_action_status IN ('R', 'P')
   AND blocker.next_action_status IN ('R', 'P');

-- action_next.blocked_by_id is no longer read or written. It stays for one release so a
-- rollback to 5.31 still finds its old values; drop it in a later migration.
