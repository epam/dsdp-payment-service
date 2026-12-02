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

package com.epam.digital.data.platform.payment.config;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.List;

@ConfigurationProperties(prefix = "payment")
public record PaymentConfigurationProperties(
    String clientId,
    Duration expirationPeriod,
    Reconciliation reconciliation,
    TaskHandler taskHandler
) {

  public record TaskHandler(
      Duration timeout
  ) {}

  public record Reconciliation(
      String cron,
      Duration leaseDuration,
      List<PendingPollStep> pendingPollIntervals,
      Backoff backoff
  ) {
    public record PendingPollStep(
        @Nullable Duration maxAge,
        Duration interval
    ) {}

    public record Backoff(
        Duration initialInterval,
        int multiplier,
        Duration maxInterval,
        Duration jitter
    ){}
  }
}
