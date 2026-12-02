/*
 * Copyright 2026 EPAM Systems.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *    https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.epam.digital.data.platform.payment.controller;

import com.epam.digital.data.platform.payment.controller.advice.GlobalExceptionHandler;
import com.epam.digital.data.platform.payment.exception.PaymentConflictException;
import com.epam.digital.data.platform.payment.exception.PaymentNotFoundException;
import com.epam.digital.data.platform.payment.exception.ReceiptNotFoundException;
import com.epam.digital.data.platform.payment.model.ConfirmAmountResponse;
import com.epam.digital.data.platform.payment.model.InitiatePaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.PaymentSummaryResponse;
import com.epam.digital.data.platform.payment.model.ReceiptResponse;
import com.epam.digital.data.platform.payment.service.PaymentProviderAdapter;
import com.epam.digital.data.platform.payment.service.PaymentService;
import com.epam.digital.data.platform.payment.service.ReceiptService;
import com.epam.digital.data.platform.payment.validation.ValidProviderValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.core.userdetails.User;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
    controllers = PaymentServiceController.class,
    excludeAutoConfiguration = SecurityAutoConfiguration.class
)
@Import({GlobalExceptionHandler.class, ValidProviderValidator.class})
class PaymentServiceControllerTest {

  private static final String USER_ID = "svc-1";
  private static final String PAYMENT_ID = "pay-abc123";
  private static final String PROVIDER = "liqpay";

  private static final String VALID_SUMMARY_REQUEST = """
      {
        "provider": "%s",
        "serviceId": "svc-1",
        "idempotencyKey": "key-001"
      }
      """.formatted(PROVIDER);

  @Autowired
  private MockMvc mockMvc;

  @MockitoBean
  private PaymentService paymentService;

  @MockitoBean
  private ReceiptService receiptService;

  /**
   * Required by {@link ValidProviderValidator} injected via {@code @Import}.
   */
  @MockitoBean(name = "paymentProviderAdapters")
  private Map<String, PaymentProviderAdapter> paymentProviderAdapters;

  @BeforeEach
  void setUp() {
    when(paymentProviderAdapters.containsKey(PROVIDER)).thenReturn(true);
  }

  // ── POST /api/payments/summary ───────────────────────────────────────────────

  @Test
  void create_shouldReturn200WithSummary_whenRequestIsValid() throws Exception {
    var securityContext = new SecurityContextImpl();
    User principal = new User("userId", "", List.of());
    var authentication = new UsernamePasswordAuthenticationToken(principal, "token");
    securityContext.setAuthentication(authentication);
    SecurityContextHolder.setContext(securityContext);

    var response = new PaymentSummaryResponse();
    response.setPaymentId(PAYMENT_ID);
    response.setAdditionalInputRequired(false);
    when(paymentService.create(anyString(), any())).thenReturn(response);

    mockMvc.perform(post("/api/payments/summary")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_SUMMARY_REQUEST))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paymentId").value(PAYMENT_ID))
        .andExpect(jsonPath("$.additionalInputRequired").value(false));

    verify(paymentService).create(anyString(), any());
  }

  @Test
  void create_shouldReturn400_whenRequiredFieldsAreMissing() throws Exception {
    mockMvc.perform(post("/api/payments/summary")
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:validation-failed"))
        .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
  }

  @Test
  void create_shouldReturn400_whenProviderIsUnknown() throws Exception {
    when(paymentProviderAdapters.containsKey("unknown")).thenReturn(false);

    mockMvc.perform(post("/api/payments/summary")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"provider":"unknown","serviceId":"svc","idempotencyKey":"k1"}
                """))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
  }

  @Test
  void create_shouldReturn409_whenPaymentConflict() throws Exception {
    var securityContext = new SecurityContextImpl();
    User principal = new User("userId", "", List.of());
    var authentication = new UsernamePasswordAuthenticationToken(principal, "token");
    securityContext.setAuthentication(authentication);
    SecurityContextHolder.setContext(securityContext);

    doThrow(new PaymentConflictException("serviceId and provider do not match"))
        .when(paymentService).create(anyString(), any());

    mockMvc.perform(post("/api/payments/summary")
            .contentType(MediaType.APPLICATION_JSON)
            .content(VALID_SUMMARY_REQUEST))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:payment-conflict"))
        .andExpect(jsonPath("$.errorCode").value("PAYMENT_CONFLICT"));
  }

  // ── POST /api/payments/{id}/confirm-input ────────────────────────────────────

  @Test
  void confirmInput_shouldReturn200WithSummary_whenInputIsAccepted() throws Exception {
    var response = new PaymentSummaryResponse();
    response.setPaymentId(PAYMENT_ID);
    response.setAdditionalInputRequired(false);
    when(paymentService.confirmInput(eq(PAYMENT_ID), any())).thenReturn(response);

    mockMvc.perform(post("/api/payments/{id}/confirm-input", PAYMENT_ID)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"confirmation\":true}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paymentId").value(PAYMENT_ID))
        .andExpect(jsonPath("$.additionalInputRequired").value(false));

    verify(paymentService).confirmInput(eq(PAYMENT_ID), any());
  }

  @Test
  void confirmInput_shouldReturn404_whenPaymentNotFound() throws Exception {
    doThrow(new PaymentNotFoundException(PAYMENT_ID, "Payment not found:"))
        .when(paymentService).confirmInput(eq(PAYMENT_ID), any());

    mockMvc.perform(post("/api/payments/{id}/confirm-input", PAYMENT_ID)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"confirmation\":true}"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:payment-not-found"))
        .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_FOUND"));
  }

  // ── POST /api/payments/{id}/confirm-amount ───────────────────────────────────

  @Test
  void confirmAmount_shouldReturn200WithAmountResponse_whenAmountIsConfirmed() throws Exception {
    var response = new ConfirmAmountResponse();
    response.setPaymentId(PAYMENT_ID);
    when(paymentService.confirmAmount(eq(PAYMENT_ID), any())).thenReturn(response);

    mockMvc.perform(post("/api/payments/{id}/confirm-amount", PAYMENT_ID)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paymentId").value(PAYMENT_ID));

    verify(paymentService).confirmAmount(eq(PAYMENT_ID), any());
  }

  @Test
  void confirmAmount_shouldReturn400_whenAmountIsInvalid() throws Exception {
    doThrow(new IllegalArgumentException("Currency must not be changed"))
        .when(paymentService).confirmAmount(eq(PAYMENT_ID), any());

    mockMvc.perform(post("/api/payments/{id}/confirm-amount", PAYMENT_ID)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"amount\":{\"currency\":\"EUR\",\"amountMinor\":1000}}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.detail").value("Currency must not be changed"))
        .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
  }

  @Test
  void confirmAmount_shouldReturn409_whenPaymentNotInExpectedStatus() throws Exception {
    doThrow(new PaymentConflictException("Payment is not in AWAITING_AMOUNT status"))
        .when(paymentService).confirmAmount(eq(PAYMENT_ID), any());

    mockMvc.perform(post("/api/payments/{id}/confirm-amount", PAYMENT_ID)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.errorCode").value("PAYMENT_CONFLICT"));
  }

  // ── POST /api/payments/{id}/initiate ─────────────────────────────────────────

  @Test
  void initiatePayment_shouldReturn200WithUrl_whenPaymentIsInitiated() throws Exception {
    var response = new InitiatePaymentResponse();
    response.setUrl("https://provider.example.com/pay/session/abc");
    when(paymentService.initiatePayment(eq(PAYMENT_ID), any())).thenReturn(response);

    mockMvc.perform(post("/api/payments/{id}/initiate", PAYMENT_ID)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{\"redirectUrl\":\"https://example.com/callback\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.url").value("https://provider.example.com/pay/session/abc"));

    verify(paymentService).initiatePayment(eq(PAYMENT_ID), any());
  }

  @Test
  void initiatePayment_shouldReturn400_whenRedirectUrlIsMissing() throws Exception {
    mockMvc.perform(post("/api/payments/{id}/initiate", PAYMENT_ID)
            .contentType(MediaType.APPLICATION_JSON)
            .content("{}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.errorCode").value("VALIDATION_FAILED"));
  }

  // ── POST /api/payments/{id}/cancel ───────────────────────────────────────────

  @Test
  void cancel_shouldReturn204_whenPaymentIsCancelled() throws Exception {
    mockMvc.perform(post("/api/payments/{id}/cancel", PAYMENT_ID))
        .andExpect(status().isNoContent());

    verify(paymentService).cancel(PAYMENT_ID);
  }

  @Test
  void cancel_shouldReturn404_whenPaymentNotFound() throws Exception {
    doThrow(new PaymentNotFoundException(PAYMENT_ID, "Payment not found:"))
        .when(paymentService).cancel(PAYMENT_ID);

    mockMvc.perform(post("/api/payments/{id}/cancel", PAYMENT_ID))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:payment-not-found"))
        .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_FOUND"));
  }

  @Test
  void cancel_shouldReturn409_whenPaymentCannotBeCancelled() throws Exception {
    doThrow(new PaymentConflictException(PaymentStatus.CANCELLED))
        .when(paymentService).cancel(PAYMENT_ID);

    mockMvc.perform(post("/api/payments/{id}/cancel", PAYMENT_ID))
        .andExpect(status().isConflict())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:payment-conflict"))
        .andExpect(jsonPath("$.errorCode").value("PAYMENT_CONFLICT"));
  }

  // ── GET /api/payments/{id} ───────────────────────────────────────────────────

  @Test
  void getPayment_shouldReturn200WithPaymentDetails_whenPaymentExists() throws Exception {
    var response = new PaymentResponse();
    response.setPaymentId(PAYMENT_ID);
    response.setProvider(PROVIDER);
    response.setStatus(PaymentStatus.SUCCEEDED);
    when(paymentService.getPayment(PAYMENT_ID)).thenReturn(response);

    mockMvc.perform(get("/api/payments/{id}", PAYMENT_ID))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paymentId").value(PAYMENT_ID))
        .andExpect(jsonPath("$.provider").value(PROVIDER))
        .andExpect(jsonPath("$.status").value("SUCCEEDED"));

    verify(paymentService).getPayment(PAYMENT_ID);
  }

  @Test
  void getPayment_shouldReturn404_whenPaymentNotFound() throws Exception {
    doThrow(new PaymentNotFoundException(PAYMENT_ID, "Payment not found:"))
        .when(paymentService).getPayment(PAYMENT_ID);

    mockMvc.perform(get("/api/payments/{id}", PAYMENT_ID))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:payment-not-found"))
        .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_FOUND"));
  }

  // ── GET /api/payments/{id}/receipt ───────────────────────────────────────────

  @Test
  void getReceipt_shouldReturn200WithReceiptDetails_whenReceiptExists() throws Exception {
    var securityContext = new SecurityContextImpl();
    User principal = new User(USER_ID, "", List.of());
    var authentication = new UsernamePasswordAuthenticationToken(principal, "token");
    securityContext.setAuthentication(authentication);
    SecurityContextHolder.setContext(securityContext);

    var response = new ReceiptResponse();
    response.setPaymentId(PAYMENT_ID);
    response.setProvider(PROVIDER);
    response.setReceiptUrl("https://provider.example.com/receipts/r-001");
    when(receiptService.findReceipt(USER_ID, PAYMENT_ID)).thenReturn(response);

    mockMvc.perform(get("/api/payments/{id}/receipt", PAYMENT_ID))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.paymentId").value(PAYMENT_ID))
        .andExpect(jsonPath("$.provider").value(PROVIDER))
        .andExpect(jsonPath("$.receiptUrl").value("https://provider.example.com/receipts/r-001"));

    verify(receiptService).findReceipt(USER_ID, PAYMENT_ID);
  }

  @Test
  void getReceipt_shouldReturn404_whenReceiptNotFound() throws Exception {
    var securityContext = new SecurityContextImpl();
    User principal = new User(USER_ID, "", List.of());
    var authentication = new UsernamePasswordAuthenticationToken(principal, "token");
    securityContext.setAuthentication(authentication);
    SecurityContextHolder.setContext(securityContext);

    doThrow(new ReceiptNotFoundException(PAYMENT_ID, "receipt for " + PAYMENT_ID + " not found"))
        .when(receiptService).findReceipt(USER_ID, PAYMENT_ID);

    mockMvc.perform(get("/api/payments/{id}/receipt", PAYMENT_ID))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:receipt-not-found"))
        .andExpect(jsonPath("$.errorCode").value("RECEIPT_NOT_FOUND"));
  }

  // ── GET /api/payments/{id}/receipt/html ──────────────────────────────────────

  @Test
  void getReceiptHtml_shouldReturn200WithHtmlContent_whenHtmlExists() throws Exception {
    var securityContext = new SecurityContextImpl();
    User principal = new User(USER_ID, "", List.of());
    var authentication = new UsernamePasswordAuthenticationToken(principal, "token");
    securityContext.setAuthentication(authentication);
    SecurityContextHolder.setContext(securityContext);

    String htmlContent = "<html><body><h1>Payment Receipt</h1><p>Amount: $42.00</p></body></html>";
    when(receiptService.findReceiptHtml(USER_ID, PAYMENT_ID)).thenReturn(htmlContent);

    mockMvc.perform(get("/api/payments/{id}/receipt/html", PAYMENT_ID))
        .andExpect(status().isOk())
        .andExpect(content().contentType(MediaType.TEXT_HTML))
        .andExpect(content().string(htmlContent));

    verify(receiptService).findReceiptHtml(USER_ID, PAYMENT_ID);
  }

  @Test
  void getReceiptHtml_shouldReturn404_whenHtmlContentNotAvailable() throws Exception {
    var securityContext = new SecurityContextImpl();
    User principal = new User(USER_ID, "", List.of());
    var authentication = new UsernamePasswordAuthenticationToken(principal, "token");
    securityContext.setAuthentication(authentication);
    SecurityContextHolder.setContext(securityContext);

    doThrow(new ReceiptNotFoundException(PAYMENT_ID, "Receipt HTML content not available for paymentId: " + PAYMENT_ID))
        .when(receiptService).findReceiptHtml(USER_ID, PAYMENT_ID);

    mockMvc.perform(get("/api/payments/{id}/receipt/html", PAYMENT_ID))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:receipt-not-found"))
        .andExpect(jsonPath("$.errorCode").value("RECEIPT_NOT_FOUND"));
  }

  @Test
  void getReceiptHtml_shouldReturn404_whenReceiptNotFound() throws Exception {
    var securityContext = new SecurityContextImpl();
    User principal = new User(USER_ID, "", List.of());
    var authentication = new UsernamePasswordAuthenticationToken(principal, "token");
    securityContext.setAuthentication(authentication);
    SecurityContextHolder.setContext(securityContext);

    doThrow(new ReceiptNotFoundException(PAYMENT_ID, "Receipt not found for paymentId: " + PAYMENT_ID))
        .when(receiptService).findReceiptHtml(USER_ID, PAYMENT_ID);

    mockMvc.perform(get("/api/payments/{id}/receipt/html", PAYMENT_ID))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:receipt-not-found"))
        .andExpect(jsonPath("$.errorCode").value("RECEIPT_NOT_FOUND"));
  }
}