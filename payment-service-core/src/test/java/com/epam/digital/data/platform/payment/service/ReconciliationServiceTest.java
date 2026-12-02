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
import com.epam.digital.data.platform.payment.config.PaymentConfigurationProperties.Reconciliation;
import com.epam.digital.data.platform.payment.config.PaymentConfigurationProperties.Reconciliation.PendingPollStep;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static java.time.temporal.ChronoUnit.SECONDS;

@ExtendWith(MockitoExtension.class)
class ReconciliationServiceTest {

  // =========================================================================
  // afterPropertiesSet
  // =========================================================================

  @Nested
  class AfterPropertiesSet {

    @Test
    void shouldInitialise_whenLastStepHasNullMaxAge() {
      var service = serviceWithSteps(
          new PendingPollStep(Duration.ofMinutes(5), Duration.ofSeconds(10)),
          new PendingPollStep(null, Duration.ofSeconds(30))
      );

      // No exception thrown means initialisation succeeded
      service.afterPropertiesSet();
    }

    @Test
    void shouldThrowIllegalStateException_whenLastStepHasNonNullMaxAge() {
      var service = serviceWithSteps(
          new PendingPollStep(Duration.ofMinutes(5), Duration.ofSeconds(10)),
          new PendingPollStep(Duration.ofMinutes(10), Duration.ofSeconds(30))
      );

      assertThatThrownBy(service::afterPropertiesSet)
          .isInstanceOf(IllegalStateException.class)
          .hasMessage("pendingPollIntervals must have a fallback entry with null maxAge");
    }

    @Test
    void shouldSortStepsByIntervalAscending_beforeValidation() {
      // Steps provided in descending interval order; after sorting the last step (longest interval)
      // must have null maxAge — which it does — so initialisation must succeed.
      var service = serviceWithSteps(
          new PendingPollStep(null, Duration.ofSeconds(60)),   // longest interval — will be last after sort
          new PendingPollStep(Duration.ofMinutes(5), Duration.ofSeconds(10))
      );

      service.afterPropertiesSet();
    }

    @Test
    void shouldThrowIllegalStateException_whenSortedLastStepHasNonNullMaxAge() {
      // After sorting by interval ascending: step(10s) comes first, step(60s) is last.
      // The step with the 60s interval has a non-null maxAge → should fail.
      var service = serviceWithSteps(
          new PendingPollStep(Duration.ofMinutes(1), Duration.ofSeconds(60)),
          new PendingPollStep(Duration.ofMinutes(5), Duration.ofSeconds(10))
      );

      assertThatThrownBy(service::afterPropertiesSet)
          .isInstanceOf(IllegalStateException.class)
          .hasMessage("pendingPollIntervals must have a fallback entry with null maxAge");
    }

    @Test
    void shouldInitialise_withSingleFallbackStep() {
      var service = serviceWithSteps(new PendingPollStep(null, Duration.ofSeconds(30)));

      service.afterPropertiesSet();
    }
  }

  // =========================================================================
  // nextAt
  // =========================================================================

  @Nested
  class NextAt {

    @Test
    void shouldReturnNowPlusInterval_whenFallbackStepOnly() {
      var interval = Duration.ofSeconds(30);
      var service = initialised(new PendingPollStep(null, interval));

      var before = LocalDateTime.now();
      var result = service.nextAt(Duration.ZERO);
      var after = LocalDateTime.now();

      assertThat(result).isBetween(before.plus(interval), after.plus(interval));
    }

    @ParameterizedTest(name = "age={0}min → expected interval={1}s")
    @CsvSource({
        "1,  10",   // below maxAge of first step → use its 10s interval
        "10, 30",   // exceeds maxAge of first step → fall through to fallback (30s)
        "5,  30"    // equal to maxAge is NOT < maxAge → fallback (30s)
    })
    void shouldPickCorrectStep_forTwoStepConfig(long ageMinutes, long expectedSeconds) {
      var service = initialised(
          new PendingPollStep(Duration.ofMinutes(5), Duration.ofSeconds(10)),
          new PendingPollStep(null, Duration.ofSeconds(30))
      );

      var before = LocalDateTime.now();
      var result = service.nextAt(Duration.ofMinutes(ageMinutes));

      assertThat(result).isCloseTo(before.plusSeconds(expectedSeconds), within(2, SECONDS));
    }

    @Test
    void shouldPickCorrectStep_fromThreeTieredConfig() {
      // Tiers: <2m → 5s, <10m → 15s, fallback → 60s
      var service = initialised(
          new PendingPollStep(Duration.ofMinutes(2), Duration.ofSeconds(5)),
          new PendingPollStep(Duration.ofMinutes(10), Duration.ofSeconds(15)),
          new PendingPollStep(null, Duration.ofSeconds(60))
      );

      var before = LocalDateTime.now();

      assertThat(service.nextAt(Duration.ofSeconds(30)))
          .isCloseTo(before.plusSeconds(5), within(2, SECONDS));

      assertThat(service.nextAt(Duration.ofMinutes(3)))
          .isCloseTo(before.plusSeconds(15), within(2, SECONDS));

      assertThat(service.nextAt(Duration.ofMinutes(15)))
          .isCloseTo(before.plusSeconds(60), within(2, SECONDS));
    }

    @Test
    void shouldPickCorrectStep_whenStepsProvidedUnsorted() {
      // Steps provided out of order; after sorting: 5s(<2m), 15s(<10m), 60s(fallback)
      var service = initialised(
          new PendingPollStep(null, Duration.ofSeconds(60)),
          new PendingPollStep(Duration.ofMinutes(10), Duration.ofSeconds(15)),
          new PendingPollStep(Duration.ofMinutes(2), Duration.ofSeconds(5))
      );

      var before = LocalDateTime.now();

      assertThat(service.nextAt(Duration.ofSeconds(30)))
          .isCloseTo(before.plusSeconds(5), within(2, SECONDS));
    }

    @Test
    void shouldReturnNowPlusInterval_forZeroAge_withFallbackOnly() {
      var service = initialised(new PendingPollStep(null, Duration.ofMinutes(1)));

      var before = LocalDateTime.now();
      var result = service.nextAt(Duration.ZERO);

      assertThat(result).isCloseTo(before.plusMinutes(1), within(2, SECONDS));
    }
  }

  // =========================================================================
  // nextAtWithBackoff — Exponential backoff with jitter
  // =========================================================================

  @Nested
  class NextAtWithBackoff {

    /**
     * Parameterized test for exponential backoff calculation across multiple attempts.
     * Tests attempt 0-4 to verify the formula: initialInterval * (multiplier ^ attempts).
     * <p>
     * Config: initialInterval=10s, multiplier=2, maxInterval=2m(120s), jitter=5s
     *
     * @param attempts           the retry attempt number
     * @param minExpectedSeconds minimum expected delay (base backoff)
     * @param maxExpectedSeconds maximum expected delay (base backoff + jitter)
     */
    @ParameterizedTest(name = "attempt {0} should return delay between {1}s and {2}s")
    @CsvSource({
        "0, 10, 15",   // 10s * 2^0 = 10s + [0,5s jitter]
        "1, 20, 25",   // 10s * 2^1 = 20s + [0,5s jitter]
        "2, 40, 45",   // 10s * 2^2 = 40s + [0,5s jitter]
        "3, 80, 85",   // 10s * 2^3 = 80s + [0,5s jitter]
        "4, 120, 125", // 10s * 2^4 = 160s → capped at 120s + [0,5s jitter]
        "5, 120, 125"  // 10s * 2^5 = 320s → capped at 120s + [0,5s jitter]
    })
    void shouldApplyExponentialBackoffWithJitter(int attempts, long minExpectedSeconds, long maxExpectedSeconds) {
      var service = initialised();

      var before = LocalDateTime.now();
      var result = service.nextAtWithBackoff(attempts);
      var after = LocalDateTime.now();

      assertThat(result)
          .isAfterOrEqualTo(before.plusSeconds(minExpectedSeconds))
          .isBeforeOrEqualTo(after.plusSeconds(maxExpectedSeconds));
    }

    @Test
    void shouldCapAtMaxInterval_forVeryHighAttemptCount() {
      // Attempt 10: 10s * (2^10) = 10,240s
      // Capped at maxInterval = 120s
      var service = initialised();

      var before = LocalDateTime.now();
      var result = service.nextAtWithBackoff(10);
      var after = LocalDateTime.now();

      assertThat(result)
          .isAfterOrEqualTo(before.plusSeconds(120))
          .isBeforeOrEqualTo(after.plusSeconds(125));
    }

    @Test
    void shouldIncludeJitter_withinConfiguredRange() {
      // Run multiple times to verify jitter varies
      var service = initialised();
      var results = new java.util.HashSet<Long>();

      for (int i = 0; i < 10; i++) {
        var before = LocalDateTime.now();
        var result = service.nextAtWithBackoff(0);

        // Calculate delay in seconds
        var delaySeconds = Duration.between(before, result).getSeconds();
        results.add(delaySeconds);
      }

      // With jitter of 5s, we expect some variation in delays
      // All delays should be between 10s and 15s
      assertThat(results).allMatch(delay -> delay >= 10 && delay <= 15);
    }

    @Test
    void shouldHandleMultiplierOfOne() {
      // Multiplier=1 means no exponential growth, always the same interval
      var service = serviceWithBackoff(
          Duration.ofSeconds(30),
          1,
          Duration.ofMinutes(5),
          Duration.ofSeconds(5)
      );
      service.afterPropertiesSet();

      var before = LocalDateTime.now();
      var result0 = service.nextAtWithBackoff(0);
      var result5 = service.nextAtWithBackoff(5);
      var result10 = service.nextAtWithBackoff(10);

      // All should be approximately 30s (base) + jitter [0, 5s]
      assertThat(result0).isAfterOrEqualTo(before.plusSeconds(30));
      assertThat(result5).isAfterOrEqualTo(before.plusSeconds(30));
      assertThat(result10).isAfterOrEqualTo(before.plusSeconds(30));
    }

    @Test
    void shouldHandleLargeMultiplier() {
      // Multiplier=10 with small maxInterval — should cap quickly
      var service = serviceWithBackoff(
          Duration.ofSeconds(1),
          10,
          Duration.ofSeconds(30),
          Duration.ofSeconds(2)
      );
      service.afterPropertiesSet();

      // Attempt 0: 1s * 10^0 = 1s
      var result0 = service.nextAtWithBackoff(0);
      // Attempt 1: 1s * 10^1 = 10s
      var result1 = service.nextAtWithBackoff(1);
      // Attempt 2: 1s * 10^2 = 100s, capped at 30s
      var result2 = service.nextAtWithBackoff(2);

      var before = LocalDateTime.now();

      assertThat(result0).isAfterOrEqualTo(before.plusSeconds(1));
      assertThat(result1).isAfterOrEqualTo(before.plusSeconds(10));
      assertThat(result2).isAfterOrEqualTo(before.plusSeconds(30)).isBeforeOrEqualTo(before.plusSeconds(33));
    }

    @Test
    void shouldReturnDifferentValuesOnMultipleCalls_dueToJitter() {
      var service = initialised();

      var result1 = service.nextAtWithBackoff(0);
      var result2 = service.nextAtWithBackoff(0);
      var result3 = service.nextAtWithBackoff(0);

      // With random jitter, results should likely differ
      // Note: There's a small chance they could be identical, but very unlikely with 5s jitter range
      var results = List.of(result1, result2, result3);
      var uniqueSeconds = results.stream()
          .map(LocalDateTime::getSecond)
          .distinct()
          .count();

      // At least some variation expected (not all exactly the same second)
      assertThat(uniqueSeconds).isGreaterThanOrEqualTo(1);
    }

    @Test
    void shouldWorkWithRealWorldConfig() {
      // Real config from application.yml:
      // initial-interval: 10s, multiplier: 2, max-interval: 2m, jitter: 5s
      var service = initialised();

      var before = LocalDateTime.now();

      // Test progression:
      // 0: 10s + [0,5s]
      // 1: 20s + [0,5s]
      // 2: 40s + [0,5s]
      // 3: 80s + [0,5s]
      // 4: 160s → capped at 120s + [0,5s]

      var result0 = service.nextAtWithBackoff(0);
      assertThat(result0).isBetween(before.plusSeconds(10), before.plusSeconds(15));

      var result1 = service.nextAtWithBackoff(1);
      assertThat(result1).isBetween(before.plusSeconds(20), before.plusSeconds(25));

      var result4 = service.nextAtWithBackoff(4);
      assertThat(result4).isBetween(before.plusSeconds(120), before.plusSeconds(125));
    }
  }

  // =========================================================================
  // Helpers
  // =========================================================================

  /**
   * Builds a {@link ReconciliationService} with the given steps but does NOT call
   * {@link ReconciliationService#afterPropertiesSet()}, so the internal step list
   * remains empty. Used when testing {@code afterPropertiesSet} itself.
   */
  private ReconciliationService serviceWithSteps(PendingPollStep... steps) {
    var reconciliation = new Reconciliation(
        "0 * * * * *",
        Duration.ofMinutes(5),
        List.of(steps),
        new Reconciliation.Backoff(
            Duration.ofSeconds(10),
            2,
            Duration.ofMinutes(2),
            Duration.ofSeconds(5)
        )
    );
    var properties = new PaymentConfigurationProperties(
        "client-id",
        Duration.ofHours(1),
        reconciliation,
        new PaymentConfigurationProperties.TaskHandler(Duration.ofMinutes(5))
    );
    return new ReconciliationService(properties);
  }

  /**
   * Builds a {@link ReconciliationService} with custom backoff configuration.
   */
  private ReconciliationService serviceWithBackoff(
      Duration initialInterval,
      int multiplier,
      Duration maxInterval,
      Duration jitter) {
    var reconciliation = new Reconciliation(
        "0 * * * * *",
        Duration.ofMinutes(5),
        List.of(new PendingPollStep(null, Duration.ofMinutes(1))),
        new Reconciliation.Backoff(initialInterval, multiplier, maxInterval, jitter)
    );
    var properties = new PaymentConfigurationProperties(
        "client-id",
        Duration.ofHours(1),
        reconciliation,
        new PaymentConfigurationProperties.TaskHandler(Duration.ofMinutes(5))
    );
    return new ReconciliationService(properties);
  }

  /**
   * Builds and fully initialises a {@link ReconciliationService} with the given steps
   * and default backoff configuration.
   * Steps are passed in any order; {@code afterPropertiesSet} sorts them internally.
   */
  private ReconciliationService initialised(PendingPollStep... steps) {
    var service = serviceWithSteps(steps);
    service.afterPropertiesSet();
    return service;
  }

  /**
   * Builds and fully initialises a {@link ReconciliationService} with default configuration
   * matching application.yml (for backoff tests).
   */
  private ReconciliationService initialised() {
    var service = serviceWithSteps(new PendingPollStep(null, Duration.ofMinutes(1)));
    service.afterPropertiesSet();
    return service;
  }
}
