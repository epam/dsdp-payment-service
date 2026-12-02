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

/**
 * Represents an exception thrown when a payment operation has expired.
 * <p>
 * This exception is used to indicate that the payment process could not
 * be completed because the payment validity period has elapsed. It is
 * typically used to notify callers or handlers of the expiration status
 * of a payment during its lifecycle.
 */
public class PaymentExpiredException extends RuntimeException {
  public PaymentExpiredException(String message) {
    super(message);
  }
}
