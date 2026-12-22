-- 5.40.0: Lanes, Efforts phase 4 (docs/plans/Efforts and Lanes.md).
-- The three work projects picked for a day's lanes 2-4 on the Focused page. Lane 1 (Work
-- hygiene) and lane 5 (Other) are fixed and not stored. A day with no rows takes its picks from
-- the last earlier day that has some; picking writes the day's rows. Kept by LaneService.

CREATE TABLE day_lane (
  day_lane_id INT NOT NULL AUTO_INCREMENT,
  web_user_id INT NOT NULL,
  workspace_id INT NOT NULL,
  lane_date DATE NOT NULL,
  slot INT NOT NULL,                           -- 2, 3 or 4
  project_id INT NOT NULL,
  PRIMARY KEY (day_lane_id),
  UNIQUE KEY uq_day_lane (web_user_id, workspace_id, lane_date, slot)
);
