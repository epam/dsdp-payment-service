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

package com.epam.digital.data.platform.payment.service;

import com.epam.digital.data.platform.payment.config.PaymentConfigurationProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReconciliationService {

  private final PaymentConfigurationProperties properties;
  private List<PaymentConfigurationProperties.Reconciliation.PendingPollStep> reconciliationStepsConfig = List.of();
  private final SecureRandom random = new SecureRandom();

  @PostConstruct
  public void afterPropertiesSet() {
    reconciliationStepsConfig = properties.reconciliation().pendingPollIntervals().stream()
        .sorted(Comparator.comparing(PaymentConfigurationProperties.Reconciliation.PendingPollStep::interval))
        .toList();
    if (Objects.nonNull(reconciliationStepsConfig.getLast().maxAge())) {
      throw new IllegalStateException("pendingPollIntervals must have a fallback entry with null maxAge");
    }
    log.debug("Reconciliation steps loaded: {}", reconciliationStepsConfig);
  }

  /**
   * Determines the next execution time based on the provided age and a predefined set of time intervals.
   * The method iterates through the intervals configured within the reconciliation settings and calculates
   * the next time incrementally. If no suitable interval is found, an exception is thrown.
   *
   * @param age the duration representing the current age, used to determine the appropriate interval
   *            from the reconciliation configuration
   * @return the next execution time as a {@code LocalDateTime}, calculated by adding an interval
   * to the current time
   * @throws IllegalStateException if the reconciliation configuration does not contain a fallback interval
   *                               with a {@code null} maximum age
   */
  public LocalDateTime nextAt(Duration age) {
    var now = LocalDateTime.now();

    for (var interval : reconciliationStepsConfig) {
      if (interval.maxAge() == null || age.compareTo(interval.maxAge()) < 0) {
        return now.plus(interval.interval());
      }
    }
    throw new IllegalStateException("pendingPollIntervals must have a fallback entry with null maxAge");
  }

  /**
   * Calculates the next reconciliation time using exponential backoff with jitter.
   *
   * @param attempts the current number of retry attempts (0-based)
   * @return the next scheduled reconciliation time
   */
  public LocalDateTime nextAtWithBackoff(int attempts) {
    var backoff = properties.reconciliation().backoff();
    var initialInterval = backoff.initialInterval().toMillis();
    var multiplier = backoff.multiplier();
    var maxInterval = backoff.maxInterval().toMillis();
    var jitterMillis = backoff.jitter().toMillis();

    // Calculate exponential backoff: initialInterval * (multiplier ^ attempts)
    long backoffMillis = (long) (initialInterval * Math.pow(multiplier, attempts));

    // Cap at maxInterval
    backoffMillis = Math.min(backoffMillis, maxInterval);

    // Add random jitter: random value between 0 and jitterMillis
    long jitter = random.nextLong(jitterMillis);
    long totalDelayMillis = backoffMillis + jitter;

    return LocalDateTime.now().plus(Duration.ofMillis(totalDelayMillis));
  }
}
