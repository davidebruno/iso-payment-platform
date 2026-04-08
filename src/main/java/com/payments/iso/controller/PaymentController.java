package com.payments.iso.controller;

import com.payments.iso.model.dto.PaymentDto;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.service.PaymentService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/**
 * REST API for ISO 20022 Payment operations.
 *
 * <p>Endpoints follow RESTful conventions and are versioned under {@code /v1}.
 * All endpoints require JWT Bearer authentication; role-based access is
 * enforced via Spring Security method-level annotations.
 */
@RestController
@RequestMapping("/v1/payments")
@RequiredArgsConstructor
@Slf4j
@Tag(name = "ISO Payments", description = "ISO 20022 / ISO 8583 Payment Processing API")
@SecurityRequirement(name = "bearerAuth")
public class PaymentController {

    private final PaymentService paymentService;

    // ── POST /v1/payments/credit-transfers ────────────────────────────────────

    @Operation(
        summary     = "Initiate a Credit Transfer (pacs.008)",
        description = "Submits a new ISO 20022 FI-to-FI Customer Credit Transfer. " +
                      "Supports SCT, SCT Inst, SWIFT MT103, and TARGET2.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Payment accepted"),
        @ApiResponse(responseCode = "400", description = "Validation error"),
        @ApiResponse(responseCode = "409", description = "Duplicate payment detected"),
        @ApiResponse(responseCode = "503", description = "Service temporarily unavailable")
    })
    @PostMapping("/credit-transfers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('PAYMENT_INITIATOR', 'ADMIN')")
    public ResponseEntity<PaymentDto.PaymentResponse> initiatePayment(
            @Valid @RequestBody PaymentDto.CreditTransferRequest request) {

        log.info("POST /v1/payments/credit-transfers endToEndId={}", request.getEndToEndId());
        PaymentDto.PaymentResponse response = paymentService.initiatePayment(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    // ── GET /v1/payments/{id} ─────────────────────────────────────────────────

    @Operation(summary = "Retrieve payment by ID")
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('PAYMENT_VIEWER', 'PAYMENT_INITIATOR', 'ADMIN')")
    public ResponseEntity<PaymentDto.PaymentResponse> getPayment(
            @PathVariable UUID id) {
        return ResponseEntity.ok(paymentService.getPayment(id));
    }

    // ── GET /v1/payments/end-to-end/{endToEndId} ──────────────────────────────

    @Operation(summary = "Retrieve payment by ISO 20022 End-to-End ID")
    @GetMapping("/end-to-end/{endToEndId}")
    @PreAuthorize("hasAnyRole('PAYMENT_VIEWER', 'PAYMENT_INITIATOR', 'ADMIN')")
    public ResponseEntity<PaymentDto.PaymentResponse> getPaymentByEndToEndId(
            @PathVariable String endToEndId) {
        return ResponseEntity.ok(paymentService.getPaymentByEndToEndId(endToEndId));
    }

    // ── POST /v1/payments/status-reports ─────────────────────────────────────

    @Operation(
        summary     = "Process Payment Status Report (pacs.002)",
        description = "Accepts an ISO 20022 pacs.002 FIToFIPaymentStatusReport from a clearing or settlement system.")
    @PostMapping("/status-reports")
    @PreAuthorize("hasAnyRole('CLEARING_SYSTEM', 'ADMIN')")
    public ResponseEntity<PaymentDto.PaymentResponse> processStatusReport(
            @Valid @RequestBody PaymentDto.StatusReport statusReport) {
        return ResponseEntity.ok(paymentService.processStatusReport(statusReport));
    }

    // ── POST /v1/payments/card-authorisations ─────────────────────────────────

    @Operation(
        summary     = "Process Card Authorisation (ISO 8583 MTI 0100)",
        description = "Handles a card-present or card-not-present authorisation in ISO 8583 format.")
    @PostMapping("/card-authorisations")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAnyRole('CARD_PROCESSOR', 'ADMIN')")
    public ResponseEntity<PaymentDto.PaymentResponse> processCardAuth(
            @Valid @RequestBody PaymentDto.CardAuthRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(paymentService.processCardAuthorisation(request));
    }

    // ── GET /v1/payments (search) ──────────────────────────────────────────────

    @Operation(summary = "Search and filter payments")
    @GetMapping
    @PreAuthorize("hasAnyRole('PAYMENT_VIEWER', 'ADMIN')")
    public ResponseEntity<Page<PaymentDto.PaymentResponse>> searchPayments(
            @ParameterObject PaymentDto.SearchFilter filter,
            @PageableDefault(size = 25, sort = "createdAt") @ParameterObject Pageable pageable) {
        return ResponseEntity.ok(paymentService.searchPayments(filter, pageable));
    }

    // ── PATCH /v1/payments/{id}/status ────────────────────────────────────────

    @Operation(summary = "Update payment status (internal/settlement engine)")
    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PaymentDto.PaymentResponse> updateStatus(
            @PathVariable UUID id,
            @RequestParam PaymentStatus status,
            @RequestParam(required = false) String reasonCode) {
        return ResponseEntity.ok(paymentService.updatePaymentStatus(id, status, reasonCode));
    }

    // ── DELETE /v1/payments/{id} ───────────────────────────────────────────────

    @Operation(summary = "Cancel a payment (camt.056 Payment Cancellation)")
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('PAYMENT_INITIATOR', 'ADMIN')")
    public ResponseEntity<PaymentDto.PaymentResponse> cancelPayment(
            @PathVariable UUID id,
            @Parameter(description = "ISO 20022 cancellation reason code", example = "DUPL")
            @RequestParam(required = false) String reasonCode) {
        return ResponseEntity.ok(paymentService.cancelPayment(id, reasonCode));
    }
}
