package com.payments.iso.model.dto;

import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Kafka domain event envelope — wraps any payment event published to the
 * event bus.  Follows CloudEvents 1.0 naming conventions.
 */
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PaymentEvent {

    /** CloudEvents specversion */
    private String specVersion = "1.0";

    /** CloudEvents type, e.g. "com.payments.iso.payment.initiated" */
    private String type;

    /** Event source URI */
    private String source = "/iso-payment-platform";

    /** Unique event ID */
    private String id;

    /** ISO 8601 timestamp */
    private Instant time;

    /** Data content type */
    private String dataContentType = "application/json";

    // ── Correlation IDs ───────────────────────────────────────────────────────

    private UUID paymentId;
    private String messageId;
    private String endToEndId;
    private String uetr;

    // ── Payload ────────────────────────────────────────────────────────────────

    private Object data;                      // Polymorphic payload

    // ── Tracing ────────────────────────────────────────────────────────────────

    private String traceId;
    private String spanId;

    public static PaymentEvent of(String type, UUID paymentId, String endToEndId, Object data) {
        return PaymentEvent.builder()
                .id(UUID.randomUUID().toString())
                .type(type)
                .time(Instant.now())
                .paymentId(paymentId)
                .endToEndId(endToEndId)
                .data(data)
                .build();
    }
}
