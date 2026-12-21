-- 5.38.0: index bill entries by action.
-- Time used is summed from bill_entry by action: an Effort's minutes used (EffortDao.minutesUsed,
-- once per Effort in every planning and project read) and a thread's time. Without this index each
-- sum scans the whole table: locally about 1 second per Effort, and get_planning_context for one
-- day took 42 seconds (4 with the index).
CREATE INDEX idx_bill_entry_action ON bill_entry (action_next_id);
