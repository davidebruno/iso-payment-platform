package com.payments.iso.model.enums;

/** ISO 20022 ServiceLevel / LocalInstrument codes */
public enum PaymentType {
    /** SEPA Credit Transfer (pacs.008) */
    SCT,
    /** SEPA Instant Credit Transfer */
    SCT_INST,
    /** SEPA Direct Debit Core */
    SDD_CORE,
    /** SEPA Direct Debit Business-to-Business */
    SDD_B2B,
    /** Target 2 – RTGS high-value */
    TARGET2,
    /** SWIFT Cross-border */
    SWIFT_MT103,
    /** Domestic ACH */
    ACH,
    /** Card Present – ISO 8583 */
    CARD_PRESENT,
    /** Card Not Present – ISO 8583 */
    CARD_NOT_PRESENT
}
