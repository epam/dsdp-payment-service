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

package com.epam.digital.data.platform.payment.controller.advice;

import com.epam.digital.data.platform.payment.exception.PaymentConflictException;
import com.epam.digital.data.platform.payment.exception.PaymentExpiredException;
import com.epam.digital.data.platform.payment.exception.PaymentNotFoundException;
import com.epam.digital.data.platform.payment.exception.PaymentProviderException;
import com.epam.digital.data.platform.payment.exception.ReceiptNotFoundException;
import com.epam.digital.data.platform.payment.exception.SavingCardNotSupportedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.BindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.net.URI;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

  @InjectMocks
  private GlobalExceptionHandler handler;

  @Test
  void handlePaymentConflictException_shouldReturn409_whenConflictOccurs() {
    var exception = new PaymentConflictException("duplicate payment");

    ProblemDetail result = handler.handlePaymentConflictException(exception);

    assertThat(result.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
    assertThat(result.getType()).isEqualTo(URI.create("urn:myapp:error:payment-conflict"));
    assertThat(result.getTitle()).isEqualTo("Payment conflict");
    assertThat(result.getDetail()).isEqualTo("duplicate payment");
    assertThat(result.getProperties()).containsEntry("errorCode", "PAYMENT_CONFLICT");
  }

  @Test
  void handleIllegalArgumentException_shouldReturn400_whenIllegalArgument() {
    var exception = new IllegalArgumentException("invalid value");

    ProblemDetail result = handler.handleIllegalArgumentException(exception);

    assertThat(result.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    assertThat(result.getType()).isEqualTo(URI.create("urn:myapp:error:bad-request"));
    assertThat(result.getTitle()).isEqualTo("Bad Request");
    assertThat(result.getDetail()).isEqualTo("invalid value");
    assertThat(result.getProperties()).containsEntry("errorCode", "BAD_REQUEST");
  }

  @Test
  void handleMethodArgumentNotValidException_shouldReturn400WithViolations_whenValidationFails() {
    var bindingResult = mock(BindingResult.class);
    var fieldError = new FieldError("dto", "amount", "must be positive");
    when(bindingResult.getFieldErrors()).thenReturn(List.of(fieldError));
    var exception = mock(MethodArgumentNotValidException.class);
    when(exception.getBindingResult()).thenReturn(bindingResult);

    ProblemDetail result = handler.handleMethodArgumentNotValidException(exception);

    assertThat(result.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST.value());
    assertThat(result.getType()).isEqualTo(URI.create("urn:myapp:error:validation-failed"));
    assertThat(result.getTitle()).isEqualTo("Validation failed");
    assertThat(result.getDetail()).isEqualTo("Request validation failed");
    assertThat(result.getProperties()).containsEntry("errorCode", "VALIDATION_FAILED");
    assertThat(result.getProperties()).containsKey("violations");
    @SuppressWarnings("unchecked")
    var violations = (java.util.Map<String, String>) result.getProperties().get("violations");
    assertThat(violations).containsEntry("amount", "must be positive");
  }

  @Test
  void handleMethodArgumentNotValidException_shouldKeepFirstViolation_whenFieldHasDuplicateErrors() {
    var bindingResult = mock(BindingResult.class);
    var first = new FieldError("dto", "amount", "must be positive");
    var second = new FieldError("dto", "amount", "must not be null");
    when(bindingResult.getFieldErrors()).thenReturn(List.of(first, second));
    var exception = mock(MethodArgumentNotValidException.class);
    when(exception.getBindingResult()).thenReturn(bindingResult);

    ProblemDetail result = handler.handleMethodArgumentNotValidException(exception);

    @SuppressWarnings("unchecked")
    var violations = (java.util.Map<String, String>) result.getProperties().get("violations");
    assertThat(violations).hasSize(1).containsEntry("amount", "must be positive");
  }

  @Test
  void handlePaymentExpiredException_shouldReturn410_whenPaymentExpired() {
    var exception = new PaymentExpiredException("payment link expired");

    ProblemDetail result = handler.handlePaymentExpiredException(exception);

    assertThat(result.getStatus()).isEqualTo(HttpStatus.GONE.value());
    assertThat(result.getType()).isEqualTo(URI.create("urn:myapp:error:payment-expired"));
    assertThat(result.getTitle()).isEqualTo("Payment expired");
    assertThat(result.getDetail()).isEqualTo("payment link expired");
    assertThat(result.getProperties()).containsEntry("errorCode", "PAYMENT_EXPIRED");
  }

  @Test
  void handlePaymentNotFoundException_shouldReturn404_whenPaymentNotFound() {
    var exception = new PaymentNotFoundException("paymentId", "not found");

    ProblemDetail result = handler.handlePaymentNotFoundException(exception);

    assertThat(result.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
    assertThat(result.getType()).isEqualTo(URI.create("urn:myapp:error:payment-not-found"));
    assertThat(result.getTitle()).isEqualTo("Payment not found");
    assertThat(result.getDetail()).isEqualTo("not found");
    assertThat(result.getProperties()).containsEntry("errorCode", "PAYMENT_NOT_FOUND");
  }

  @Test
  void handleReceiptNotFoundException_shouldReturn404_whenReceiptNotFound() {
    var exception = new ReceiptNotFoundException("paymentId", "receipt-xyz not found");

    ProblemDetail result = handler.handleReceiptNotFoundException(exception);

    assertThat(result.getStatus()).isEqualTo(HttpStatus.NOT_FOUND.value());
    assertThat(result.getType()).isEqualTo(URI.create("urn:myapp:error:receipt-not-found"));
    assertThat(result.getTitle()).isEqualTo("Receipt not found");
    assertThat(result.getDetail()).isEqualTo("receipt-xyz not found");
    assertThat(result.getProperties()).containsEntry("errorCode", "RECEIPT_NOT_FOUND");
  }

  @Test
  void handlePaymentProviderException_shouldReturnDynamicStatus_whenProviderFails() {
    var exception = new PaymentProviderException(502, "PROVIDER_UNAVAILABLE", "upstream error");

    ProblemDetail result = handler.handlePaymentProviderException(exception);

    assertThat(result.getStatus()).isEqualTo(502);
    assertThat(result.getType()).isEqualTo(URI.create("urn:myapp:error:payment-provider-exception"));
    assertThat(result.getTitle()).isEqualTo("Payment provider exception");
    assertThat(result.getDetail()).isEqualTo("upstream error");
    assertThat(result.getProperties()).containsEntry("errorCode", "PROVIDER_UNAVAILABLE");
  }

  @Test
  void handlePaymentProviderException_shouldReturn422_whenProviderReturnsUnprocessable() {
    var exception = new PaymentProviderException(422, "INVALID_CARD", "card number invalid");

    ProblemDetail result = handler.handlePaymentProviderException(exception);

    assertThat(result.getStatus()).isEqualTo(422);
    assertThat(result.getProperties()).containsEntry("errorCode", "INVALID_CARD");
    assertThat(result.getDetail()).isEqualTo("card number invalid");
  }

  @Test
  void handleSavingCardNotSupportedException_shouldReturn501_whenCardSavingNotSupported() {
    var exception = new SavingCardNotSupportedException("provider does not support saving cards");

    ProblemDetail result = handler.handleSavingCardNotSupportedException(exception);

    assertThat(result.getStatus()).isEqualTo(HttpStatus.NOT_IMPLEMENTED.value());
    assertThat(result.getType()).isEqualTo(URI.create("urn:myapp:error:saving-card-not-supported"));
    assertThat(result.getTitle()).isEqualTo("Saving card is not supported");
    assertThat(result.getDetail()).isEqualTo("provider does not support saving cards");
    assertThat(result.getProperties()).containsEntry("errorCode", "SAVING_CARD_NOT_SUPPORTED");
  }
}
