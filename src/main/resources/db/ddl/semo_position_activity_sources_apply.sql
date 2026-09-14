-- Apply only missing columns after inspecting information_schema.columns.
-- Nullable: old records retain their known todo_item_id; unknown origins are not inferred.
ALTER TABLE club_position_activity
    ADD COLUMN resource_type VARCHAR(30) NULL,
    ADD COLUMN resource_id BIGINT NULL,
    ADD COLUMN resource_version INT NULL;
