-- Inspect information_schema.columns/statistics and apply only missing changes to the existing SEMO schema.
-- Existing tasks keep completion-driven recurrence. This migration creates no tasks or historical records.
ALTER TABLE todo_item
ADD COLUMN recurrence_mode VARCHAR(24) NOT NULL DEFAULT 'AFTER_COMPLETION';

ALTER TABLE todo_item
ADD COLUMN recurrence_anchor_day INT NULL;

ALTER TABLE todo_item
ADD COLUMN next_occurrence_at DATETIME NULL;

CREATE INDEX idx_todo_calendar_due ON todo_item (recurrence_mode, next_occurrence_at, todo_item_id);
