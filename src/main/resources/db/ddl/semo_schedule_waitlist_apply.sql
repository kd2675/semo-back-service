-- Inspect information_schema.columns first; apply only missing columns to the existing SEMO schema.
-- Existing GOING / NOT_GOING / CANCELED responses are preserved. No existing attendee is demoted.
ALTER TABLE club_event_participant
ADD COLUMN waitlist_order BIGINT NULL;

ALTER TABLE club_event_participant
ADD COLUMN waitlisted_at DATETIME(6) NULL;

CREATE INDEX idx_club_event_participant_waitlist ON club_event_participant (event_id, participation_status, waitlist_order);
