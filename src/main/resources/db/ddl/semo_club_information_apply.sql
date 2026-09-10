-- Existing SEMO databases only. Inspect information_schema.columns first; apply once.
-- Existing club summaries, descriptions, members and access settings remain unchanged.
ALTER TABLE club
    ADD COLUMN target_audience VARCHAR(300) NULL COMMENT '참여 대상 안내',
    ADD COLUMN meeting_schedule VARCHAR(200) NULL COMMENT '정기모임 안내',
    ADD COLUMN fee_guide VARCHAR(300) NULL COMMENT '회비 및 참여 비용 안내';
