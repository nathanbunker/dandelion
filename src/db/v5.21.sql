-- 5.30.0: every-n-days template cadence (docs/template-config-domain-model.md, "Interval").
-- action_next.template_type 'I' (INTERVAL): one open occurrence at a time; the next one is
-- scheduled n days after the last occurrence was completed or cancelled. Personal templates
-- count calendar days, work (billable) templates count working days.
ALTER TABLE action_next_template_config ADD COLUMN schedule_interval_days INT NULL AFTER schedule_days_of_year;
