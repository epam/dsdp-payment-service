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

package com.epam.digital.data.platform.payment.exception;

import com.epam.digital.data.platform.payment.model.PaymentStatus;
import lombok.Getter;

/**
 * Represents an exception thrown when a payment conflict occurs.
 * <p>
 * This exception indicates that there is a conflict related to a payment
 * operation, such as inconsistencies or violations of business rules
 * during payment processing. It is used to inform the caller about issues
 * that prevent the successful completion of a payment operation.
 */
@Getter
public class PaymentConflictException extends RuntimeException {

  private final PaymentStatus targetStatus;

  public PaymentConflictException(PaymentStatus targetStatus) {
    this(targetStatus, "Payment status transition to " + targetStatus + " is not allowed");
  }

  public PaymentConflictException(PaymentStatus targetStatus, String message) {
    super(message);
    this.targetStatus = targetStatus;
  }

  public PaymentConflictException(String message) {
    this(null, message);
  }
}
