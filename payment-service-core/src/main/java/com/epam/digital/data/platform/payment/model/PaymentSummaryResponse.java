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

@Data
@Schema(
    description = """
        Summary of a created payment.

        Use `additionalInputRequired` to determine the next step:
        - `true` — submit additional input via `POST /api/payments/{id}/confirm-input`
        - `false` — confirm the amount via `POST /api/payments/{id}/confirm-amount`
        """,
    example = """
        {
          "paymentId": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
          "amount": {
            "currency": "USD",
            "amountDue": 42.42,
            "fee": 10.10,
            "totalAmount": 52.52,
            "partialPaymentAllowed": true,
            "minAmount": 2.02,
            "maxAmount": 42.42
          },
          "additionalInputRequired": true,
          "additionalInputSchema": // schema defined by payment provider
        }
        """
)
public class PaymentSummaryResponse {

  @Schema(
      description = "Unique identifier of the created payment transaction.",
      example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890"
  )
  private String paymentId;

  @Nullable
  @Schema(
      description = """
          Amount details for the payment.

          May be `null` if the provider has not yet determined the amount
          (e.g. when additional input is required first).
          """
  )
  private PaymentAmountResponse amount;

  @Schema(
      description = """
          Indicates whether the provider requires additional input before proceeding.

          - `true` — call `POST /api/payments/{id}/confirm-input` with the data described in `additionalInputSchema`
          - `false` — call `POST /api/payments/{id}/confirm-amount` to confirm the payment amount
          """,
      example = "true"
  )
  private boolean additionalInputRequired;

  @Nullable
  @Schema(
      description = """
          Schema describing the structure of additional input required by the provider.

          Only present when `additionalInputRequired` is `true`.
          """,
      example = "{\"name\": \"confirmation\", \"type\": \"boolean\"}"
  )
  private Object additionalInputSchema;
}
