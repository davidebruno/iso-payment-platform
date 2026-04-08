-- ============================================================
-- Flyway Migration V1 – ISO Payment Platform Schema (Oracle 23ai)
-- ============================================================

-- Drop existing objects if re-running (dev only; use baseline in prod)
BEGIN
    EXECUTE IMMEDIATE 'DROP TABLE payments CASCADE CONSTRAINTS PURGE';
EXCEPTION WHEN OTHERS THEN NULL;
END;
/

-- ── Core Payments Table ─────────────────────────────────────────────────────
CREATE TABLE payments (
    id                       VARCHAR2(36)     NOT NULL,
    message_id               VARCHAR2(35)     NOT NULL,
    end_to_end_id            VARCHAR2(35)     NOT NULL,
    transaction_id           VARCHAR2(35),
    uetr                     VARCHAR2(36),

    payment_type             VARCHAR2(20)     NOT NULL,
    status                   VARCHAR2(40)     NOT NULL,
    status_reason_code       VARCHAR2(4),

    instructed_amount        NUMBER(18,5)     NOT NULL,
    currency                 VARCHAR2(3)      NOT NULL,
    settlement_amount        NUMBER(18,5),
    settlement_currency      VARCHAR2(3),
    exchange_rate            NUMBER(12,8),

    debtor_name              VARCHAR2(140)    NOT NULL,
    debtor_iban              VARCHAR2(34)     NOT NULL,
    debtor_bic               VARCHAR2(11),
    debtor_bank_name         VARCHAR2(140),

    creditor_name            VARCHAR2(140)    NOT NULL,
    creditor_iban            VARCHAR2(34)     NOT NULL,
    creditor_bic             VARCHAR2(11),
    creditor_bank_name       VARCHAR2(140),

    remittance_info          VARCHAR2(140),
    purpose_code             VARCHAR2(4),

    creation_date_time       TIMESTAMP        NOT NULL,
    requested_execution_date TIMESTAMP,
    settlement_date          TIMESTAMP,

    created_at               TIMESTAMP        NOT NULL,
    updated_at               TIMESTAMP,
    created_by               VARCHAR2(100),
    updated_by               VARCHAR2(100),
    version                  NUMBER(19)       DEFAULT 0 NOT NULL,

    CONSTRAINT pk_payments PRIMARY KEY (id)
) TABLESPACE USERS;

-- ── Indexes ─────────────────────────────────────────────────────────────────
CREATE UNIQUE INDEX idx_pmt_message_id   ON payments (message_id);
CREATE UNIQUE INDEX idx_pmt_e2e          ON payments (end_to_end_id);
CREATE        INDEX idx_pmt_status       ON payments (status);
CREATE        INDEX idx_pmt_creditor     ON payments (creditor_iban);
CREATE        INDEX idx_pmt_debtor       ON payments (debtor_iban);
CREATE        INDEX idx_pmt_created      ON payments (created_at);
CREATE        INDEX idx_pmt_type_status  ON payments (payment_type, status);

-- ── Constraints ──────────────────────────────────────────────────────────────
ALTER TABLE payments ADD CONSTRAINT chk_pmt_status CHECK (
    status IN (
        'ACCEPTED_CUSTOMER_PROFILE',
        'ACCEPTED_SETTLEMENT_COMPLETED',
        'ACCEPTED_SETTLEMENT_IN_PROCESS',
        'ACCEPTED_TECHNICAL_VALIDATION',
        'ACCEPTED_WITH_CHANGE',
        'PENDING',
        'REJECTED',
        'CANCELLED',
        'SETTLED'
    )
);

ALTER TABLE payments ADD CONSTRAINT chk_pmt_currency    CHECK (REGEXP_LIKE(currency, '^[A-Z]{3}$'));
ALTER TABLE payments ADD CONSTRAINT chk_pmt_amount      CHECK (instructed_amount > 0);

-- ── Sequence for batch report IDs ─────────────────────────────────────────────
CREATE SEQUENCE seq_batch_report_id START WITH 1 INCREMENT BY 1 NOCACHE NOCYCLE;

-- ── Comments ─────────────────────────────────────────────────────────────────
COMMENT ON TABLE  payments                    IS 'ISO 20022 pacs.008 Credit Transfer and ISO 8583 Card Authorisation records';
COMMENT ON COLUMN payments.end_to_end_id      IS 'ISO 20022 End-to-End Identification (globally unique per instruction)';
COMMENT ON COLUMN payments.uetr               IS 'SWIFT gpi Unique End-to-end Transaction Reference (UUID format)';
COMMENT ON COLUMN payments.message_id         IS 'ISO 20022 Message Identification (point-to-point)';
COMMENT ON COLUMN payments.version            IS 'Optimistic locking version column (Hibernate @Version)';
