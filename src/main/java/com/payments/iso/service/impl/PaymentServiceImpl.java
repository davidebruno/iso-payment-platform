package com.payments.iso.service.impl;

import com.payments.iso.exception.DuplicatePaymentException;
import com.payments.iso.exception.PaymentNotFoundException;
import com.payments.iso.exception.PaymentProcessingException;
import com.payments.iso.kafka.producer.PaymentEventProducer;
import com.payments.iso.mapper.PaymentMapper;
import com.payments.iso.model.dto.PaymentDto;
import com.payments.iso.model.dto.PaymentEvent;
import com.payments.iso.model.entity.Payment;
import com.payments.iso.model.entity.PaymentMessageAudit;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.model.enums.PaymentType;
import com.payments.iso.repository.PaymentMessageAuditRepository;
import com.payments.iso.repository.PaymentRepository;
import com.payments.iso.service.PaymentService;
import com.payments.iso.util.IbanValidator;
import com.payments.iso.util.IdempotencyService;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.micrometer.core.annotation.Timed;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

/**
 * Core ISO 20022 / ISO 8583 Payment processing service.
 *
 * <p>Transaction boundaries are set at service method level using Oracle's
 * READ_COMMITTED isolation. Kafka events are published <em>after</em> the DB
 * transaction commits (via {@link org.springframework.transaction.event.TransactionalEventListener})
 * to guarantee at-least-once delivery.
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class PaymentServiceImpl implements PaymentService {

    // ── Constants ─────────────────────────────────────────────────────────────

    private static final String TOPIC_INITIATED  = "payment.initiated";
    private static final String TOPIC_PROCESSED  = "payment.processed";
    private static final String TOPIC_FAILED     = "payment.failed";
    private static final String DUPLICATE_WINDOW = "5 minutes";

    @Value("${payment.iso20022.bic}")
    private String institutionBic;

    // ── Dependencies ──────────────────────────────────────────────────────────

    private final PaymentRepository            paymentRepository;
    private final PaymentMessageAuditRepository auditRepository;
    private final PaymentMapper                paymentMapper;
    private final PaymentEventProducer         eventProducer;
    private final IdempotencyService           idempotencyService;
    private final IbanValidator                ibanValidator;
    private final MeterRegistry               meterRegistry;

    // ─────────────────────────────────────────────────────────────────────────
    // INITIATE PAYMENT – pacs.008
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    @Timed(value = "payment.initiation.duration", description = "Time to initiate a payment")
    @CircuitBreaker(name = "paymentProcessor", fallbackMethod = "initiatePaymentFallback")
    @Retry(name = "paymentProcessor")
    public PaymentDto.PaymentResponse initiatePayment(PaymentDto.CreditTransferRequest request) {

        long startMs = System.currentTimeMillis();
        log.info("Initiating payment: endToEndId={}, amount={} {}",
                request.getEndToEndId(), request.getAmount(), request.getCurrency());

        // 1. Idempotency check (Redis)
        String idempotencyKey = "pmt:idem:" + request.getEndToEndId();
        if (idempotencyService.isDuplicate(idempotencyKey)) {
            log.warn("Idempotent replay detected for endToEndId={}", request.getEndToEndId());
            return paymentRepository.findByEndToEndId(request.getEndToEndId())
                    .map(paymentMapper::toResponse)
                    .orElseThrow(() -> new PaymentProcessingException("Idempotency state inconsistency"));
        }

        // 2. IBAN validation
        ibanValidator.validate(request.getDebtor().getIban());
        ibanValidator.validate(request.getCreditor().getIban());

        // 3. Duplicate detection (Oracle query — same IBAN pair, amount, currency within 5 min)
        List<Payment> duplicates = paymentRepository.findPotentialDuplicates(
                request.getDebtor().getIban(),
                request.getCreditor().getIban(),
                request.getAmount(),
                request.getCurrency(),
                Instant.now().minus(5, ChronoUnit.MINUTES));

        if (!duplicates.isEmpty()) {
            meterRegistry.counter("payment.duplicate.detected").increment();
            throw new DuplicatePaymentException(
                    "Potential duplicate payment detected. Original: " + duplicates.get(0).getEndToEndId());
        }

        // 4. Build and persist entity
        Payment payment = paymentMapper.toEntity(request);
        payment.setTransactionId("TXN-" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase());
        payment.setUetr(request.getUetr() != null ? request.getUetr() : UUID.randomUUID().toString());
        payment.setStatus(PaymentStatus.ACCEPTED_TECHNICAL_VALIDATION);
        payment.setCreationDateTime(Instant.now());

        payment = paymentRepository.save(payment);
        log.info("Payment persisted: id={}, txId={}", payment.getId(), payment.getTransactionId());

        // 5. Archive ISO 20022 message to MongoDB
        archiveIso20022Message(payment, request, "INBOUND", startMs);

        // 6. Mark idempotency key in Redis (TTL = 24h)
        idempotencyService.markProcessed(idempotencyKey, payment.getId().toString());

        // 7. Publish domain event to Kafka
        PaymentEvent event = PaymentEvent.of(
                "com.payments.iso.payment.initiated",
                payment.getId(),
                payment.getEndToEndId(),
                paymentMapper.toResponse(payment));
        eventProducer.publish(TOPIC_INITIATED, payment.getEndToEndId(), event);

        meterRegistry.counter("payment.initiated", "type", payment.getPaymentType().name()).increment();

        return paymentMapper.toResponse(payment);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // STATUS REPORT – pacs.002
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    @Timed(value = "payment.status.update.duration")
    public PaymentDto.PaymentResponse processStatusReport(PaymentDto.StatusReport report) {

        log.info("Processing pacs.002 StatusReport: originalMsgId={}, status={}",
                report.getOriginalMessageId(), report.getTransactionStatus());

        Payment payment = paymentRepository.findByMessageId(report.getOriginalMessageId())
                .orElseThrow(() -> new PaymentNotFoundException(
                        "Payment not found for messageId: " + report.getOriginalMessageId()));

        PaymentStatus previousStatus = payment.getStatus();
        payment.setStatus(report.getTransactionStatus());
        payment.setStatusReasonCode(report.getStatusReasonCode());

        if (report.getTransactionStatus() == PaymentStatus.ACCEPTED_SETTLEMENT_COMPLETED) {
            payment.setSettlementDate(Instant.now());
        }

        payment = paymentRepository.save(payment);

        // Publish status change event
        PaymentEvent event = PaymentEvent.of(
                "com.payments.iso.payment.status.updated",
                payment.getId(),
                payment.getEndToEndId(),
                report);
        eventProducer.publish(TOPIC_PROCESSED, payment.getEndToEndId(), event);

        log.info("Payment status updated: id={}, {} -> {}", payment.getId(), previousStatus, payment.getStatus());
        return paymentMapper.toResponse(payment);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CARD AUTHORISATION – ISO 8583 MTI 0100
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    @Timed(value = "payment.card.auth.duration")
    public PaymentDto.PaymentResponse processCardAuthorisation(PaymentDto.CardAuthRequest request) {

        log.info("Processing ISO 8583 card auth: terminal={}, merchant={}, amount={} {}",
                request.getTerminalId(), request.getMerchantId(), request.getAmount(), request.getCurrency());

        // Build synthetic ISO 20022 payment entity from ISO 8583 fields
        Payment payment = Payment.builder()
                .messageId("ISO8583-" + request.getStan() + "-" + System.currentTimeMillis())
                .endToEndId("CARD-" + request.getTerminalId() + "-" + request.getStan())
                .transactionId("TXN-" + request.getStan())
                .uetr(UUID.randomUUID().toString())
                .paymentType(PaymentType.CARD_PRESENT)
                .status(PaymentStatus.PENDING)
                .instructedAmount(request.getAmount())
                .currency(request.getCurrency())
                .debtorName("CARDHOLDER-" + request.getMaskedPan())
                .debtorIban("CARD-" + request.getMaskedPan())
                .debtorBic(institutionBic)
                .creditorName(request.getMerchantName())
                .creditorIban("MERCHANT-" + request.getMerchantId())
                .creditorBic(institutionBic)
                .remittanceInfo("POS Auth MCC=" + request.getMcc())
                .creationDateTime(Instant.now())
                .build();

        // Apply simple authorisation rules
        payment.setStatus(authoriseCard(request));
        payment = paymentRepository.save(payment);

        PaymentEvent event = PaymentEvent.of(
                "com.payments.iso.card.auth",
                payment.getId(),
                payment.getEndToEndId(),
                paymentMapper.toResponse(payment));
        eventProducer.publish(TOPIC_PROCESSED, payment.getEndToEndId(), event);

        return paymentMapper.toResponse(payment);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // QUERIES (read-only, Redis-cached)
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Cacheable(value = "payments", key = "#id")
    public PaymentDto.PaymentResponse getPayment(UUID id) {
        return paymentRepository.findById(id)
                .map(paymentMapper::toResponse)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + id));
    }

    @Override
    @Cacheable(value = "payments", key = "'e2e:' + #endToEndId")
    public PaymentDto.PaymentResponse getPaymentByEndToEndId(String endToEndId) {
        return paymentRepository.findByEndToEndId(endToEndId)
                .map(paymentMapper::toResponse)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + endToEndId));
    }

    @Override
    public Page<PaymentDto.PaymentResponse> searchPayments(PaymentDto.SearchFilter filter, Pageable pageable) {
        return paymentRepository.findByDateRangeAndFilters(
                filter.getFromDate() != null ? filter.getFromDate() : Instant.EPOCH,
                filter.getToDate()   != null ? filter.getToDate()   : Instant.now().plusSeconds(60),
                filter.getStatus(),
                filter.getPaymentType(),
                pageable
        ).map(paymentMapper::toResponse);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // STATUS UPDATE
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    @CacheEvict(value = "payments", key = "#id")
    public PaymentDto.PaymentResponse updatePaymentStatus(UUID id, PaymentStatus newStatus, String reasonCode) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + id));

        payment.setStatus(newStatus);
        payment.setStatusReasonCode(reasonCode);
        if (newStatus == PaymentStatus.ACCEPTED_SETTLEMENT_COMPLETED || newStatus == PaymentStatus.SETTLED) {
            payment.setSettlementDate(Instant.now());
        }
        return paymentMapper.toResponse(paymentRepository.save(payment));
    }

    // ─────────────────────────────────────────────────────────────────────────
    // CANCEL
    // ─────────────────────────────────────────────────────────────────────────

    @Override
    @Transactional
    @CacheEvict(value = "payments", key = "#id")
    public PaymentDto.PaymentResponse cancelPayment(UUID id, String reasonCode) {
        Payment payment = paymentRepository.findById(id)
                .orElseThrow(() -> new PaymentNotFoundException("Payment not found: " + id));

        if (payment.getStatus() == PaymentStatus.ACCEPTED_SETTLEMENT_COMPLETED
                || payment.getStatus() == PaymentStatus.SETTLED) {
            throw new PaymentProcessingException("Cannot cancel a settled payment: " + id);
        }

        payment.setStatus(PaymentStatus.CANCELLED);
        payment.setStatusReasonCode(reasonCode != null ? reasonCode : "CUST");
        payment = paymentRepository.save(payment);

        PaymentEvent event = PaymentEvent.of(
                "com.payments.iso.payment.cancelled",
                payment.getId(),
                payment.getEndToEndId(),
                paymentMapper.toResponse(payment));
        eventProducer.publish(TOPIC_FAILED, payment.getEndToEndId(), event);

        return paymentMapper.toResponse(payment);
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PRIVATE HELPERS
    // ─────────────────────────────────────────────────────────────────────────

    private void archiveIso20022Message(Payment payment, PaymentDto.CreditTransferRequest req,
                                        String direction, long startMs) {
        PaymentMessageAudit audit = PaymentMessageAudit.builder()
                .paymentId(payment.getId())
                .messageId(payment.getMessageId())
                .endToEndId(payment.getEndToEndId())
                .uetr(payment.getUetr())
                .messageType("pacs.008.001.08")
                .direction(direction)
                .format("JSON")
                .channel("SEPA")
                .senderBic(payment.getDebtorBic())
                .receiverBic(institutionBic)
                .processingStatus("ACCEPTED")
                .processingDurationMs(System.currentTimeMillis() - startMs)
                .receivedAt(Instant.now())
                .archivedAt(Instant.now())
                .build();
        auditRepository.save(audit);
    }

    /**
     * Simplified card authorisation rules.
     * Production: delegate to fraud-scoring microservice via HTTP/gRPC.
     */
    private PaymentStatus authoriseCard(PaymentDto.CardAuthRequest request) {
        if (request.getAmount().compareTo(BigDecimal.valueOf(10_000)) > 0) {
            return PaymentStatus.REJECTED;               // Exceeds single-txn limit
        }
        return PaymentStatus.ACCEPTED_TECHNICAL_VALIDATION;
    }

    /** Resilience4j fallback when circuit breaker is OPEN */
    @SuppressWarnings("unused")
    public PaymentDto.PaymentResponse initiatePaymentFallback(
            PaymentDto.CreditTransferRequest request, Throwable t) {
        log.error("Circuit breaker OPEN – payment initiation rejected: {}", t.getMessage());
        meterRegistry.counter("payment.circuit.breaker.open").increment();
        throw new PaymentProcessingException("Payment service temporarily unavailable. Please retry.");
    }
}
