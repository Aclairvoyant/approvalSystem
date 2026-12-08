-- Legacy failures are terminal: old SMS-labelled records also include voice calls.
ALTER TABLE notifications
    MODIFY notify_type TINYINT NOT NULL COMMENT '通知方式：1=短信，2=邮件，3=APP推送，4=语音',
    ADD COLUMN attempt_count INT NOT NULL DEFAULT 0,
    ADD COLUMN next_attempt_at DATETIME NULL,
    ADD COLUMN delivery_payload TEXT NULL,
    ADD INDEX idx_notification_due (send_status, next_attempt_at, id);
