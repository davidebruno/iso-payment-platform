package com.payments.iso.repository;

import com.payments.iso.model.entity.PaymentMessageAudit;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * MongoDB repository for the immutable ISO message audit trail.
 */
@Repository
public interface PaymentMessageAuditRepository extends MongoRepository<PaymentMessageAudit, String> {

    Optional<PaymentMessageAudit> findByMessageId(String messageId);

    List<PaymentMessageAudit> findByPaymentId(UUID paymentId);

    Page<PaymentMessageAudit> findByEndToEndId(String endToEndId, Pageable pageable);

    @Query("{ 'received_at': { $gte: ?0, $lt: ?1 }, 'processing_status': ?2 }")
    Page<PaymentMessageAudit> findByDateRangeAndStatus(Instant from, Instant to, String status, Pageable pageable);

    @Query("{ 'payment_id': ?0, 'direction': ?1 }")
    List<PaymentMessageAudit> findByPaymentIdAndDirection(UUID paymentId, String direction);

    long countByMessageTypeAndReceivedAtBetween(String messageType, Instant from, Instant to);
}
