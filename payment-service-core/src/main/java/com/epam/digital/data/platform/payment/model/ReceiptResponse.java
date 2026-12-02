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

import java.time.LocalDateTime;

@Data
@Schema(
    description = """
        Receipt details for a completed payment transaction.
        """,
    example = """
        {
          "paymentId": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
          "provider": "example-provider",
          "issuedAt": "2026-09-02T10:05:00",
          "description": "Payment for service XYZ",
          "receiptUrl": "https://example-provider.com/receipts/abc123",
          "renderedHtmlContent": "<html>...</html>",
          "amount": {
            "currency": "USD",
            "amountDue": 42.42,
            "fee": 10.10,
            "totalAmount": 52.52,
            "partialPaymentAllowed": false,
            "minAmount": null,
            "maxAmount": null
          }
        }
        """
)
public class ReceiptResponse {

  @Schema(description = "Unique identifier of the payment transaction.",
      example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
  private String paymentId;

  @Schema(description = "Name of the payment provider handling the transaction.", example = "example-provider")
  private String provider;

  @Schema(description = "Timestamp when the receipt was issued.", example = "2026-09-02T10:05:00")
  private LocalDateTime issuedAt;

  @Nullable
  @Schema(description = "Human-readable description of the payment. `null` if not provided.",
      example = "Payment for service XYZ")
  private String description;

  @Nullable
  @Schema(description = "URL to the receipt hosted by the provider. `null` if not available.",
      example = "https://example-provider.com/receipts/abc123")
  private String receiptUrl;

  @Nullable
  @Schema(description = "Rendered HTML content of the receipt. `null` if not available.",
      example = "<html>...</html>")
  private String renderedHtmlContent;

  @Nullable
  @Schema(description = "Payment amount details. `null` if not available.")
  private PaymentAmountResponse amount;
}
