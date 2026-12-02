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
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.util.HashMap;
import java.util.Map;

@Data
@Schema(
    description = """
        Request to initiate the payment flow on the provider side.

        Contains the URL to which the user should be redirected after the payment is processed,
        along with any additional provider-specific properties.
        """,
    example = """
        {
          "redirectUrl": "https://example.com/payment/callback"
        }
        """
)
public class InitiatePaymentRequest {

  @NotBlank
  @Schema(description = "URL to redirect the user to after the payment is processed.")
  private String redirectUrl;

  @JsonAnySetter
  @Schema(description = "Additional provider-specific properties not covered by the standard fields.")
  public Map<String, Object> additionalProperties = new HashMap<>();
}
