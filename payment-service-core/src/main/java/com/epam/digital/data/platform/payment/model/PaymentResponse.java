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
        Current state and details of a payment transaction.
        """,
    example = """
        {
          "paymentId": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
          "clientId": "client-001",
          "userId": "user-42",
          "serviceProviderId": "provider-001",
          "serviceId": "service-001",
          "provider": "example-provider",
          "idempotencyKey": "order-9999",
          "status": "SUCCEEDED",
          "version": 3,
          "createdAt": "2026-09-02T10:00:00",
          "expiresAt": "2026-09-02T11:00:00",
          "updatedAt": "2026-09-02T10:05:00",
          "receiptId": "receipt-abc123",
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
public class PaymentResponse {

  @Schema(description = "Unique identifier of the payment transaction.",
      example = "a1b2c3d4-e5f6-7890-abcd-ef1234567890")
  private String paymentId;

  @Schema(description = "Identifier of the client that created the payment.", example = "client-001")
  private String clientId;

  @Schema(description = "Identifier of the user associated with the payment.", example = "user-42")
  private String userId;

  @Schema(description = "Identifier of the service provider.", example = "provider-001")
  private String serviceProviderId;

  @Schema(description = "Identifier of the service being paid for.", example = "service-001")
  private String serviceId;

  @Schema(description = "Name of the payment provider handling the transaction.", example = "example-provider")
  private String provider;

  @Schema(description = "Client-supplied idempotency key to prevent duplicate payments.", example = "order-9999")
  private String idempotencyKey;

  @Schema(description = "Current status of the payment in its lifecycle.")
  private PaymentStatus status;

  @Schema(description = "Optimistic locking version of the payment record.", example = "3")
  private int version;

  @Schema(description = "Timestamp when the payment was created.", example = "2026-09-02T10:00:00")
  private LocalDateTime createdAt;

  @Nullable
  @Schema(description = "Timestamp when the payment expires. `null` if no expiry is set.",
      example = "2026-09-02T11:00:00")
  private LocalDateTime expiresAt;

  @Nullable
  @Schema(description = "Timestamp of the last status update. `null` if the payment has not been updated yet.",
      example = "2026-09-02T10:05:00")
  private LocalDateTime updatedAt;

  @Nullable
  @Schema(description =
      "Receipt identifier issued by the provider upon successful payment. `null` if not yet available.",
      example = "receipt-abc123")
  private String receiptId;

  @Nullable
  @Schema(description = "Payment amount details. `null` until the amount is confirmed.")
  private PaymentAmountResponse amount;
}
