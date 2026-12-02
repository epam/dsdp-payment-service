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
import com.epam.digital.data.platform.payment.validation.ValidProvider;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.HashMap;
import java.util.Map;

@Data
@Schema(
    description = "Request to create a payment summary",
    example = """
        {
          "provider": "provider",
          "serviceId": "service-123",
          "idempotencyKey": "a1b2c3d4-e5f6-7890-abcd-ef1234567890"
        }
        """
)
public class PaymentSummaryRequest {

  @NotBlank
  @ValidProvider
  @Schema(description = "Payment provider identifier — the organization or service handling the payment process.",
      example = "provider")
  private String provider;

  @NotBlank
  @Schema(description = "Unique identifier of the service associated with this payment request.",
      example = "service-123")
  private String serviceId;

  @NotBlank
  @Schema(description =
      "Unique key that ensures idempotency — retried requests with the same key will not be processed twice.",
      example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
  private String idempotencyKey;

  @JsonAnySetter
  @Schema(description = "Additional provider-specific properties not covered by the standard fields.")
  private final Map<String, Object> additionalProperties = new HashMap<>();
}
