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


import com.epam.digital.data.platform.payment.model.ConfirmAmountRequest;
import com.epam.digital.data.platform.payment.model.ConfirmAmountResponse;
import com.epam.digital.data.platform.payment.model.InitiatePaymentRequest;
import com.epam.digital.data.platform.payment.model.InitiatePaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentSummaryRequest;
import com.epam.digital.data.platform.payment.model.PaymentSummaryResponse;
import com.epam.digital.data.platform.payment.model.ReceiptResponse;
import com.epam.digital.data.platform.payment.service.PaymentService;
import com.epam.digital.data.platform.payment.service.ReceiptService;
import com.epam.digital.data.platform.payment.util.SecurityContextUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@Validated
public class PaymentServiceController {

  private final PaymentService paymentService;
  private final ReceiptService receiptService;

  @PostMapping("/summary")
  @Operation(
      summary = "Create payment summary",
      description = """
          Initiates a new payment and returns a summary.
          
          The `additionalInputRequired` flag in the response determines the next step:
          - `true` — submit additional input via `POST /api/payments/{id}/confirm-input`
          - `false` — confirm the amount via `POST /api/payments/{id}/confirm-amount`
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(responseCode = "200", description = "Payment summary created successfully",
      content = @Content(mediaType = "application/json",
          schema = @Schema(implementation = PaymentSummaryResponse.class)))
  @ApiResponse(responseCode = "400", description = "Request validation failed — one or more required fields are blank",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "401", description = "Unauthorized — missing or invalid access token",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "409", description =
      "A payment with the same idempotency key already exists but belongs to a different service or provider",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<PaymentSummaryResponse> create(
      @RequestBody @Valid PaymentSummaryRequest request) {
    return ResponseEntity.ok()
        .body(paymentService.create(SecurityContextUtils.getCurrentUserId(), request));
  }

  @PostMapping("/{paymentId}/confirm-input")
  @Operation(
      summary = "Submit additional input for a payment",
      description = """
          Submits provider-specific additional input required to proceed with the payment.
          
          The structure of the request body is described by the `additionalInputSchema` field
          returned from `POST /api/payments/summary`.
          
          Returns an updated payment summary — check `additionalInputRequired` again to determine the next step:
          - `true` — submit another round of input
          - `false` — proceed to `POST /api/payments/{id}/confirm-amount`
          """,
      security = @SecurityRequirement(name = "X-Access-Token"),
      requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
          required = true,
          description = "Provider-specific input. The exact fields depend on the `additionalInputSchema` " +
              "from the payment summary response.",
          content = @Content(
              mediaType = "application/json",
              schema = @Schema(type = "object"),
              examples = @ExampleObject(
                  value = "// Schema is fully defined by payment provider"
              )
          )
      )
  )
  @ApiResponse(responseCode = "200", description = "Input accepted — returns updated payment summary",
      content = @Content(mediaType = "application/json",
          schema = @Schema(implementation = PaymentSummaryResponse.class)))
  @ApiResponse(responseCode = "4XX/5XX", description = "Error — see `errorCode` in the response body for details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<PaymentSummaryResponse> confirmInput(
      @PathVariable String paymentId,
      @RequestBody JsonNode request) {
    return ResponseEntity.ok()
        .body(paymentService.confirmInput(paymentId, request));
  }

  @PostMapping("/{paymentId}/confirm-amount")
  @Operation(
      summary = "Confirm the payment amount",
      description = """
          Confirms the amount to be charged and transitions the payment to `READY` state.
          Call this endpoint when `additionalInputRequired` is `false` in the payment summary response.
          
          If `amount` is omitted, the provider-supplied amount is used as-is.
          
          If `amount` is provided, it must satisfy all constraints from the payment summary:
          - currency must not change
          - if `partialPaymentAllowed` is `false` — the amount must match exactly
          - if `partialPaymentAllowed` is `true` — the amount must be within `[minAmount, maxAmount]`
          
          On success, the final amount including the provider fee is returned.
          Proceed to `POST /api/payments/{id}/initiate` to initiate the payment.
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(responseCode = "200", description = "Amount confirmed — returns the final amount including fee",
      content = @Content(mediaType = "application/json",
          schema = @Schema(implementation = ConfirmAmountResponse.class)))
  @ApiResponse(responseCode = "4XX/5XX", description = "Error — see `errorCode` in the response body for details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<ConfirmAmountResponse> confirmAmount(
      @PathVariable String paymentId,
      @RequestBody ConfirmAmountRequest request) {
    return ResponseEntity.ok()
        .body(paymentService.confirmAmount(paymentId, request));
  }

  @PostMapping("/{paymentId}/initiate")
  @Operation(
      summary = "Initiate the payment flow",
      description = """
          Initiates the payment flow on the provider side and returns a URL to the provider payment page.
          
          Call this endpoint after confirming the amount via `POST /api/payments/{id}/confirm-amount`.
          
          On success, redirect the user to the returned `url` to complete the payment.
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(responseCode = "200", description = "Payment flow initiated — returns the provider payment page URL",
      content = @Content(mediaType = "application/json",
          schema = @Schema(implementation = InitiatePaymentResponse.class)))
  @ApiResponse(responseCode = "4XX/5XX", description = "Error — see `errorCode` in the response body for details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<InitiatePaymentResponse> initiatePayment(
      @PathVariable String paymentId,
      @RequestBody @Valid InitiatePaymentRequest request
  ) {
    return ResponseEntity.ok()
        .body(paymentService.initiatePayment(paymentId, request));
  }

  @PostMapping("/{paymentId}/cancel")
  @Operation(
      summary = "Cancel a payment",
      description = """
          Cancels an in-progress payment that has not yet been submitted to the provider.
          
          Only payments in the following states can be cancelled:
          - `AWAITING_INPUT` — waiting for additional provider-specific input
          - `AWAITING_AMOUNT` — waiting for amount confirmation
          - `READY` — amount confirmed, not yet initiated
          - `INITIATING` — initiation in progress, not yet submitted to provider
          - `PENDING` — submitted to provider, awaiting confirmation
          
          Attempting to cancel a payment in any other state (e.g. `SUCCEEDED`, `FAILED`)
          will result in a `409 Conflict` response.
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(responseCode = "204", description = "Payment cancelled successfully")
  @ApiResponse(responseCode = "404", description = "Payment not found",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "409", description = "Payment cannot be cancelled in its current state",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "4XX/5XX", description = "Error — see `errorCode` in the response body for details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<Void> cancel(@PathVariable String paymentId) {
    paymentService.cancel(paymentId);
    return ResponseEntity.noContent().build();
  }

  @GetMapping("/{paymentId}")
  @Operation(
      summary = "Get payment details",
      description = """
          Returns the current state and details of a payment transaction.
          
          The `status` field reflects the current position in the payment lifecycle:
          `PREPARING` → `AWAITING_INPUT` / `AWAITING_AMOUNT` → `READY` → `INITIATING` → `PENDING` → `SUCCEEDED`
           / `FAILED` / `REVERSED`
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(responseCode = "200", description = "Payment found — returns current payment details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = PaymentResponse.class)))
  @ApiResponse(responseCode = "404", description = "Payment not found",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "4XX/5XX", description = "Error — see `errorCode` in the response body for details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<PaymentResponse> getPayment(
      @PathVariable String paymentId
  ) {
    return ResponseEntity.ok()
        .body(paymentService.getPayment(paymentId));
  }

  @GetMapping("/{paymentId}/receipt")
  @Operation(
      summary = "Get receipt details",
      description = """
          Returns the receipt details for a completed payment transaction.
          
          The response includes payment summary, receipt URL (if provided by the payment provider),
          rendered HTML content (if available), and payment amount details.
          
          Call this endpoint after the payment status has transitioned to `SUCCEEDED`.
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(responseCode = "200", description = "Receipt found — returns receipt details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ReceiptResponse.class)))
  @ApiResponse(responseCode = "404", description = "Receipt not found",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "4XX/5XX", description = "Error — see `errorCode` in the response body for details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<ReceiptResponse> getReceipt(@PathVariable String paymentId) {
    return ResponseEntity.ok()
        .body(receiptService.findReceipt(SecurityContextUtils.getCurrentUserId(), paymentId));
  }

  @GetMapping(value = "/{paymentId}/receipt/html", produces = MediaType.TEXT_HTML_VALUE)
  @Operation(
      summary = "Get receipt HTML content",
      description = """
          Returns the rendered HTML content of the receipt for a completed payment transaction.
          
          This endpoint returns the receipt as HTML with `Content-Type: text/html`, suitable for
          direct display in a browser or embedding in an iframe.
          
          If the payment provider does not provide rendered HTML content, this endpoint will return 404.
          
          Call this endpoint after the payment status has transitioned to `SUCCEEDED`.
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(responseCode = "200", description = "Receipt HTML found — returns rendered HTML content",
      content = @Content(mediaType = "text/html",
          schema = @Schema(type = "string"),
          examples = @ExampleObject(value = "<html><body><h1>Payment Receipt</h1>...</body></html>")))
  @ApiResponse(responseCode = "404", description = "Receipt not found or HTML content not available",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "401", description = "Unauthorized — missing or invalid access token",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "4XX/5XX", description = "Error — see `errorCode` in the response body for details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public ResponseEntity<String> getReceiptHtml(@PathVariable String paymentId) {
    return ResponseEntity.ok()
        .contentType(MediaType.TEXT_HTML)
        .body(receiptService.findReceiptHtml(SecurityContextUtils.getCurrentUserId(), paymentId));
  }
}
