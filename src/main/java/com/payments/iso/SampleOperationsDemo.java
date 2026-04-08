package com.payments.iso;

import com.payments.iso.model.dto.PaymentDto;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.model.enums.PaymentType;
import com.payments.iso.util.Iso20022MessageBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * ============================================================
 * ISO Payment Platform – Sample Operations Demo
 * ============================================================
 *
 * This class demonstrates how to construct and use the key
 * DTOs and utilities of the ISO Payment Platform.  It can be
 * run as a plain Java main() to verify the object model without
 * any Spring context.
 *
 * Covered operations:
 *   1. ISO 20022 pacs.008 – SEPA Instant Credit Transfer
 *   2. ISO 20022 pacs.008 – SWIFT Cross-border (MT103 equivalent)
 *   3. ISO 20022 pacs.002 – Payment Status Report
 *   4. ISO 8583 MTI 0100  – Card Present Authorisation
 *   5. Payment Cancellation (camt.056)
 *   6. ISO 20022 XML generation (pacs.008 & pacs.002)
 *   7. High-value alert threshold demo
 *   8. Multi-currency cross-border transfer
 */
public class SampleOperationsDemo {

    public static void main(String[] args) {

        System.out.println("═══════════════════════════════════════════════════════");
        System.out.println("  ISO Payment Platform — Sample Operations Demo");
        System.out.println("═══════════════════════════════════════════════════════\n");

        // ── 1. SEPA Instant Credit Transfer (SCT Inst) ────────────────────────
        demo1_SepaInstantTransfer();

        // ── 2. SWIFT Cross-Border Payment ─────────────────────────────────────
        demo2_SwiftCrossBorder();

        // ── 3. pacs.002 Status Report ──────────────────────────────────────────
        demo3_StatusReport();

        // ── 4. ISO 8583 Card Authorisation ────────────────────────────────────
        demo4_CardAuthorisation();

        // ── 5. Payment Cancellation ────────────────────────────────────────────
        demo5_Cancellation();

        // ── 6. ISO 20022 XML Generation ────────────────────────────────────────
        demo6_Iso20022XmlGeneration();

        // ── 7. High-Value Payment ──────────────────────────────────────────────
        demo7_HighValuePayment();

        // ── 8. Multi-Currency Transfer ─────────────────────────────────────────
        demo8_MultiCurrencyTransfer();

        System.out.println("\n═══════════════════════════════════════════════════════");
        System.out.println("  All sample operations completed successfully.");
        System.out.println("═══════════════════════════════════════════════════════");
    }

    // ── 1. SEPA Instant Credit Transfer ───────────────────────────────────────

    static void demo1_SepaInstantTransfer() {
        printHeader("1. SEPA Instant Credit Transfer (pacs.008 / SCT Inst)");

        PaymentDto.CreditTransferRequest request = PaymentDto.CreditTransferRequest.builder()
                .messageId("SEPA-INST-" + timestamp())
                .endToEndId("E2E-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .uetr(UUID.randomUUID().toString())
                .paymentType(PaymentType.SCT_INST)
                .amount(new BigDecimal("1250.75"))
                .currency("EUR")
                .requestedExecutionDate(Instant.now())
                .debtor(new PaymentDto.PartyDto(
                        "Johann Müller GmbH",
                        "DE89370400440532013000",
                        "DEUTDEDB",
                        "Deutsche Bank AG"))
                .creditor(new PaymentDto.PartyDto(
                        "Acme Supplies BV",
                        "NL91ABNA0417164300",
                        "ABNANL2A",
                        "ABN AMRO Bank"))
                .remittanceInfo("Invoice INV-2024-0042 / PO-8812")
                .purposeCode("SUPP")
                .build();

        printPaymentRequest(request);
        System.out.println("  ✓ Expected processing: < 10 seconds (SEPA Instant)");
        System.out.println("  ✓ Scheme: EPC RT1 / TIPS");
        System.out.println();
    }

    // ── 2. SWIFT Cross-Border ─────────────────────────────────────────────────

    static void demo2_SwiftCrossBorder() {
        printHeader("2. SWIFT Cross-Border Payment (pacs.008 / MT103 equivalent)");

        PaymentDto.CreditTransferRequest request = PaymentDto.CreditTransferRequest.builder()
                .messageId("SWIFT-" + timestamp())
                .endToEndId("GPI-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase())
                .uetr(UUID.randomUUID().toString())   // SWIFT gpi UETR
                .paymentType(PaymentType.SWIFT_MT103)
                .amount(new BigDecimal("50000.00"))
                .currency("USD")
                .requestedExecutionDate(Instant.now().plus(1, ChronoUnit.DAYS))
                .debtor(new PaymentDto.PartyDto(
                        "Globex Corporation",
                        "GB29NWBK60161331926819",
                        "NWBKGB2L",
                        "NatWest Bank"))
                .creditor(new PaymentDto.PartyDto(
                        "Springfield Nuclear LLC",
                        "US1234567890123456",
                        "CHASUS33",
                        "JPMorgan Chase"))
                .remittanceInfo("/INV/2024-0099/USD/50000.00")
                .purposeCode("BEXP")
                .build();

        printPaymentRequest(request);
        System.out.println("  ✓ SWIFT gpi tracker: UETR = " + request.getUetr());
        System.out.println("  ✓ Expected SLA: same-day settlement (T+0)");
        System.out.println();
    }

    // ── 3. pacs.002 Status Report ─────────────────────────────────────────────

    static void demo3_StatusReport() {
        printHeader("3. ISO 20022 pacs.002 – Payment Status Report");

        PaymentDto.StatusReport[] reports = {
            // Acceptance confirmation from clearing
            PaymentDto.StatusReport.builder()
                    .originalMessageId("SEPA-INST-20240101")
                    .originalEndToEndId("E2E-ABCD1234")
                    .transactionStatus(PaymentStatus.ACCEPTED_SETTLEMENT_IN_PROCESS)
                    .statusReasonCode("ACSP")
                    .statusReasonDescription("Accepted by TIPS. Settlement in progress.")
                    .statusDateTime(Instant.now())
                    .build(),

            // Settlement completed
            PaymentDto.StatusReport.builder()
                    .originalMessageId("SEPA-INST-20240101")
                    .originalEndToEndId("E2E-ABCD1234")
                    .transactionStatus(PaymentStatus.ACCEPTED_SETTLEMENT_COMPLETED)
                    .statusReasonCode("ACSC")
                    .statusReasonDescription("Funds credited to beneficiary account.")
                    .statusDateTime(Instant.now().plusSeconds(8))
                    .build(),

            // Rejection
            PaymentDto.StatusReport.builder()
                    .originalMessageId("SWIFT-20240102")
                    .originalEndToEndId("GPI-EFGH5678")
                    .transactionStatus(PaymentStatus.REJECTED)
                    .statusReasonCode("IBAN")
                    .statusReasonDescription("Invalid beneficiary IBAN — account closed.")
                    .statusDateTime(Instant.now())
                    .build()
        };

        for (PaymentDto.StatusReport r : reports) {
            System.out.printf("  originalMsgId: %-30s  status: %-40s  reason: %s%n",
                    r.getOriginalMessageId(),
                    r.getTransactionStatus(),
                    r.getStatusReasonCode());
        }
        System.out.println();
    }

    // ── 4. ISO 8583 Card Authorisation ────────────────────────────────────────

    static void demo4_CardAuthorisation() {
        printHeader("4. ISO 8583 MTI 0100 – Card Present Authorisation");

        PaymentDto.CardAuthRequest[] auths = {
            // Normal POS transaction
            PaymentDto.CardAuthRequest.builder()
                    .maskedPan("411111******1111")
                    .amount(new BigDecimal("89.99"))
                    .currency("EUR")
                    .terminalId("POS00001")
                    .merchantId("MERCH0000001")
                    .merchantName("Dublin SuperMart")
                    .mcc("5411")              // Grocery stores
                    .stan("000001")
                    .build(),

            // Contactless low-value (no PIN required)
            PaymentDto.CardAuthRequest.builder()
                    .maskedPan("543210******9876")
                    .amount(new BigDecimal("4.50"))
                    .currency("EUR")
                    .terminalId("TAP00099")
                    .merchantId("MERCH0000099")
                    .merchantName("Costa Coffee")
                    .mcc("5812")              // Eating places
                    .stan("000002")
                    .build(),

            // Declined: over single-txn limit
            PaymentDto.CardAuthRequest.builder()
                    .maskedPan("378282******0005")
                    .amount(new BigDecimal("15000.00"))   // exceeds EUR 10,000 limit
                    .currency("EUR")
                    .terminalId("POS00777")
                    .merchantId("MERCH0000777")
                    .merchantName("Luxury Jewellers")
                    .mcc("5944")              // Jewelry stores
                    .stan("000003")
                    .build()
        };

        for (PaymentDto.CardAuthRequest r : auths) {
            PaymentStatus authStatus = r.getAmount().compareTo(BigDecimal.valueOf(10_000)) > 0
                    ? PaymentStatus.REJECTED
                    : PaymentStatus.ACCEPTED_TECHNICAL_VALIDATION;

            System.out.printf("  PAN: %-20s  MCC: %s  Amount: %8.2f %s  → %s%n",
                    r.getMaskedPan(), r.getMcc(),
                    r.getAmount(), r.getCurrency(), authStatus);
        }
        System.out.println();
    }

    // ── 5. Payment Cancellation ───────────────────────────────────────────────

    static void demo5_Cancellation() {
        printHeader("5. Payment Cancellation (camt.056)");

        UUID paymentId = UUID.randomUUID();
        String[] reasons = { "DUPL", "FRAD", "CUST", "UPAY" };
        String[] descriptions = {
            "Duplicate payment detected",
            "Suspected fraudulent instruction",
            "Customer requested cancellation",
            "Undue payment — wrong beneficiary"
        };

        System.out.printf("  Payment ID: %s%n%n", paymentId);
        for (int i = 0; i < reasons.length; i++) {
            System.out.printf("  Reason Code: %-6s  Description: %s%n",
                    reasons[i], descriptions[i]);
        }
        System.out.println("\n  ✓ Cancellation publishes 'payment.cancelled' Kafka event");
        System.out.println("  ✓ Cannot cancel payments with status SETTLED or ACCEPTED_SETTLEMENT_COMPLETED");
        System.out.println();
    }

    // ── 6. ISO 20022 XML Generation ───────────────────────────────────────────

    static void demo6_Iso20022XmlGeneration() {
        printHeader("6. ISO 20022 XML Message Generation");

        com.payments.iso.model.entity.Payment p = com.payments.iso.model.entity.Payment.builder()
                .id(UUID.randomUUID())
                .messageId("MSG-XML-DEMO-001")
                .endToEndId("E2E-XML-DEMO-001")
                .transactionId("TXN-DEMO-0001")
                .uetr(UUID.randomUUID().toString())
                .paymentType(PaymentType.SCT)
                .status(PaymentStatus.ACCEPTED_SETTLEMENT_IN_PROCESS)
                .instructedAmount(new BigDecimal("3500.00"))
                .currency("EUR")
                .debtorName("Alice Wonderland")
                .debtorIban("DE89370400440532013000")
                .debtorBic("DEUTDEDB")
                .creditorName("Bob Builder Ltd")
                .creditorIban("GB29NWBK60161331926819")
                .creditorBic("NWBKGB2L")
                .remittanceInfo("Project invoice #2024-007")
                .creationDateTime(Instant.now())
                .build();

        Iso20022MessageBuilder builder = new Iso20022MessageBuilder();

        System.out.println("  ── pacs.008.001.08 ──");
        String pacs008 = builder.buildPacs008(p);
        // Print first 600 chars for brevity
        System.out.println(pacs008.substring(0, Math.min(600, pacs008.length())));
        System.out.println("  ...[truncated]...\n");

        System.out.println("  ── pacs.002.001.10 ──");
        String pacs002 = builder.buildPacs002(p, "ACSP");
        System.out.println(pacs002.substring(0, Math.min(500, pacs002.length())));
        System.out.println("  ...[truncated]...\n");
    }

    // ── 7. High-Value Payment ─────────────────────────────────────────────────

    static void demo7_HighValuePayment() {
        printHeader("7. High-Value Payment – TARGET2 (RTGS)");

        PaymentDto.CreditTransferRequest request = PaymentDto.CreditTransferRequest.builder()
                .messageId("T2-" + timestamp())
                .endToEndId("T2E2E-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase())
                .uetr(UUID.randomUUID().toString())
                .paymentType(PaymentType.TARGET2)
                .amount(new BigDecimal("25000000.00"))   // EUR 25 million
                .currency("EUR")
                .requestedExecutionDate(Instant.now())
                .debtor(new PaymentDto.PartyDto(
                        "BNP Paribas SA",
                        "FR7630004000031234567890143",
                        "BNPAFRPP",
                        "BNP Paribas"))
                .creditor(new PaymentDto.PartyDto(
                        "Société Générale SA",
                        "FR7630003000020006597000135",
                        "SOGEFRPP",
                        "Société Générale"))
                .remittanceInfo("Interbank liquidity transfer — T2 settlement")
                .purposeCode("INTC")
                .build();

        printPaymentRequest(request);
        System.out.println("  ⚠️  HIGH VALUE ALERT: Amount exceeds EUR 1,000,000 threshold");
        System.out.println("  ✓ Routed via ECB TARGET2 RTGS — real-time gross settlement");
        System.out.println("  ✓ AML screening mandatory (FATF recommendation 16)");
        System.out.println();
    }

    // ── 8. Multi-Currency Transfer ────────────────────────────────────────────

    static void demo8_MultiCurrencyTransfer() {
        printHeader("8. Multi-Currency Cross-Border Transfer");

        record FxPayment(String fromCcy, String toCcy, BigDecimal amount, BigDecimal rate) {}

        FxPayment[] transfers = {
            new FxPayment("GBP", "EUR", new BigDecimal("10000.00"), new BigDecimal("1.1720")),
            new FxPayment("USD", "JPY", new BigDecimal("5000.00"),  new BigDecimal("149.85")),
            new FxPayment("EUR", "CHF", new BigDecimal("20000.00"), new BigDecimal("0.9650")),
        };

        System.out.println("  FX Payment Matrix:");
        System.out.printf("  %-6s → %-6s  %15s  %10s  %15s%n",
                "FROM", "TO", "INSTRUCTED", "FX RATE", "SETTLED");
        System.out.println("  " + "─".repeat(60));

        for (FxPayment fx : transfers) {
            BigDecimal settled = fx.amount().multiply(fx.rate()).setScale(2, java.math.RoundingMode.HALF_UP);
            System.out.printf("  %-6s → %-6s  %12.2f %-3s  %10.4f  %12.2f %-3s%n",
                    fx.fromCcy(), fx.toCcy(),
                    fx.amount(), fx.fromCcy(),
                    fx.rate(),
                    settled, fx.toCcy());
        }
        System.out.println();
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static void printHeader(String title) {
        System.out.println("┌─────────────────────────────────────────────────────┐");
        System.out.printf( "│  %s%n", title);
        System.out.println("└─────────────────────────────────────────────────────┘");
    }

    private static void printPaymentRequest(PaymentDto.CreditTransferRequest r) {
        System.out.printf("  messageId:   %s%n",    r.getMessageId());
        System.out.printf("  endToEndId:  %s%n",    r.getEndToEndId());
        System.out.printf("  type:        %s%n",    r.getPaymentType());
        System.out.printf("  amount:      %s %s%n", r.getAmount(), r.getCurrency());
        System.out.printf("  debtor:      %-30s  IBAN: %s%n",
                r.getDebtor().getName(), r.getDebtor().getIban());
        System.out.printf("  creditor:    %-30s  IBAN: %s%n",
                r.getCreditor().getName(), r.getCreditor().getIban());
        System.out.printf("  remittance:  %s%n", r.getRemittanceInfo());
    }

    private static String timestamp() {
        return String.valueOf(System.currentTimeMillis()).substring(5);
    }
}
