-- Apply only missing columns after checking information_schema.columns in the target SEMO schema.
-- Preserve historical NULL values; a current role cannot prove the mode of a past action.
ALTER TABLE club_notice
ADD COLUMN creator_mode VARCHAR(10) NULL;

ALTER TABLE club_schedule_event
ADD COLUMN creator_mode VARCHAR(10) NULL;

ALTER TABLE club_schedule_vote
ADD COLUMN creator_mode VARCHAR(10) NULL;

ALTER TABLE tournament_record
ADD COLUMN creator_mode VARCHAR(10) NULL;

ALTER TABLE club_activity_log
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE club_position_activity
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE club_handover_history
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE sponsorship_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE duty_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE carpool_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE qualification_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE mentoring_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE volunteer_time_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE maintenance_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE benefit_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE locker_event
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE maintenance_inspection
ADD COLUMN actor_mode VARCHAR(10) NULL;

ALTER TABLE consumable_movement
ADD COLUMN actor_mode VARCHAR(10) NULL;
