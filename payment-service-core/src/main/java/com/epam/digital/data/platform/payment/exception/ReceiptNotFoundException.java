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

import lombok.Getter;

/**
 * Represents an exception thrown when a payment operation cannot be found.
 * <p>
 * This exception is used to indicate that a requested payment entity does not exist
 * or could not be located. It is typically used in scenarios where operations
 * require the presence of a payment record, and its absence constitutes an
 * application error.
 */
@Getter
public class ReceiptNotFoundException extends RuntimeException {

  private final String paymentId;

  public ReceiptNotFoundException(String paymentId, String message) {
    super(message);
    this.paymentId = paymentId;
  }
}
