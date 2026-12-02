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
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Currency;

@Data
@Schema(
    description = """
        Payment amount submitted by the client.

        Constraints:
        - Currency must match the payment's currency
        - If `partialPaymentAllowed` is `false` — the amount must equal the payment amount exactly
        - If `partialPaymentAllowed` is `true` — the amount must be within `[minAmount, maxAmount]`
        """,
    example = """
        {
          "currency": "USD",
          "amount": 42.42
        }
        """
)
public class PaymentAmountRequest {

  @Schema(
      description = "ISO 4217 currency code. Must not differ from the currency set on the payment.",
      example = "USD"
  )
  private String currency;

  @Schema(
      description = """
          Requested payment amount in major currency units (e.g. dollars, not cents). Must be >= 0.

          When `partialPaymentAllowed` is `true`, must be within `[minAmount, maxAmount]`.
          """,
      example = "42.42"
  )
  private BigDecimal amount;

  @JsonIgnore
  public Integer getAmountMinor() {
    var currencyInstance = getCurrencyInstance();
    return amount.movePointRight(currencyInstance.getDefaultFractionDigits()).intValue();
  }

  @JsonIgnore
  public Currency getCurrencyInstance() {
    return Currency.getInstance(this.currency);
  }
}
