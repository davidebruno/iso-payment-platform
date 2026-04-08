package com.payments.iso.service;

import com.payments.iso.model.dto.PaymentDto;
import com.payments.iso.model.enums.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Primary domain service for ISO 20022 Payment processing.
 */
public interface PaymentService {

    /**
     * Initiate a new ISO 20022 Credit Transfer (pacs.008).
     * Validates, persists to Oracle, publishes Kafka event, archives to MongoDB.
     */
    PaymentDto.PaymentResponse initiatePayment(PaymentDto.CreditTransferRequest request);

    /**
     * Retrieve a payment by its UUID primary key.
     */
    PaymentDto.PaymentResponse getPayment(UUID id);

    /**
     * Retrieve a payment by ISO 20022 End-to-End Identification.
     */
    PaymentDto.PaymentResponse getPaymentByEndToEndId(String endToEndId);

    /**
     * Process an inbound ISO 20022 pacs.002 Payment Status Report.
     */
    PaymentDto.PaymentResponse processStatusReport(PaymentDto.StatusReport statusReport);

    /**
     * Process an ISO 8583 card authorisation request (MTI 0100).
     */
    PaymentDto.PaymentResponse processCardAuthorisation(PaymentDto.CardAuthRequest request);

    /**
     * Update payment status (internal / settlement engine).
     */
    PaymentDto.PaymentResponse updatePaymentStatus(UUID id, PaymentStatus newStatus, String reasonCode);

    /**
     * Paginated search with optional filters.
     */
    Page<PaymentDto.PaymentResponse> searchPayments(PaymentDto.SearchFilter filter, Pageable pageable);

    /**
     * Cancel a payment before settlement.
     */
    PaymentDto.PaymentResponse cancelPayment(UUID id, String reasonCode);
}
