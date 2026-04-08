package com.payments.iso.kafka;

import com.payments.iso.kafka.consumer.PaymentEventConsumer;
import com.payments.iso.model.dto.PaymentEvent;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.service.PaymentService;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.support.Acknowledgment;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link PaymentEventConsumer}.
 *
 * <p>Uses Mockito to simulate ConsumerRecord and Acknowledgment — no
 * Kafka broker needed.  For full integration tests, use
 * {@code @EmbeddedKafka} or Testcontainers.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PaymentEventConsumer Unit Tests")
class PaymentEventConsumerTest {

    @Mock private PaymentService  paymentService;
    @Mock private Acknowledgment  ack;

    private MeterRegistry meterRegistry;

    @InjectMocks
    private PaymentEventConsumer consumer;

    private static final UUID PAYMENT_ID = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        meterRegistry = new SimpleMeterRegistry();
        // Re-inject real meter registry
        consumer = new PaymentEventConsumer(paymentService, meterRegistry);
    }

    @Test
    @DisplayName("Should process settlement event and acknowledge")
    void shouldProcessSettlementAndAck() {
        PaymentEvent event = PaymentEvent.of(
                "com.payments.iso.payment.settled",
                PAYMENT_ID,
                "E2E-KAFKA-001",
                null);

        ConsumerRecord<String, PaymentEvent> record =
                new ConsumerRecord<>("payment.settled", 0, 100L, "E2E-KAFKA-001", event);

        when(paymentService.updatePaymentStatus(PAYMENT_ID, PaymentStatus.SETTLED, "ACSC"))
                .thenReturn(null);

        consumer.onPaymentSettled(record, "payment.settled", 0, 100L, ack);

        verify(paymentService).updatePaymentStatus(PAYMENT_ID, PaymentStatus.SETTLED, "ACSC");
        verify(ack).acknowledge();
    }

    @Test
    @DisplayName("Should propagate exception on service failure (triggers retry)")
    void shouldPropagateExceptionForRetry() {
        PaymentEvent event = PaymentEvent.of(
                "com.payments.iso.payment.settled",
                PAYMENT_ID,
                "E2E-KAFKA-002",
                null);

        ConsumerRecord<String, PaymentEvent> record =
                new ConsumerRecord<>("payment.settled", 0, 101L, "E2E-KAFKA-002", event);

        when(paymentService.updatePaymentStatus(any(), any(), any()))
                .thenThrow(new RuntimeException("DB connection lost"));

        assertThatThrownBy(() ->
                consumer.onPaymentSettled(record, "payment.settled", 0, 101L, ack))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("DB connection lost");

        verify(ack, never()).acknowledge();
    }
}
