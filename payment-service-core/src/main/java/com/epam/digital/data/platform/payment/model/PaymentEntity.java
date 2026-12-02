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

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Document(collection = "payment")
public class PaymentEntity {

  @Id
  private String id;
  @Indexed(unique = true)
  private String paymentId;
  private String clientId;
  private String userId;
  private String serviceProviderId;
  private String serviceId;
  private String provider;
  @Indexed(unique = true)
  private String idempotencyKey;
  private PaymentStatus status;
  private int version;
  private LocalDateTime createdAt;
  @Nullable
  private LocalDateTime expiresAt;
  @Nullable
  private LocalDateTime updatedAt;
  @Nullable
  private String receiptId;
  private boolean additionalInputRequired;
  @Nullable
  private Object additionalInputSchema;
  @Nullable
  private PaymentAmountDto amount;
  @Nullable
  private PaymentProviderDataDto providerData;
  @Nullable
  private String cardId;
  private Reconciliation reconciliation;

  /**
   * Reconciliation state used by the Reconciliation Worker to find due payments,
   * acquire atomic leases, and schedule exponential-backoff retries.
   */
  @Data
  @Builder
  public static class Reconciliation {

    private int attempts;

    @Indexed
    private LocalDateTime nextAt;

    @Nullable
    private String claimId;

    @Nullable
    private LocalDateTime claimedUntil;
  }
}
