-- 5.26.0: attention mode on actions and templates (docs/plans/Attended Agent Sessions.md,
-- docs/action-attention-modes.md). What kind of attention an action needs, separate from the
-- verb (commitment):
--   NULL or 'FOCUS': full attention, the normal case.
--   'CONCURRENT': runs alongside other work (start it, check in, review). Shown in the Agent
--   bar's Ready group instead of the switch bar and automatic next-action selection; its
--   estimate is the person's attention time and counts toward the day like any other.
-- Template instances copy it; follow-ups created at close-out inherit it unless set.
ALTER TABLE action_next ADD COLUMN attention_mode VARCHAR(10) NULL AFTER performed_by_agent;
CREATE INDEX idx_action_next_attention ON action_next (attention_mode, next_action_status);
