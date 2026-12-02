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

import com.fasterxml.jackson.annotation.JsonAnySetter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import org.jspecify.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;

@Data
@Schema(
    description = """
        Request to confirm the payment amount before initiating the payment.

        If `amount` is omitted, the payment proceeds with the amount set by the provider.

        If `amount` is provided, it must satisfy the constraints from the payment summary:
        - Currency must not change
        - If `partialPaymentAllowed` is `false` — the amount must match exactly
        - If `partialPaymentAllowed` is `true` — the amount must be within `[minAmount, maxAmount]`
        """,
    example = """
        {
          "amount": {
            "currency": "USD",
            "amount": 42.42
          }
        }
        """
)
public class ConfirmAmountRequest {

  @Nullable
  @Schema(
      description = """
          Desired payment amount.

          If `null`, the provider-supplied amount is used and no amount constraints are checked.
          """
  )
  private PaymentAmountRequest amount;

  @JsonAnySetter
  @Schema(description = "Additional provider-specific properties not covered by the standard fields.")
  private Map<String, Object> additionalProperties = new HashMap<>();
}
