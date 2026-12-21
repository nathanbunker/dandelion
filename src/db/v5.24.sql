-- 5.37.0: Efforts, phase 1 (docs/plans/Efforts and Lanes.md).
-- An Effort is a goal of a handful to a few dozen steps over days or weeks, inside one project.
-- It holds the goal, a checkable "done when", a due date, a budget of the person's attention
-- (minutes; null for personal Efforts), and a plan of steps that changes as the work goes. Only
-- the current step is ever a real action. Kept by EffortService.

CREATE TABLE effort (
  effort_id INT NOT NULL AUTO_INCREMENT,
  workspace_id INT NOT NULL,
  web_user_id INT NOT NULL,
  project_id INT NOT NULL,
  effort_name VARCHAR(250) NOT NULL,
  goal_text TEXT NULL,
  done_when_text TEXT NULL,
  due_date DATE NULL,
  budget_minutes INT NULL,
  effort_status VARCHAR(12) NOT NULL,          -- QUEUED, ACTIVE, PAUSED, CONCLUDED, DROPPED
  queue_position INT NULL,                     -- order among the project's QUEUED Efforts
  reference_url VARCHAR(1200) NULL,
  outcome_text TEXT NULL,
  created_date DATETIME NOT NULL,
  changed_date DATETIME NOT NULL,
  concluded_date DATETIME NULL,
  PRIMARY KEY (effort_id),
  KEY idx_effort_project (project_id, effort_status),
  KEY idx_effort_owner (web_user_id, workspace_id, effort_status)
);

-- The plan. position orders every row (dropped ones too), 1..N; the step numbers people see
-- count only the steps not dropped. Exactly one CONCLUDE step, always last.
CREATE TABLE effort_step (
  effort_step_id INT NOT NULL AUTO_INCREMENT,
  effort_id INT NOT NULL,
  position INT NOT NULL,
  step_text VARCHAR(1200) NOT NULL,
  step_state VARCHAR(10) NOT NULL,             -- TODO, CURRENT, DONE, DROPPED
  step_kind VARCHAR(10) NOT NULL,              -- STEP, CONCLUDE
  action_next_id INT NULL,                     -- the action that did (or is doing) it
  done_date DATETIME NULL,
  drop_reason VARCHAR(1200) NULL,
  PRIMARY KEY (effort_step_id),
  KEY idx_effort_step_effort (effort_id, position)
);

-- Follow-ups: not steps, don't count toward the goal; each is settled at Conclude.
CREATE TABLE effort_follow_up (
  effort_follow_up_id INT NOT NULL AUTO_INCREMENT,
  effort_id INT NOT NULL,
  follow_up_text VARCHAR(1200) NOT NULL,
  disposition VARCHAR(10) NOT NULL,            -- OPEN, ACTION, EFFORT, CAPTURE, DROPPED
  target_id INT NULL,                          -- the action, Effort or capture it became
  created_date DATETIME NOT NULL,
  PRIMARY KEY (effort_follow_up_id),
  KEY idx_effort_follow_up_effort (effort_id)
);

CREATE TABLE effort_log (
  effort_log_id INT NOT NULL AUTO_INCREMENT,
  effort_id INT NOT NULL,
  entry_date DATETIME NOT NULL,
  log_kind VARCHAR(20) NOT NULL,
  log_text TEXT NOT NULL,
  effort_step_id INT NULL,
  PRIMARY KEY (effort_log_id),
  KEY idx_effort_log_effort (effort_id, entry_date)
);

-- An action belongs to at most one Effort, and may be the action for one of its steps.
ALTER TABLE action_next
  ADD COLUMN effort_id INT NULL,
  ADD COLUMN effort_step_id INT NULL,
  ADD KEY idx_action_next_effort (effort_id);
