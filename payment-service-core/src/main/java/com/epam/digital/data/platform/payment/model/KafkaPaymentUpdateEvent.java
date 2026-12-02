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

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KafkaPaymentUpdateEvent {
  private static final String EVENT_TYPE = "PROVIDER_STATUS_OBSERVED";

  private String eventId;
  @Builder.Default
  private String eventType = EVENT_TYPE;
  private String paymentId;
  private String provider;
  private PaymentProviderDataDto providerData;
  private Source source;
  @Nullable
  private String reconciliationClaimId;
  @Nullable
  private LocalDateTime observedAt;
  private String correlationId;

  public enum Source {
    RECONCILIATION,
    CALLBACK
  }

}
