package com.payments.iso.model.entity;

import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.model.enums.PaymentType;
import jakarta.persistence.*;
import lombok.*;
import org.springframework.data.annotation.CreatedBy;
import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedBy;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Core Payment entity stored in Oracle 23ai.
 *
 * <p>Represents a single ISO 20022 pacs.008 (FIToFI Customer Credit Transfer)
 * or ISO 8583 card authorisation record. The {@code endToEndId} is the
 * ISO 20022 End-to-End Identification – globally unique for each payment
 * instruction.
 */
@Entity
@Table(
    name = "PAYMENTS",
    indexes = {
        @Index(name = "IDX_PMT_E2E",    columnList = "end_to_end_id",  unique = true),
        @Index(name = "IDX_PMT_STATUS",  columnList = "status"),
        @Index(name = "IDX_PMT_CREATED", columnList = "created_at"),
        @Index(name = "IDX_PMT_CREDITOR",columnList = "creditor_iban")
    }
)
@EntityListeners(AuditingEntityListener.class)
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@ToString(exclude = {"debtorAccount", "creditorAccount"})
public class Payment {

    // ── Primary Key ──────────────────────────────────────────────────────────

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", updatable = false, nullable = false, length = 36)
    private UUID id;

    // ── ISO 20022 Identification Block ───────────────────────────────────────

    /** pacs.008/GrpHdr/MsgId – Message Identification (point-to-point) */
    @Column(name = "message_id", nullable = false, length = 35, unique = true)
    private String messageId;

    /** pacs.008/CdtTrfTxInf/PmtId/EndToEndId */
    @Column(name = "end_to_end_id", nullable = false, length = 35, unique = true)
    private String endToEndId;

    /** pacs.008/CdtTrfTxInf/PmtId/TxId – Transaction Identification */
    @Column(name = "transaction_id", length = 35)
    private String transactionId;

    /** pacs.008/CdtTrfTxInf/PmtId/UETR – Unique End-to-end Transaction Reference (SWIFT gpi) */
    @Column(name = "uetr", length = 36)
    private String uetr;

    // ── Payment Type & Status ────────────────────────────────────────────────

    @Enumerated(EnumType.STRING)
    @Column(name = "payment_type", nullable = false, length = 20)
    private PaymentType paymentType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 40)
    private PaymentStatus status;

    @Column(name = "status_reason_code", length = 4)
    private String statusReasonCode;          // ISO 20022 ExternalStatusReason1Code

    // ── Amount Block ─────────────────────────────────────────────────────────

    @Column(name = "instructed_amount", nullable = false, precision = 18, scale = 5)
    private BigDecimal instructedAmount;

    /** ISO 4217 currency code */
    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "settlement_amount", precision = 18, scale = 5)
    private BigDecimal settlementAmount;

    @Column(name = "settlement_currency", length = 3)
    private String settlementCurrency;

    @Column(name = "exchange_rate", precision = 12, scale = 8)
    private BigDecimal exchangeRate;

    // ── Debtor (Payer) ────────────────────────────────────────────────────────

    @Column(name = "debtor_name", nullable = false, length = 140)
    private String debtorName;

    @Column(name = "debtor_iban", nullable = false, length = 34)
    private String debtorIban;

    @Column(name = "debtor_bic", length = 11)
    private String debtorBic;

    @Column(name = "debtor_bank_name", length = 140)
    private String debtorBankName;

    // ── Creditor (Payee) ──────────────────────────────────────────────────────

    @Column(name = "creditor_name", nullable = false, length = 140)
    private String creditorName;

    @Column(name = "creditor_iban", nullable = false, length = 34)
    private String creditorIban;

    @Column(name = "creditor_bic", length = 11)
    private String creditorBic;

    @Column(name = "creditor_bank_name", length = 140)
    private String creditorBankName;

    // ── Remittance Information ────────────────────────────────────────────────

    @Column(name = "remittance_info", length = 140)
    private String remittanceInfo;

    @Column(name = "purpose_code", length = 4)
    private String purposeCode;              // ISO 20022 ExternalPurpose1Code

    // ── Timestamps ────────────────────────────────────────────────────────────

    /** pacs.008/GrpHdr/CreDtTm */
    @Column(name = "creation_date_time", nullable = false)
    private Instant creationDateTime;

    /** Requested execution date */
    @Column(name = "requested_execution_date")
    private Instant requestedExecutionDate;

    @Column(name = "settlement_date")
    private Instant settlementDate;

    // ── JPA Auditing ──────────────────────────────────────────────────────────

    @CreatedDate
    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at")
    private Instant updatedAt;

    @CreatedBy
    @Column(name = "created_by", updatable = false, length = 100)
    private String createdBy;

    @LastModifiedBy
    @Column(name = "updated_by", length = 100)
    private String updatedBy;

    @Version
    @Column(name = "version")
    private Long version;                    // Optimistic locking
}
