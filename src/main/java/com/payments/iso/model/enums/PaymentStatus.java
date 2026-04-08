package com.payments.iso.model.enums;

/**
 * ISO 20022 Transaction Status Codes (pacs.002 / ExternalPaymentTransactionStatus1Code)
 */
public enum PaymentStatus {
    /** ACCP – Accepted Customer Profile */
    ACCEPTED_CUSTOMER_PROFILE,
    /** ACSC – Accepted Settlement Completed */
    ACCEPTED_SETTLEMENT_COMPLETED,
    /** ACSP – Accepted Settlement in Process */
    ACCEPTED_SETTLEMENT_IN_PROCESS,
    /** ACTC – Accepted Technical Validation */
    ACCEPTED_TECHNICAL_VALIDATION,
    /** ACWC – Accepted With Change */
    ACCEPTED_WITH_CHANGE,
    /** PDNG – Pending */
    PENDING,
    /** RJCT – Rejected */
    REJECTED,
    /** CANC – Cancelled */
    CANCELLED,
    /** SETTL – Settled */
    SETTLED
}
