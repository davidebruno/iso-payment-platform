package com.payments.iso.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.payments.iso.model.dto.PaymentDto;
import com.payments.iso.model.enums.PaymentStatus;
import com.payments.iso.model.enums.PaymentType;
import com.payments.iso.service.PaymentService;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * {@link WebMvcTest} slice test for {@link PaymentController}.
 *
 * <p>Service layer is mocked; only the web layer (filters, serialisation,
 * validation, and exception handling) is tested.
 */
@WebMvcTest(PaymentController.class)
@DisplayName("PaymentController Integration Tests")
class PaymentControllerTest {

    @Autowired private MockMvc       mockMvc;
    @Autowired private ObjectMapper  objectMapper;
    @MockBean  private PaymentService paymentService;

    private static final UUID   PAYMENT_ID = UUID.randomUUID();
    private static final String E2E_ID     = "E2E-CTRL-001";

    private PaymentDto.PaymentResponse mockResponse;
    private PaymentDto.CreditTransferRequest validRequest;

    @BeforeEach
    void setUp() {
        mockResponse = PaymentDto.PaymentResponse.builder()
                .id(PAYMENT_ID)
                .messageId("MSG-CTRL-001")
                .endToEndId(E2E_ID)
                .status(PaymentStatus.ACCEPTED_TECHNICAL_VALIDATION)
                .instructedAmount(new BigDecimal("500.00"))
                .currency("EUR")
                .creationDateTime(Instant.now())
                .build();

        validRequest = PaymentDto.CreditTransferRequest.builder()
                .messageId("MSG-CTRL-001")
                .endToEndId(E2E_ID)
                .paymentType(PaymentType.SCT)
                .amount(new BigDecimal("500.00"))
                .currency("EUR")
                .debtor(new PaymentDto.PartyDto("Alice", "DE89370400440532013000", "DEUTDEDB", "Deutsche Bank"))
                .creditor(new PaymentDto.PartyDto("Bob", "GB29NWBK60161331926819", "NWBKGB2L", "NatWest"))
                .remittanceInfo("Test payment")
                .build();
    }

    // ── POST /v1/payments/credit-transfers ────────────────────────────────────

    @Test
    @WithMockUser(roles = "PAYMENT_INITIATOR")
    @DisplayName("POST /credit-transfers – 201 Created on valid request")
    void shouldReturn201OnValidCreditTransfer() throws Exception {
        when(paymentService.initiatePayment(any())).thenReturn(mockResponse);

        mockMvc.perform(post("/v1/payments/credit-transfers")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.endToEndId").value(E2E_ID))
                .andExpect(jsonPath("$.status").value("ACCEPTED_TECHNICAL_VALIDATION"))
                .andExpect(jsonPath("$.currency").value("EUR"));
    }

    @Test
    @WithMockUser(roles = "PAYMENT_INITIATOR")
    @DisplayName("POST /credit-transfers – 400 Bad Request on missing required fields")
    void shouldReturn400OnMissingFields() throws Exception {
        PaymentDto.CreditTransferRequest invalidRequest = PaymentDto.CreditTransferRequest.builder()
                .endToEndId(E2E_ID)
                // Missing: messageId, paymentType, amount, currency, debtor, creditor
                .build();

        mockMvc.perform(post("/v1/payments/credit-transfers")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.title").value("Request Validation Failed"));
    }

    @Test
    @DisplayName("POST /credit-transfers – 401 Unauthorized without authentication")
    void shouldReturn401WithoutAuth() throws Exception {
        mockMvc.perform(post("/v1/payments/credit-transfers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "READ_ONLY")    // wrong role
    @DisplayName("POST /credit-transfers – 403 Forbidden for wrong role")
    void shouldReturn403ForWrongRole() throws Exception {
        mockMvc.perform(post("/v1/payments/credit-transfers")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validRequest)))
                .andExpect(status().isForbidden());
    }

    // ── GET /v1/payments/{id} ─────────────────────────────────────────────────

    @Test
    @WithMockUser(roles = "PAYMENT_VIEWER")
    @DisplayName("GET /payments/{id} – 200 OK for existing payment")
    void shouldReturn200ForExistingPayment() throws Exception {
        when(paymentService.getPayment(PAYMENT_ID)).thenReturn(mockResponse);

        mockMvc.perform(get("/v1/payments/{id}", PAYMENT_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(PAYMENT_ID.toString()))
                .andExpect(jsonPath("$.endToEndId").value(E2E_ID));
    }

    // ── DELETE /v1/payments/{id} ──────────────────────────────────────────────

    @Test
    @WithMockUser(roles = "PAYMENT_INITIATOR")
    @DisplayName("DELETE /payments/{id} – 200 OK cancels payment")
    void shouldReturn200OnCancelPayment() throws Exception {
        mockResponse = PaymentDto.PaymentResponse.builder()
                .id(PAYMENT_ID)
                .status(PaymentStatus.CANCELLED)
                .build();
        when(paymentService.cancelPayment(PAYMENT_ID, "DUPL")).thenReturn(mockResponse);

        mockMvc.perform(delete("/v1/payments/{id}", PAYMENT_ID)
                        .with(csrf())
                        .param("reasonCode", "DUPL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }
}
