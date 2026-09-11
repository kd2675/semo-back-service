-- Applied: dev kimd0.iptime.org:23306/SEMO, 2026-09-11. Do not replay on that schema.
-- Existing SEMO database only. Nullable columns keep auto-created profiles unset.
-- Check information_schema.COLUMNS before running. Apply only the missing columns.
-- No default region is inferred from existing account or club information.
ALTER TABLE profile_user
    ADD COLUMN activity_region_scope VARCHAR(20) NULL,
    ADD COLUMN activity_region_depth1_code VARCHAR(10) NULL,
    ADD COLUMN activity_region_depth2_code VARCHAR(10) NULL;
