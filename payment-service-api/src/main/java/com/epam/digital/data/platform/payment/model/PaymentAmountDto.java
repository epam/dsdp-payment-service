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

package com.epam.digital.data.platform.payment.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Builder;
import lombok.Data;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.Objects;

/**
 * Represents the details of a payment amount in a specific currency, including additional
 * attributes such as fee, minimum, and maximum amounts allowed for the payment.
 * <p>
 * This class is used for handling payment-related calculations and data representation
 * in minor currency units (e.g., cents) and facilitates the conversion of these values into
 * major currency units (e.g., dollars) for human-readable representation.
 * <p>
 * Fields:
 * - `currency`: The currency code (e.g., "USD", "EUR") for the payment amount.
 * - `amountMinor`: The payment amount in minor currency units.
 * - `feeMinor`: The optional fee amount in minor currency units.
 * - `partialPaymentAllowed`: A flag indicating whether partial payment is allowed.
 * - `minAmountMinor`: The optional minimum allowed payment amount in minor currency units.
 * - `maxAmountMinor`: The optional maximum allowed payment amount in minor currency units.
 * <p>
 * Key Methods:
 * - `getAmount()`: Retrieves the payment amount in major currency units.
 * - `getFee()`: Retrieves the fee amount in major currency units.
 * - `getMinAmount()`: Retrieves the minimum allowed payment amount in major currency units.
 * - `getMaxAmount()`: Retrieves the maximum allowed payment amount in major currency units.
 * - `getTotalAmountMinor()`: Calculates and returns the total payment amount (amount and fee)
 * in minor currency units.
 * - `getTotalAmount()`: Calculates and retrieves the total payment amount (amount and fee)
 * in major currency units.
 * - `getCurrencyInstance()`: Retrieves the Currency instance associated with the currency code.
 * <p>
 * This class assumes that minor currency units are specified according to the currency's
 * default fraction digits. The conversion to major currency units is performed by adjusting
 * the decimal place using the `toMajor` method.
 * <p>
 * Note:
 * Nullability annotations (e.g., `@Nullable`) indicate optional fields or method return values
 * that may be `null` if not provided or applicable.
 */
@Data
@Builder
public class PaymentAmountDto {

  private String currency;
  private Integer amountMinor;
  @Nullable
  private Integer feeMinor;
  private boolean partialPaymentAllowed;
  @Nullable
  private Integer minAmountMinor;
  @Nullable
  private Integer maxAmountMinor;

  @JsonIgnore
  public BigDecimal getAmount() {
    return Objects.requireNonNull(toMajor(amountMinor));
  }

  @Nullable
  @JsonIgnore
  public BigDecimal getFee() {
    return toMajor(feeMinor);
  }

  @Nullable
  @JsonIgnore
  public BigDecimal getMinAmount() {
    return toMajor(minAmountMinor);
  }

  @Nullable
  @JsonIgnore
  public BigDecimal getMaxAmount() {
    return toMajor(maxAmountMinor);
  }

  @JsonIgnore
  public Integer getTotalAmountMinor() {
    return Objects.isNull(feeMinor) ? amountMinor : (amountMinor + feeMinor);
  }

  public BigDecimal getTotalAmount() {
    return Objects.requireNonNull(toMajor(getTotalAmountMinor()));
  }

  @JsonIgnore
  public Currency getCurrencyInstance() {
    return Currency.getInstance(this.currency);
  }

  @Nullable
  private BigDecimal toMajor(@Nullable Integer minor) {
    if (Objects.isNull(minor)) {
      return null;
    }
    var currencyInstance = getCurrencyInstance();
    return BigDecimal.valueOf(minor).movePointLeft(currencyInstance.getDefaultFractionDigits());
  }
}
