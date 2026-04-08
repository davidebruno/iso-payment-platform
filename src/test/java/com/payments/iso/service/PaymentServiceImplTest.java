package com.payments.iso.service;

import com.payments.iso.exception.DuplicatePaymentException;
import com.payments.iso.exception.PaymentNotFoundException;
import com.payments.iso.exception.PaymentValidationException;
import com.payments.iso.kafka.producer.PaymentEventProducer;
import com.payments.iso.mapper.PaymentMapper;
import com.payments.iso.model.dto.PaymentDto;
import com.payments.iso.model.dto.PaymentEvent;
import com.payments.iso.model.entity.Payment;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.model.enums.PaymentType;
import com.payments.iso.repository.PaymentMessageAuditRepository;
import com.payments.iso.repository.PaymentRepository;
import com.payments.iso.service.impl.PaymentServiceImpl;
import com.payments.iso.util.IbanValidator;
import com.payments.iso.util.IdempotencyService;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link PaymentServiceImpl}.
 *
 * <p>Uses Mockito strict stubs to catch unnecessary stubbing early.
 * Database, Redis, Kafka, and MongoDB are fully mocked — no container required.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PaymentServiceImpl Unit Tests")
class PaymentServiceImplTest {

    // ── Mocks ─────────────────────────────────────────────────────────────────

    @Mock private PaymentRepository            paymentRepository;
    @Mock private PaymentMessageAuditRepository auditRepository;
    @Mock private PaymentMapper                paymentMapper;
    @Mock private PaymentEventProducer         eventProducer;
    @Mock private IdempotencyService           idempotencyService;
    @Mock private IbanValidator                ibanValidator;
    @Mock private MeterRegistry               meterRegistry;
    @Mock private Counter                      counter;

    @InjectMocks
    private PaymentServiceImpl paymentService;

    // ── Fixtures ──────────────────────────────────────────────────────────────

    private static final UUID   PAYMENT_ID   = UUID.randomUUID();
    private static final String E2E_ID       = "E2E-TEST-0001";
    private static final String MSG_ID       = "MSG-TEST-0001";
    private static final String DEBTOR_IBAN  = "DE89370400440532013000";
    private static final String CREDITOR_IBAN= "GB29NWBK60161331926819";

    private PaymentDto.CreditTransferRequest validRequest;
    private Payment                          savedPayment;
    private PaymentDto.PaymentResponse       responseDto;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(paymentService, "institutionBic", "DEUTDEDB");

        // Stub MeterRegistry to return a no-op Counter for any tag combination
        when(meterRegistry.counter(anyString(), any(String[].class))).thenReturn(counter);
        when(meterRegistry.counter(anyString())).thenReturn(counter);
        doNothing().when(counter).increment();

        validRequest = PaymentDto.CreditTransferRequest.builder()
                .messageId(MSG_ID)
                .endToEndId(E2E_ID)
                .paymentType(PaymentType.SCT_INST)
                .amount(new BigDecimal("1500.00"))
                .currency("EUR")
                .debtor(new PaymentDto.PartyDto("Alice Debtor", DEBTOR_IBAN, "DEUTDEDB", "Deutsche Bank"))
                .creditor(new PaymentDto.PartyDto("Bob Creditor", CREDITOR_IBAN, "NWBKGB2L", "NatWest"))
                .remittanceInfo("Invoice INV-2024-001")
                .build();

        savedPayment = Payment.builder()
                .id(PAYMENT_ID)
                .messageId(MSG_ID)
                .endToEndId(E2E_ID)
                .transactionId("TXN-ABC123")
                .uetr(UUID.randomUUID().toString())
                .paymentType(PaymentType.SCT_INST)
                .status(PaymentStatus.ACCEPTED_TECHNICAL_VALIDATION)
                .instructedAmount(new BigDecimal("1500.00"))
                .currency("EUR")
                .debtorName("Alice Debtor")
                .debtorIban(DEBTOR_IBAN)
                .creditorName("Bob Creditor")
                .creditorIban(CREDITOR_IBAN)
                .creationDateTime(Instant.now())
                .build();

        responseDto = PaymentDto.PaymentResponse.builder()
                .id(PAYMENT_ID)
                .messageId(MSG_ID)
                .endToEndId(E2E_ID)
                .status(PaymentStatus.ACCEPTED_TECHNICAL_VALIDATION)
                .instructedAmount(new BigDecimal("1500.00"))
                .currency("EUR")
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // initiatePayment
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("initiatePayment()")
    class InitiatePayment {

        @Test
        @DisplayName("Should persist payment and publish Kafka event on happy path")
        void shouldInitiatePaymentSuccessfully() {
            // Arrange
            when(idempotencyService.isDuplicate(anyString())).thenReturn(false);
            doNothing().when(ibanValidator).validate(anyString());
            when(paymentRepository.findPotentialDuplicates(any(), any(), any(), any(), any()))
                    .thenReturn(Collections.emptyList());
            when(paymentMapper.toEntity(validRequest)).thenReturn(savedPayment);
            when(paymentRepository.save(any(Payment.class))).thenReturn(savedPayment);
            when(auditRepository.save(any())).thenReturn(null);
            when(paymentMapper.toResponse(savedPayment)).thenReturn(responseDto);
            doNothing().when(idempotencyService).markProcessed(anyString(), anyString());
            doNothing().when(eventProducer).publish(anyString(), anyString(), any(PaymentEvent.class));

            // Act
            PaymentDto.PaymentResponse result = paymentService.initiatePayment(validRequest);

            // Assert
            assertThat(result).isNotNull();
            assertThat(result.getEndToEndId()).isEqualTo(E2E_ID);
            assertThat(result.getStatus()).isEqualTo(PaymentStatus.ACCEPTED_TECHNICAL_VALIDATION);

            verify(paymentRepository).save(any(Payment.class));
            verify(auditRepository).save(any());
            verify(eventProducer).publish(eq("payment.initiated"), eq(E2E_ID), any(PaymentEvent.class));
            verify(idempotencyService).markProcessed(anyString(), eq(PAYMENT_ID.toString()));
        }

        @Test
        @DisplayName("Should return existing payment on idempotent replay")
        void shouldReturnExistingPaymentOnIdempotentReplay() {
            // Arrange
            when(idempotencyService.isDuplicate(anyString())).thenReturn(true);
            when(paymentRepository.findByEndToEndId(E2E_ID)).thenReturn(Optional.of(savedPayment));
            when(paymentMapper.toResponse(savedPayment)).thenReturn(responseDto);

            // Act
            PaymentDto.PaymentResponse result = paymentService.initiatePayment(validRequest);

            // Assert
            assertThat(result.getEndToEndId()).isEqualTo(E2E_ID);
            verify(paymentRepository, never()).save(any());
            verify(eventProducer, never()).publish(any(), any(), any());
        }

        @Test
        @DisplayName("Should throw DuplicatePaymentException when duplicate fingerprint detected")
        void shouldThrowOnDuplicateFingerprint() {
            // Arrange
            when(idempotencyService.isDuplicate(anyString())).thenReturn(false);
            doNothing().when(ibanValidator).validate(anyString());
            when(paymentRepository.findPotentialDuplicates(any(), any(), any(), any(), any()))
                    .thenReturn(List.of(savedPayment));

            // Act & Assert
            assertThatThrownBy(() -> paymentService.initiatePayment(validRequest))
                    .isInstanceOf(DuplicatePaymentException.class)
                    .hasMessageContaining("Potential duplicate");

            verify(paymentRepository, never()).save(any());
        }

        @Test
        @DisplayName("Should throw PaymentValidationException on invalid IBAN")
        void shouldThrowOnInvalidIban() {
            // Arrange
            when(idempotencyService.isDuplicate(anyString())).thenReturn(false);
            doThrow(new PaymentValidationException("IBAN check digit invalid"))
                    .when(ibanValidator).validate(DEBTOR_IBAN);

            // Act & Assert
            assertThatThrownBy(() -> paymentService.initiatePayment(validRequest))
                    .isInstanceOf(PaymentValidationException.class)
                    .hasMessageContaining("IBAN check digit invalid");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // getPayment
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getPayment()")
    class GetPayment {

        @Test
        @DisplayName("Should return payment response for valid ID")
        void shouldReturnPaymentForValidId() {
            when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(savedPayment));
            when(paymentMapper.toResponse(savedPayment)).thenReturn(responseDto);

            PaymentDto.PaymentResponse result = paymentService.getPayment(PAYMENT_ID);

            assertThat(result.getId()).isEqualTo(PAYMENT_ID);
        }

        @Test
        @DisplayName("Should throw PaymentNotFoundException for unknown ID")
        void shouldThrowForUnknownId() {
            UUID unknownId = UUID.randomUUID();
            when(paymentRepository.findById(unknownId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> paymentService.getPayment(unknownId))
                    .isInstanceOf(PaymentNotFoundException.class);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // processStatusReport
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("processStatusReport()")
    class ProcessStatusReport {

        @Test
        @DisplayName("Should update status to SETTLED and set settlementDate")
        void shouldUpdateStatusOnSettlement() {
            PaymentDto.StatusReport report = PaymentDto.StatusReport.builder()
                    .originalMessageId(MSG_ID)
                    .transactionStatus(PaymentStatus.ACCEPTED_SETTLEMENT_COMPLETED)
                    .statusReasonCode("ACSC")
                    .build();

            when(paymentRepository.findByMessageId(MSG_ID)).thenReturn(Optional.of(savedPayment));
            when(paymentRepository.save(any())).thenReturn(savedPayment);
            when(paymentMapper.toResponse(any())).thenReturn(responseDto);
            doNothing().when(eventProducer).publish(anyString(), anyString(), any());

            PaymentDto.PaymentResponse result = paymentService.processStatusReport(report);

            assertThat(result).isNotNull();
            verify(paymentRepository).save(argThat(p ->
                    p.getStatus() == PaymentStatus.ACCEPTED_SETTLEMENT_COMPLETED &&
                    p.getSettlementDate() != null));
        }

        @Test
        @DisplayName("Should throw PaymentNotFoundException for unknown original message ID")
        void shouldThrowForUnknownMessageId() {
            PaymentDto.StatusReport report = PaymentDto.StatusReport.builder()
                    .originalMessageId("UNKNOWN-MSG")
                    .transactionStatus(PaymentStatus.REJECTED)
                    .build();

            when(paymentRepository.findByMessageId("UNKNOWN-MSG")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> paymentService.processStatusReport(report))
                    .isInstanceOf(PaymentNotFoundException.class);
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // cancelPayment
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("cancelPayment()")
    class CancelPayment {

        @Test
        @DisplayName("Should cancel a PENDING payment successfully")
        void shouldCancelPendingPayment() {
            savedPayment.setStatus(PaymentStatus.PENDING);
            when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(savedPayment));
            when(paymentRepository.save(any())).thenReturn(savedPayment);
            when(paymentMapper.toResponse(any())).thenReturn(responseDto);
            doNothing().when(eventProducer).publish(anyString(), anyString(), any());

            paymentService.cancelPayment(PAYMENT_ID, "DUPL");

            verify(paymentRepository).save(argThat(p ->
                    p.getStatus() == PaymentStatus.CANCELLED &&
                    "DUPL".equals(p.getStatusReasonCode())));
        }

        @Test
        @DisplayName("Should throw when attempting to cancel a SETTLED payment")
        void shouldThrowWhenCancellingSettledPayment() {
            savedPayment.setStatus(PaymentStatus.SETTLED);
            when(paymentRepository.findById(PAYMENT_ID)).thenReturn(Optional.of(savedPayment));

            assertThatThrownBy(() -> paymentService.cancelPayment(PAYMENT_ID, "DUPL"))
                    .isInstanceOf(com.payments.iso.exception.PaymentProcessingException.class)
                    .hasMessageContaining("Cannot cancel a settled payment");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // processCardAuthorisation
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("processCardAuthorisation()")
    class CardAuthorisation {

        @Test
        @DisplayName("Should reject card auth above single-transaction limit")
        void shouldRejectHighValueCardAuth() {
            PaymentDto.CardAuthRequest request = PaymentDto.CardAuthRequest.builder()
                    .maskedPan("411111******1111")
                    .amount(new BigDecimal("15000.00"))   // above 10,000 limit
                    .currency("EUR")
                    .terminalId("TERM0001")
                    .merchantId("MERCH001")
                    .merchantName("Big Store")
                    .mcc("5411")
                    .stan("000001")
                    .build();

            when(paymentRepository.save(any())).thenReturn(savedPayment);
            when(paymentMapper.toResponse(any())).thenReturn(responseDto);
            doNothing().when(eventProducer).publish(anyString(), anyString(), any());

            paymentService.processCardAuthorisation(request);

            verify(paymentRepository).save(argThat(p ->
                    p.getStatus() == PaymentStatus.REJECTED));
        }

        @Test
        @DisplayName("Should accept card auth within single-transaction limit")
        void shouldAcceptNormalCardAuth() {
            PaymentDto.CardAuthRequest request = PaymentDto.CardAuthRequest.builder()
                    .maskedPan("411111******1111")
                    .amount(new BigDecimal("250.00"))
                    .currency("EUR")
                    .terminalId("TERM0001")
                    .merchantId("MERCH001")
                    .merchantName("Coffee Shop")
                    .mcc("5812")
                    .stan("000002")
                    .build();

            when(paymentRepository.save(any())).thenReturn(savedPayment);
            when(paymentMapper.toResponse(any())).thenReturn(responseDto);
            doNothing().when(eventProducer).publish(anyString(), anyString(), any());

            paymentService.processCardAuthorisation(request);

            verify(paymentRepository).save(argThat(p ->
                    p.getStatus() == PaymentStatus.ACCEPTED_TECHNICAL_VALIDATION));
        }
    }
}
