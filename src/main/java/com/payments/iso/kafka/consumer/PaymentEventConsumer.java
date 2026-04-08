package com.payments.iso.kafka.consumer;

import com.payments.iso.model.dto.PaymentEvent;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.service.PaymentService;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.support.Acknowledgment;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * Kafka consumer for ISO payment lifecycle events.
 *
 * <p>Uses manual acknowledgement ({@code MANUAL_IMMEDIATE}) and
 * {@link RetryableTopic} for automatic dead-letter-queue (DLQ) routing
 * after 3 failed attempts.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventConsumer {

    private final PaymentService  paymentService;
    private final MeterRegistry   meterRegistry;

    // ── Settlement Confirmation Consumer ─────────────────────────────────────

    @RetryableTopic(
        attempts = "3",
        backoff = @Backoff(delay = 1000, multiplier = 2.0),
        dltTopicSuffix = ".DLT"
    )
    @KafkaListener(
        topics    = "${payment.kafka.topics.payment-settled}",
        groupId   = "iso-payment-settlement-group",
        containerFactory = "kafkaListenerContainerFactory"
    )
    public void onPaymentSettled(
            ConsumerRecord<String, PaymentEvent> record,
            @Header(KafkaHeaders.RECEIVED_TOPIC)     String topic,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET)             long offset,
            Acknowledgment ack) {

        PaymentEvent event = record.value();
        log.info("Received settlement event: topic={}, partition={}, offset={}, paymentId={}",
                topic, partition, offset, event.getPaymentId());

        try {
            paymentService.updatePaymentStatus(
                    event.getPaymentId(),
                    PaymentStatus.SETTLED,
                    "ACSC");

            meterRegistry.counter("kafka.events.consumed",
                    "topic", topic, "status", "success").increment();

            ack.acknowledge();
            log.info("Settlement confirmed for paymentId={}", event.getPaymentId());

        } catch (Exception e) {
            log.error("Error processing settlement for paymentId={}: {}",
                    event.getPaymentId(), e.getMessage(), e);
            meterRegistry.counter("kafka.events.consumed",
                    "topic", topic, "status", "error").increment();
            throw e;  // triggers RetryableTopic retry
        }
    }

    // ── Payment Processed Consumer (pacs.002 responses from clearing) ─────────

    @RetryableTopic(attempts = "3", backoff = @Backoff(delay = 500, multiplier = 1.5))
    @KafkaListener(
        topics    = "${payment.kafka.topics.payment-processed}",
        groupId   = "iso-payment-status-group"
    )
    public void onPaymentProcessed(
            ConsumerRecord<String, PaymentEvent> record,
            Acknowledgment ack) {

        PaymentEvent event = record.value();
        log.info("Received payment-processed event: paymentId={}, type={}",
                event.getPaymentId(), event.getType());

        try {
            // In a real system, deserialise the data field into StatusReport
            // and call processStatusReport(). Simplified here:
            meterRegistry.counter("kafka.payment.processed").increment();
            ack.acknowledge();
        } catch (Exception e) {
            log.error("Error in payment-processed consumer: {}", e.getMessage(), e);
            throw e;
        }
    }

    // ── DLT Handler ────────────────────────────────────────────────────────────

    @KafkaListener(
        topics    = "payment.settled.DLT",
        groupId   = "iso-payment-dlt-group"
    )
    public void onDeadLetterMessage(
            ConsumerRecord<String, PaymentEvent> record,
            Acknowledgment ack) {

        PaymentEvent event = record.value();
        log.error("DLT message received – manual intervention required: paymentId={}, type={}",
                event != null ? event.getPaymentId() : "UNKNOWN",
                event != null ? event.getType()       : "UNKNOWN");

        meterRegistry.counter("kafka.dlt.received").increment();
        // In production: alert PagerDuty / create ops ticket / send to quarantine DB
        ack.acknowledge();
    }
}
