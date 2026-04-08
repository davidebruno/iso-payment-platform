package com.payments.iso.model.entity;

import lombok.*;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Immutable ISO Message Archive stored in MongoDB.
 *
 * <p>Every inbound and outbound ISO 20022 XML payload, ISO 8583 bitmap
 * message, and status notification is persisted here verbatim.  The
 * collection acts as the system-of-record for regulatory compliance,
 * dispute resolution, and reconciliation.
 *
 * <p>Documents are append-only – updates are never performed.
 */
@Document(collection = "payment_message_audit")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class PaymentMessageAudit {

    @Id
    private String id;                         // MongoDB ObjectId

    // ── Correlation ───────────────────────────────────────────────────────────

    @Indexed
    @Field("payment_id")
    private UUID paymentId;                    // FK → Oracle PAYMENTS.ID

    @Indexed(unique = true)
    @Field("message_id")
    private String messageId;                  // ISO 20022 MsgId / ISO 8583 STAN

    @Indexed
    @Field("end_to_end_id")
    private String endToEndId;

    @Field("uetr")
    private String uetr;

    // ── Message Metadata ──────────────────────────────────────────────────────

    /** e.g. pacs.008.001.08, pacs.002.001.10, camt.053.001.08, ISO8583-v1987 */
    @Field("message_type")
    private String messageType;

    /** INBOUND | OUTBOUND */
    @Field("direction")
    private String direction;

    /** RAW_XML | JSON | ISO8583_BINARY_HEX */
    @Field("format")
    private String format;

    // ── Payload ───────────────────────────────────────────────────────────────

    /** Full verbatim message payload (XML/JSON string or hex-encoded binary) */
    @Field("raw_payload")
    private String rawPayload;

    /** Parsed field map for ad-hoc querying without XML parsing */
    @Field("parsed_fields")
    private Map<String, Object> parsedFields;

    // ── Network / Channel ─────────────────────────────────────────────────────

    @Field("channel")
    private String channel;                   // SWIFT_GPI | SEPA | CARD | ACH

    @Field("sender_bic")
    private String senderBic;

    @Field("receiver_bic")
    private String receiverBic;

    @Field("network_reference")
    private String networkReference;          // SWIFT MIR / SEPA clearing ref

    // ── Processing ────────────────────────────────────────────────────────────

    @Field("processing_status")
    private String processingStatus;

    @Field("error_code")
    private String errorCode;

    @Field("error_description")
    private String errorDescription;

    @Field("processing_duration_ms")
    private Long processingDurationMs;

    // ── Timestamps ────────────────────────────────────────────────────────────

    @Indexed
    @Field("received_at")
    private Instant receivedAt;

    @Field("processed_at")
    private Instant processedAt;

    @Field("archived_at")
    private Instant archivedAt;
}
