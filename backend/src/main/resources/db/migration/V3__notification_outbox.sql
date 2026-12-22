-- V3__notification_outbox.sql
-- Transactional outbox (Architecture Plan v1.2, Sections 4.11 and 8.5, Phase 1).
-- Phase 1 writes password-reset emails here in the same transaction as the token row.
-- SMTP delivery from the outbox is scheduled for Phase 5 (Section 11.3).

SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE notification_outbox (
    id BIGINT NOT NULL AUTO_INCREMENT,
    channel VARCHAR(20) NOT NULL DEFAULT 'EMAIL',
    template_code VARCHAR(60) NOT NULL,
    recipient VARCHAR(254) NOT NULL,
    subject VARCHAR(200) NOT NULL,
    payload JSON NOT NULL,
    dedup_key VARCHAR(191) NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    attempts INT NOT NULL DEFAULT 0,
    last_error VARCHAR(500) NULL,
    scheduled_at DATETIME(6) NOT NULL,
    sent_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_notification_outbox_dedup_key UNIQUE (dedup_key),
    CONSTRAINT ck_notification_outbox_channel CHECK (channel IN ('EMAIL')),
    CONSTRAINT ck_notification_outbox_status CHECK (status IN ('PENDING', 'SENDING', 'SENT', 'FAILED')),
    INDEX idx_notification_outbox_status_scheduled (status, scheduled_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
