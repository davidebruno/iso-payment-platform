package com.payments.iso.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.model.enums.PaymentType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * ISO 20022 pacs.008 – FI to FI Customer Credit Transfer Initiation DTO.
 */
public class PaymentDto {

    // ─────────────────────────────────────────────────────────────────────────
    // REQUEST
    // ─────────────────────────────────────────────────────────────────────────

    @Schema(description = "ISO 20022 pacs.008 Credit Transfer Initiation Request")
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class CreditTransferRequest {

        @Schema(description = "Unique message identification (point-to-point)", example = "MSG20240101000001")
        @NotBlank @Size(max = 35)
        private String messageId;

        @Schema(description = "End-to-End Identification assigned by the originating party", example = "E2E-2024-0001")
        @NotBlank @Size(max = 35)
        private String endToEndId;

        @Schema(description = "SWIFT UETR (gpi)", example = "97ed4827-7b6f-4491-a06f-b548d5a7512d")
        @Pattern(regexp = "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$")
        private String uetr;

        @Schema(description = "Payment type / local instrument", example = "SCT_INST")
        @NotNull
        private PaymentType paymentType;

        @Schema(description = "Amount to transfer", example = "1250.50")
        @NotNull @Positive @Digits(integer = 13, fraction = 5)
        private BigDecimal amount;

        @Schema(description = "ISO 4217 currency code", example = "EUR")
        @NotBlank @Size(min = 3, max = 3) @Pattern(regexp = "^[A-Z]{3}$")
        private String currency;

        @Schema(description = "Requested execution date (ISO 8601)")
        private Instant requestedExecutionDate;

        @Valid @NotNull
        private PartyDto debtor;

        @Valid @NotNull
        private PartyDto creditor;

        @Schema(description = "Unstructured remittance information", example = "Invoice INV-2024-0042")
        @Size(max = 140)
        private String remittanceInfo;

        @Schema(description = "ISO 20022 purpose code", example = "SUPP")
        @Size(max = 4)
        private String purposeCode;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // RESPONSE
    // ─────────────────────────────────────────────────────────────────────────

    @Schema(description = "Payment initiation response")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class PaymentResponse {

        private UUID id;
        private String messageId;
        private String endToEndId;
        private String transactionId;
        private String uetr;
        private PaymentStatus status;
        private String statusReasonCode;
        private BigDecimal instructedAmount;
        private String currency;
        private Instant creationDateTime;
        private Instant settlementDate;
        private String debtorName;
        private String creditorName;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // STATUS NOTIFICATION (pacs.002)
    // ─────────────────────────────────────────────────────────────────────────

    @Schema(description = "ISO 20022 pacs.002 Payment Status Report")
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class StatusReport {

        private String originalMessageId;
        private String originalEndToEndId;
        private PaymentStatus transactionStatus;
        private String statusReasonCode;
        private String statusReasonDescription;
        private Instant statusDateTime;
        private String acceptanceDateTime;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PARTY
    // ─────────────────────────────────────────────────────────────────────────

    @Schema(description = "Party identification (debtor or creditor)")
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class PartyDto {

        @NotBlank @Size(max = 140)
        private String name;

        @NotBlank
        @Pattern(regexp = "^[A-Z]{2}[0-9]{2}[A-Z0-9]{4}[0-9]{7}([A-Z0-9]?){0,16}$",
                 message = "Must be a valid IBAN")
        private String iban;

        @Pattern(regexp = "^[A-Z]{6}[A-Z0-9]{2}([A-Z0-9]{3})?$",
                 message = "Must be a valid BIC")
        private String bic;

        @Size(max = 140)
        private String bankName;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // ISO 8583 CARD AUTHORISATION
    // ─────────────────────────────────────────────────────────────────────────

    @Schema(description = "ISO 8583 Card Authorisation Request (MTI 0100)")
    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class CardAuthRequest {

        @Schema(description = "Primary Account Number (masked)", example = "411111******1111")
        @NotBlank
        private String maskedPan;

        @NotNull @Positive
        private BigDecimal amount;

        @NotBlank @Size(min = 3, max = 3)
        private String currency;

        /** ISO 8583 DE-41 – Terminal ID */
        @NotBlank @Size(min = 8, max = 8)
        private String terminalId;

        /** ISO 8583 DE-42 – Merchant ID */
        @NotBlank @Size(max = 15)
        private String merchantId;

        @NotBlank
        private String merchantName;

        /** ISO 8583 DE-18 – Merchant Category Code */
        @NotBlank @Pattern(regexp = "^[0-9]{4}$")
        private String mcc;

        /** System Audit Trace Number */
        @NotBlank @Pattern(regexp = "^[0-9]{6}$")
        private String stan;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // SEARCH FILTER
    // ─────────────────────────────────────────────────────────────────────────

    @Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
    public static class SearchFilter {
        private String endToEndId;
        private String creditorIban;
        private String debtorIban;
        private PaymentStatus status;
        private PaymentType paymentType;
        private Instant fromDate;
        private Instant toDate;
    }
}
