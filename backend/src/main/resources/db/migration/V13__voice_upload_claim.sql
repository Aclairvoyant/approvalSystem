ALTER TABLE applications
    ADD COLUMN voice_upload_attempt CHAR(36) NULL,
    ADD COLUMN voice_upload_claimed_at DATETIME NULL;
