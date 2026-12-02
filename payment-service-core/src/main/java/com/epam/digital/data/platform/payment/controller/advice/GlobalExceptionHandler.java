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
import com.epam.digital.data.platform.payment.exception.UnprocessableAmountException;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;

import java.net.URI;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {

  private static final String ERROR_CODE_PROPERTY = "errorCode";
  private static final String ERROR_MESSAGE_KEY_PROPERTY = "messageKey";
  private static final String ERROR_MESSAGE_PARAMETERS_PROPERTY = "messageParameters";

  @ExceptionHandler(PaymentConflictException.class)
  public ProblemDetail handlePaymentConflictException(PaymentConflictException e) {
    log.warn("Payment conflict", e);
    var response = ProblemDetail.forStatus(HttpStatus.CONFLICT);
    response.setType(URI.create("urn:myapp:error:payment-conflict"));
    response.setTitle("Payment conflict");
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, "PAYMENT_CONFLICT");
    var targetStatus = e.getTargetStatus();
    if (targetStatus != null) {
      response.setProperty(ERROR_MESSAGE_KEY_PROPERTY, "payment.target-status-conflict");
      response.setProperty(ERROR_MESSAGE_PARAMETERS_PROPERTY, Map.of("targetStatus", e.getTargetStatus().name()));
    } else {
      response.setProperty(ERROR_MESSAGE_KEY_PROPERTY, "payment.idempotency-conflict");
    }
    return response;
  }

  @ExceptionHandler(IllegalArgumentException.class)
  public ProblemDetail handleIllegalArgumentException(IllegalArgumentException e) {
    log.debug(HttpStatus.BAD_REQUEST.getReasonPhrase(), e);
    var response = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
    response.setType(URI.create("urn:myapp:error:bad-request"));
    response.setTitle(HttpStatus.BAD_REQUEST.getReasonPhrase());
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, "BAD_REQUEST");
    return response;
  }

  /**
   * Handles Bean Validation failures triggered by {@code @Valid} on controller parameters.
   * Collects all field-level constraint violations into a map of {@code field -> message}
   * and returns a 400 response with the details.
   *
   * @param e the exception containing all constraint violations.
   * @return a {@link ProblemDetail} with status 400 and a {@code violations} property.
   */
  @ExceptionHandler(MethodArgumentNotValidException.class)
  public ProblemDetail handleMethodArgumentNotValidException(MethodArgumentNotValidException e) {
    log.debug("Validation failed", e);
    Map<String, String> violations = e.getBindingResult().getFieldErrors().stream()
        .collect(Collectors.toMap(FieldError::getField, FieldError::getDefaultMessage, (a, b) -> a));
    var response = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
    response.setType(URI.create("urn:myapp:error:validation-failed"));
    response.setTitle("Validation failed");
    response.setDetail("Request validation failed");
    response.setProperty(ERROR_CODE_PROPERTY, "VALIDATION_FAILED");
    response.setProperty("violations", violations);
    return response;
  }

  /**
   * Handles constraint violations thrown by method-level validation ({@code @Validated} on a
   * controller with {@code @RequestParam} or {@code @PathVariable} annotated with constraint
   * annotations such as {@code @ValidProvider}).
   *
   * @param e the exception containing all constraint violations.
   * @return a {@link ProblemDetail} with status 400.
   */
  @ExceptionHandler(ConstraintViolationException.class)
  public ProblemDetail handleConstraintViolationException(ConstraintViolationException e) {
    log.debug("Constraint violation", e);
    var response = ProblemDetail.forStatus(HttpStatus.BAD_REQUEST);
    response.setType(URI.create("urn:myapp:error:bad-request"));
    response.setTitle(HttpStatus.BAD_REQUEST.getReasonPhrase());
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, "BAD_REQUEST");
    return response;
  }

  @ExceptionHandler(PaymentExpiredException.class)
  public ProblemDetail handlePaymentExpiredException(PaymentExpiredException e) {
    log.warn("Payment expired", e);
    var response = ProblemDetail.forStatus(HttpStatus.GONE);
    response.setType(URI.create("urn:myapp:error:payment-expired"));
    response.setTitle("Payment expired");
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, "PAYMENT_EXPIRED");
    response.setProperty(ERROR_MESSAGE_KEY_PROPERTY, "payment.expired");
    return response;
  }

  @ExceptionHandler(PaymentNotFoundException.class)
  public ProblemDetail handlePaymentNotFoundException(PaymentNotFoundException e) {
    log.warn("Payment not found", e);
    var response = ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
    response.setType(URI.create("urn:myapp:error:payment-not-found"));
    response.setTitle("Payment not found");
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, "PAYMENT_NOT_FOUND");
    response.setProperty(ERROR_MESSAGE_KEY_PROPERTY, "payment.payment-not-found");
    response.setProperty(ERROR_MESSAGE_PARAMETERS_PROPERTY, Map.of("paymentId", e.getPaymentId()));
    return response;
  }

  @ExceptionHandler(ReceiptNotFoundException.class)
  public ProblemDetail handleReceiptNotFoundException(ReceiptNotFoundException e) {
    log.warn("Receipt not found", e);
    var response = ProblemDetail.forStatus(HttpStatus.NOT_FOUND);
    response.setType(URI.create("urn:myapp:error:receipt-not-found"));
    response.setTitle("Receipt not found");
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, "RECEIPT_NOT_FOUND");
    response.setProperty(ERROR_MESSAGE_KEY_PROPERTY, "payment.receipt-not-found");
    response.setProperty(ERROR_MESSAGE_PARAMETERS_PROPERTY, Map.of("paymentId", e.getPaymentId()));
    return response;
  }

  @ExceptionHandler(PaymentProviderException.class)
  public ProblemDetail handlePaymentProviderException(PaymentProviderException e) {
    log.warn("Payment provider exception", e);
    var response = ProblemDetail.forStatus(e.getHttpStatusCode());
    response.setType(URI.create("urn:myapp:error:payment-provider-exception"));
    response.setTitle("Payment provider exception");
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, e.getErrorCode());
    return response;
  }

  @ExceptionHandler(SavingCardNotSupportedException.class)
  public ProblemDetail handleSavingCardNotSupportedException(SavingCardNotSupportedException e) {
    log.warn("Saving card is not supported", e);
    var response = ProblemDetail.forStatus(HttpStatus.NOT_IMPLEMENTED);
    response.setType(URI.create("urn:myapp:error:saving-card-not-supported"));
    response.setTitle("Saving card is not supported");
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, "SAVING_CARD_NOT_SUPPORTED");
    return response;
  }

  /**
   * Handles all {@link UnprocessableAmountException} subtypes (currency mismatch, partial payment,
   * minimal/maximal amount violations). The {@code messageKey} and {@code messageParameters} are
   * taken directly from the exception so the handler needs no subtype-specific logic.
   *
   * @param e the exception carrying the message key and optional interpolation parameters
   * @return a {@link ProblemDetail} with status 422 and localisation hints for the client
   */
  @ExceptionHandler(UnprocessableAmountException.class)
  public ProblemDetail handleUnprocessableAmountException(UnprocessableAmountException e) {
    log.warn("Unprocessable amount", e);
    var response = ProblemDetail.forStatus(HttpStatus.UNPROCESSABLE_CONTENT);
    response.setType(URI.create("urn:myapp:error:unprocessable-amount"));
    response.setTitle("Unprocessable amount");
    response.setDetail(e.getMessage());
    response.setProperty(ERROR_CODE_PROPERTY, "UNPROCESSABLE_AMOUNT");
    response.setProperty(ERROR_MESSAGE_KEY_PROPERTY, e.getMessageKey());
    var messageParameters = e.getMessageParameters();
    if (messageParameters != null) {
      response.setProperty(ERROR_MESSAGE_PARAMETERS_PROPERTY, messageParameters);
    }
    return response;
  }
}
