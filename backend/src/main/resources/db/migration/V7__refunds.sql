-- V7__refunds.sql
-- Phase 4A refund records (Architecture Plan v1.2, Sections 4.6, 7.15, 9.6 and 12.3).
--
-- Deviation recorded in docs/phase-notes/phase-4a.md: the refunds CHECK is
-- tightened to (origin = 'SYSTEM') = (requested_by_user_id IS NULL), so a
-- system refund has no human actor and every ADMIN/CUSTOMER refund names one.

SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;

CREATE TABLE refunds (
    id BIGINT NOT NULL AUTO_INCREMENT,
    payment_id BIGINT NOT NULL,
    order_id BIGINT NOT NULL,
    idempotency_key VARCHAR(64) NOT NULL,
    idempotency_request_hash CHAR(64) NOT NULL,
    amount DECIMAL(12, 2) NOT NULL,
    currency CHAR(3) NOT NULL,
    mode VARCHAR(20) NOT NULL,
    status VARCHAR(30) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    origin VARCHAR(20) NOT NULL,
    provider_reference VARCHAR(191) NULL,
    provider_status VARCHAR(50) NULL,
    note VARCHAR(500) NULL,
    requested_by_user_id BIGINT NULL,
    confirmed_by_user_id BIGINT NULL,
    confirmed_at DATETIME(6) NULL,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    version INT NOT NULL DEFAULT 0,
    PRIMARY KEY (id),
    CONSTRAINT uk_refunds_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT fk_refunds_payment FOREIGN KEY (payment_id) REFERENCES payments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_refunds_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE RESTRICT,
    CONSTRAINT fk_refunds_requested_by FOREIGN KEY (requested_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_refunds_confirmed_by FOREIGN KEY (confirmed_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_refunds_amount CHECK (amount > 0),
    CONSTRAINT ck_refunds_mode CHECK (mode IN ('API', 'MANUAL')),
    CONSTRAINT ck_refunds_status CHECK (status IN (
        'REQUESTED', 'PROCESSING', 'MANUAL_PENDING', 'COMPLETED', 'FAILED', 'CANCELLED'
    )),
    CONSTRAINT ck_refunds_origin CHECK (origin IN ('ADMIN', 'CUSTOMER', 'SYSTEM')),
    CONSTRAINT ck_refunds_system_actor CHECK ((origin = 'SYSTEM') = (requested_by_user_id IS NULL)),
    INDEX idx_refunds_payment (payment_id),
    INDEX idx_refunds_status_created (status, created_at)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_0900_ai_ci;
