package com.payments.iso.kafka.producer;

import com.payments.iso.model.dto.PaymentEvent;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.common.header.internals.RecordHeader;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;

/**
 * Kafka producer for ISO Payment domain events.
 *
 * <p>Uses idempotent producer with {@code acks=all} and {@code retries=3}
 * to guarantee exactly-once delivery to the broker (assuming Kafka 3.x+
 * with transactions enabled).
 *
 * <p>Topic partition key = {@code endToEndId} → preserves ordering per payment.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class PaymentEventProducer {

    private final KafkaTemplate<String, PaymentEvent> kafkaTemplate;
    private final MeterRegistry meterRegistry;

    /**
     * Publish a {@link PaymentEvent} to the given Kafka topic.
     *
     * @param topic       destination topic name
     * @param partitionKey message key (end-to-end ID) for partition ordering
     * @param event       domain event payload
     */
    public void publish(String topic, String partitionKey, PaymentEvent event) {

        ProducerRecord<String, PaymentEvent> record = new ProducerRecord<>(topic, partitionKey, event);

        // Add CloudEvents headers
        record.headers()
              .add(new RecordHeader("ce_type",        event.getType().getBytes(StandardCharsets.UTF_8)))
              .add(new RecordHeader("ce_specversion", "1.0".getBytes(StandardCharsets.UTF_8)))
              .add(new RecordHeader("ce_source",      event.getSource().getBytes(StandardCharsets.UTF_8)))
              .add(new RecordHeader("ce_id",          event.getId().getBytes(StandardCharsets.UTF_8)));

        if (event.getTraceId() != null) {
            record.headers().add(new RecordHeader("X-B3-TraceId",
                    event.getTraceId().getBytes(StandardCharsets.UTF_8)));
        }

        CompletableFuture<SendResult<String, PaymentEvent>> future = kafkaTemplate.send(record);

        future.whenComplete((result, ex) -> {
            if (ex == null) {
                log.debug("Event published: topic={}, partition={}, offset={}, key={}",
                        topic,
                        result.getRecordMetadata().partition(),
                        result.getRecordMetadata().offset(),
                        partitionKey);
                meterRegistry.counter("kafka.events.published",
                        "topic", topic, "type", event.getType()).increment();
            } else {
                log.error("Failed to publish event: topic={}, key={}, error={}",
                        topic, partitionKey, ex.getMessage(), ex);
                meterRegistry.counter("kafka.events.failed",
                        "topic", topic).increment();
            }
        });
    }
}
