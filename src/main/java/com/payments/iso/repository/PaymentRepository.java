package com.payments.iso.repository;

import com.payments.iso.model.entity.Payment;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.model.enums.PaymentType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for {@link Payment} entities stored in Oracle 23ai.
 *
 * <p>Custom JPQL / native Oracle SQL queries are used for high-throughput
 * financial reporting and batch settlement operations.
 */
@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    // ── Basic Lookups ─────────────────────────────────────────────────────────

    Optional<Payment> findByEndToEndId(String endToEndId);

    Optional<Payment> findByMessageId(String messageId);

    Optional<Payment> findByUetr(String uetr);

    boolean existsByEndToEndId(String endToEndId);

    // ── Status Queries ────────────────────────────────────────────────────────

    Page<Payment> findByStatus(PaymentStatus status, Pageable pageable);

    Page<Payment> findByPaymentTypeAndStatus(PaymentType type, PaymentStatus status, Pageable pageable);

    // ── IBAN-based lookups ────────────────────────────────────────────────────

    Page<Payment> findByCreditorIban(String creditorIban, Pageable pageable);

    Page<Payment> findByDebtorIban(String debtorIban, Pageable pageable);

    // ── Date Range Queries ────────────────────────────────────────────────────

    @Query("""
           SELECT p FROM Payment p
           WHERE p.createdAt BETWEEN :from AND :to
           AND (:status IS NULL OR p.status = :status)
           AND (:type   IS NULL OR p.paymentType = :type)
           ORDER BY p.createdAt DESC
           """)
    Page<Payment> findByDateRangeAndFilters(
            @Param("from")   Instant from,
            @Param("to")     Instant to,
            @Param("status") PaymentStatus status,
            @Param("type")   PaymentType type,
            Pageable pageable);

    // ── Settlement Batch ──────────────────────────────────────────────────────

    @Query("""
           SELECT p FROM Payment p
           WHERE p.status = com.payments.iso.model.enums.PaymentStatus.ACCEPTED_SETTLEMENT_IN_PROCESS
           AND p.requestedExecutionDate <= :cutoff
           AND p.paymentType IN :types
           ORDER BY p.instructedAmount DESC
           """)
    List<Payment> findPendingSettlement(
            @Param("cutoff") Instant cutoff,
            @Param("types")  List<PaymentType> types);

    // ── Bulk Status Update (optimistic-lock-aware) ────────────────────────────

    @Modifying
    @Query("""
           UPDATE Payment p
           SET p.status = :newStatus,
               p.settlementDate = :settlementDate,
               p.updatedBy = :updatedBy
           WHERE p.id IN :ids
           AND p.status = :expectedStatus
           """)
    int bulkUpdateStatus(
            @Param("ids")            List<UUID> ids,
            @Param("expectedStatus") PaymentStatus expectedStatus,
            @Param("newStatus")      PaymentStatus newStatus,
            @Param("settlementDate") Instant settlementDate,
            @Param("updatedBy")      String updatedBy);

    // ── Aggregation / Reporting (native Oracle SQL) ───────────────────────────

    @Query(value = """
           SELECT p.currency,
                  p.payment_type,
                  COUNT(*)              AS total_count,
                  SUM(p.instructed_amount) AS total_amount,
                  AVG(p.instructed_amount) AS avg_amount,
                  MAX(p.instructed_amount) AS max_amount
           FROM   payments p
           WHERE  p.created_at >= :from
           AND    p.created_at <  :to
           AND    p.status     = :status
           GROUP  BY p.currency, p.payment_type
           ORDER  BY total_amount DESC
           """, nativeQuery = true)
    List<Object[]> aggregateByTypeAndCurrency(
            @Param("from")   Instant from,
            @Param("to")     Instant to,
            @Param("status") String status);

    // ── High-Value Threshold Alert ────────────────────────────────────────────

    @Query("""
           SELECT p FROM Payment p
           WHERE p.instructedAmount >= :threshold
           AND p.createdAt >= :since
           AND p.status NOT IN (
               com.payments.iso.model.enums.PaymentStatus.REJECTED,
               com.payments.iso.model.enums.PaymentStatus.CANCELLED
           )
           ORDER BY p.instructedAmount DESC
           """)
    List<Payment> findHighValuePayments(
            @Param("threshold") BigDecimal threshold,
            @Param("since")     Instant since);

    // ── Duplicate Detection ───────────────────────────────────────────────────

    @Query("""
           SELECT p FROM Payment p
           WHERE p.debtorIban    = :debtorIban
           AND   p.creditorIban  = :creditorIban
           AND   p.instructedAmount = :amount
           AND   p.currency      = :currency
           AND   p.createdAt     >= :since
           AND   p.status NOT IN (
               com.payments.iso.model.enums.PaymentStatus.REJECTED,
               com.payments.iso.model.enums.PaymentStatus.CANCELLED
           )
           """)
    List<Payment> findPotentialDuplicates(
            @Param("debtorIban")   String debtorIban,
            @Param("creditorIban") String creditorIban,
            @Param("amount")       BigDecimal amount,
            @Param("currency")     String currency,
            @Param("since")        Instant since);
}
