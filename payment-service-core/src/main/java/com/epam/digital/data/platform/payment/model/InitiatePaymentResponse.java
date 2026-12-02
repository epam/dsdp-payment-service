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

import com.fasterxml.jackson.annotation.JsonAnyGetter;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.HashMap;
import java.util.Map;

@Data
@Schema(
    description = """
        Response returned after successfully initiating the payment flow on the provider side.

        Contains the URL of the provider payment page to which the user should be redirected.
        """,
    example = """
        {
          "url": "https://provider.example.com/pay/session/abc123"
        }
        """
)
public class InitiatePaymentResponse {

  @Schema(description = "URL of the provider payment page to which the user should be redirected.")
  private String url;

  @JsonAnyGetter
  @Schema(description = "Additional provider-specific properties not covered by the standard fields.")
  private Map<String, Object> additionalProperties = new HashMap<>();
}
