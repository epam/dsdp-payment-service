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

package com.epam.digital.data.platform.payment.exception;

import lombok.Getter;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.Map;

/**
 * Thrown when a payment amount cannot be processed due to business rule violations.
 *
 * <p>Use the static factory methods to create a specific subtype:
 * <ul>
 *   <li>{@link #currencyMismatch(String)} – currencies do not match</li>
 *   <li>{@link #partialPaymentNotAllowed(String)} – partial payments are not permitted</li>
 *   <li>{@link #minimalAmountNotReached(BigDecimal, BigDecimal, String)} – amount is below the minimum</li>
 *   <li>{@link #maximalAmountExceeded(BigDecimal, BigDecimal, String)} – amount exceeds the maximum</li>
 * </ul>
 *
 * <p>Every instance exposes {@link #getMessageKey()} and {@link #getMessageParameters()} so that
 * {@code GlobalExceptionHandler} can forward them to the client without any instanceof checks.
 */
@Getter
public class UnprocessableAmountException extends RuntimeException {

  /** i18n message key intended for client-side localization. */
  private final String messageKey;

  /**
   * Optional named parameters that accompany {@link #messageKey} for message interpolation.
   * May be {@code null} when no parameters are required.
   */
  @Nullable
  private final transient Map<String, Object> messageParameters;

  /**
   * Base constructor used by all subtypes.
   *
   * @param message           developer-facing exception message
   * @param messageKey        i18n key for client localization
   * @param messageParameters optional interpolation parameters; {@code null} if none
   */
  protected UnprocessableAmountException(String message, String messageKey,
      @Nullable Map<String, Object> messageParameters) {
    super(message);
    this.messageKey = messageKey;
    this.messageParameters = messageParameters != null ? Map.copyOf(messageParameters) : null;
  }

  // -------------------------------------------------------------------------
  // Static factory methods
  // -------------------------------------------------------------------------

  /**
   * Creates an exception indicating that the payment currency does not match the expected one.
   *
   * @param message developer-facing message
   * @return a {@link CurrencyMismatchException}
   */
  public static UnprocessableAmountException currencyMismatch(String message) {
    return new CurrencyMismatchException(message);
  }

  /**
   * Creates an exception indicating that partial payment is not permitted for this payment.
   *
   * @param message developer-facing message
   * @return a {@link PartialPaymentNotAllowedException}
   */
  public static UnprocessableAmountException partialPaymentNotAllowed(String message) {
    return new PartialPaymentNotAllowedException(message);
  }

  /**
   * Creates an exception indicating that the provided amount is below the required minimum.
   *
   * @param minAmount the configured minimum allowed amount
   * @param newAmount the amount that was provided
   * @param message   developer-facing message
   * @return a {@link MinimalAmountNotReachedException}
   */
  public static UnprocessableAmountException minimalAmountNotReached(
      BigDecimal minAmount, BigDecimal newAmount, String message) {
    return new MinimalAmountNotReachedException(minAmount, newAmount, message);
  }

  /**
   * Creates an exception indicating that the provided amount exceeds the allowed maximum.
   *
   * @param maxAmount the configured maximum allowed amount
   * @param newAmount the amount that was provided
   * @param message   developer-facing message
   * @return a {@link MaximalAmountExceededException}
   */
  public static UnprocessableAmountException maximalAmountExceeded(
      BigDecimal maxAmount, BigDecimal newAmount, String message) {
    return new MaximalAmountExceededException(maxAmount, newAmount, message);
  }

  // -------------------------------------------------------------------------
  // Subtypes
  // -------------------------------------------------------------------------

  /**
   * Thrown when the currency of the payment amount does not match the expected currency.
   */
  public static class CurrencyMismatchException extends UnprocessableAmountException {

    /**
     * @param message developer-facing message
     */
    public CurrencyMismatchException(String message) {
      super(message, "payment.currency-mismatch", null);
    }
  }

  /**
   * Thrown when a partial payment is attempted, but the business rules require the full amount.
   */
  public static class PartialPaymentNotAllowedException extends UnprocessableAmountException {

    /**
     * @param message developer-facing message
     */
    public PartialPaymentNotAllowedException(String message) {
      super(message, "payment.partial-payment-not-allowed", null);
    }
  }

  /**
   * Thrown when the provided payment amount is below the configured minimum.
   *
   * <p>The {@code messageParameters} map contains:
   * <ul>
   *   <li>{@code minAmount} – the minimum allowed amount</li>
   *   <li>{@code newAmount} – the amount that was provided</li>
   * </ul>
   */
  @Getter
  public static class MinimalAmountNotReachedException extends UnprocessableAmountException {

    /** The configured minimum allowed amount. */
    private final BigDecimal minAmount;

    /** The amount that was provided and failed the minimum check. */
    private final BigDecimal newAmount;

    /**
     * @param minAmount the minimum allowed amount
     * @param newAmount the amount that was provided
     * @param message   developer-facing message
     */
    public MinimalAmountNotReachedException(BigDecimal minAmount, BigDecimal newAmount,
        String message) {
      super(message, "payment.minimal-amount-not-reached",
          Map.of("minAmount", minAmount, "newAmount", newAmount));
      this.minAmount = minAmount;
      this.newAmount = newAmount;
    }
  }

  /**
   * Thrown when the provided payment amount exceeds the configured maximum.
   *
   * <p>The {@code messageParameters} map contains:
   * <ul>
   *   <li>{@code maxAmount} – the maximum allowed amount</li>
   *   <li>{@code newAmount} – the amount that was provided</li>
   * </ul>
   */
  @Getter
  public static class MaximalAmountExceededException extends UnprocessableAmountException {

    /** The configured maximum allowed amount. */
    private final BigDecimal maxAmount;

    /** The amount that was provided and exceeded the maximum. */
    private final BigDecimal newAmount;

    /**
     * @param maxAmount the maximum allowed amount
     * @param newAmount the amount that was provided
     * @param message   developer-facing message
     */
    public MaximalAmountExceededException(BigDecimal maxAmount, BigDecimal newAmount,
        String message) {
      super(message, "payment.maximal-amount-exceeded",
          Map.of("maxAmount", maxAmount, "newAmount", newAmount));
      this.maxAmount = maxAmount;
      this.newAmount = newAmount;
    }
  }
}
