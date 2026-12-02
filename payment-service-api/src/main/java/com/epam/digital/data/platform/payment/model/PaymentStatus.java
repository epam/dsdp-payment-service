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

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;


/**
 * Enumeration representing the lifecycle states of a payment transaction in the system.
 * <p>
 * The payment flows through various states, governed by a canonical state machine, to track
 * its progress. Each state allows a defined set of transitions to other states to ensure
 * consistency and correctness of payment processing.
 */
public enum PaymentStatus {

  PREPARING,
  AWAITING_INPUT,
  AWAITING_AMOUNT,
  READY,
  INITIATING,
  PENDING,
  SUCCEEDED,
  REVERSING,
  REVERSAL_FAILED,
  CANCELLED,
  EXPIRED,
  FAILED,
  REVERSED;

  /**
   * Precomputed mapping of allowed source states for each target state in the payment status lifecycle.
   *
   * <p>Each entry in the map defines a target {@link PaymentStatus} as the key and a set of
   * {@link PaymentStatus} values representing the source states that are allowed to transition
   * into that target state. This ensures consistency, correctness, and clarity in defining
   * the state transitions for payment processing.
   *
   * <p>The mapping is computed at class initialization time from all possible transitions
   * defined within the state machine. The resulting map is immutable.
   *
   * <p>This variable is designed to provide reverse-lookup functionality for determining
   * which states can transition into a given target state.
   */
  private static final Map<PaymentStatus, Set<PaymentStatus>> ALLOWED_SOURCES;

  /**
   * A collection of payment statuses that are considered terminal states in the payment lifecycle.
   * Terminal states indicate that no further transitions are possible, as the payment process has
   * reached its definitive conclusion.
   * <p>
   * This set includes the following statuses:
   * - SUCCEEDED: The payment has been successfully completed.
   * - REVERSED: The payment has been fully reversed.
   * - REVERSAL_FAILED: An attempted reversal of the payment has failed.
   * - FAILED: The payment process has failed and cannot proceed.
   * - CANCELLED: The payment has been canceled and will not be processed further.
   */
  private static final Set<PaymentStatus> TERMINAL_STATUSES = Set.of(
      PaymentStatus.SUCCEEDED,
      PaymentStatus.REVERSED,
      PaymentStatus.REVERSAL_FAILED,
      PaymentStatus.FAILED,
      PaymentStatus.CANCELLED);

  /**
   * Represents a precomputed immutable set of {@link PaymentStatus} states that are valid targets
   * for state transitions originating from the current state.
   *
   * <p>This set is determined by the canonical state machine rules and prohibits any
   * runtime modifications to ensure consistency and immutability.
   */
  private Set<PaymentStatus> allowedTargets = Set.of();

  static {
    PREPARING.allow(AWAITING_INPUT, AWAITING_AMOUNT, READY, FAILED);
    AWAITING_INPUT.allow(READY, FAILED, AWAITING_AMOUNT, EXPIRED, CANCELLED);
    AWAITING_AMOUNT.allow(AWAITING_INPUT, READY, FAILED, EXPIRED, CANCELLED);
    READY.allow(AWAITING_INPUT, AWAITING_AMOUNT, INITIATING, EXPIRED, CANCELLED);
    INITIATING.allow(AWAITING_INPUT, AWAITING_AMOUNT, PENDING, SUCCEEDED, FAILED, REVERSED, CANCELLED);
    PENDING.allow(AWAITING_INPUT, AWAITING_AMOUNT, SUCCEEDED, FAILED, REVERSED, CANCELLED);
    SUCCEEDED.allow(REVERSING, REVERSED);
    REVERSING.allow(REVERSED, REVERSAL_FAILED);
    REVERSAL_FAILED.allow(REVERSING);

    // Initialize the allowed sources map at class initialization time.
    Map<PaymentStatus, Set<PaymentStatus>> mutable = new EnumMap<>(PaymentStatus.class);
    for (PaymentStatus source : values()) {
      for (PaymentStatus target : source.allowedTargets) {
        mutable.computeIfAbsent(target, k -> EnumSet.noneOf(PaymentStatus.class)).add(source);
      }
    }
    mutable.replaceAll((k, v) -> Collections.unmodifiableSet(v));
    ALLOWED_SOURCES = Collections.unmodifiableMap(mutable);


  }

  private void allow(PaymentStatus... targets) {
    allowedTargets = EnumSet.copyOf(Set.of(targets));
  }

  /**
   * Returns {@code true} if transitioning from this state to {@code next} is permitted
   * by the canonical state machine.
   *
   * @param next the target state to transition into
   * @return {@code true} when the transition is allowed
   */
  public boolean isTransitionAllowed(PaymentStatus next) {
    return allowedTargets.contains(next);
  }

  /**
   * Determines if the current payment status is terminal.
   * A terminal status indicates that no further transitions are possible
   * for this payment status in the state machine.
   *
   * @return {@code true} if the current status is terminal, {@code false} otherwise
   */
  public boolean isTerminal() {
    return TERMINAL_STATUSES.contains(this);
  }

  /**
   * Returns the set of states that are allowed to transition into {@code target}.
   * The returned set is precomputed at class initialization time.
   *
   * @param target the destination state
   * @return immutable set of source states that can transition into {@code target}
   */
  public static Set<PaymentStatus> getAllowedSources(PaymentStatus target) {
    return ALLOWED_SOURCES.getOrDefault(target, Set.of());
  }
}
