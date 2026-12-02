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

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.jspecify.annotations.Nullable;

import java.math.BigDecimal;

@Data
@Schema(
    description = "Payment amount details returned by the provider.",
    example = """
        {
          "currency": "USD",
          "amountDue": 42.42,
          "fee": 10.10,
          "totalAmount": 52.52,
          "partialPaymentAllowed": true,
          "minAmount": 2.02,
          "maxAmount": 42.42
        }
        """
)
public class PaymentAmountResponse {

  @Schema(description = "ISO 4217 currency code.", example = "USD")
  private String currency;

  @Schema(description = "Base amount to be paid, excluding fees.", example = "42.42")
  private BigDecimal amountDue;

  /**
   * The fee applied to the payment, representing an additional charge beyond the base amount due.
   * <p>
   * This field indicates the monetary value of the fee that is factored into the total payment amount.
   * The value is typically a decimal to support precise currency calculations.
   * <p>
   * Can be null if no fee is applied or if the fee is not known yet (e.g., in the case of partial payments).
   */
  @Nullable
  @Schema(
      description = "Provider fee charged on top of `amountDue`. `null` if no fee applies.",
      example = "10.10"
  )
  private BigDecimal fee;

  @Schema(description = "Total amount to be charged, i.e. `amountDue + fee`.", example = "52.52")
  private BigDecimal totalAmount;

  @Schema(
      description = """
          Whether the client may submit a custom amount when calling `POST /api/payments/{id}/confirm-amount`.

          - `true` — a custom amount within `[minAmount, maxAmount]` is accepted
          - `false` — the amount must not be changed
          """,
      example = "true"
  )
  private boolean partialPaymentAllowed;

  @Nullable
  @Schema(
      description = "Minimum amount accepted when `partialPaymentAllowed` is `true`. `null` if no lower bound.",
      example = "2.02"
  )
  private BigDecimal minAmount;

  @Nullable
  @Schema(
      description = "Maximum amount accepted when `partialPaymentAllowed` is `true`. `null` if no upper bound.",
      example = "42.42"
  )
  private BigDecimal maxAmount;
}
