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
 * Represents a general exception related to payment provider operations.
 * This exception is thrown when an error occurs during communication or interaction
 * with a payment provider.
 * <p>
 * The exception includes an HTTP status code and a specific error code to provide
 * additional details about the failure.
 */
@Getter
public class PaymentProviderException extends RuntimeException {

  /**
   * Represents the HTTP status code associated with the error encountered while
   * interacting with a payment provider. This status code provides information
   * about the type of error encountered, as defined by HTTP response standards.
   */
  private final int httpStatusCode;
  /**
   * Represents a specific error code associated with an operation involving a payment provider.
   * This code provides additional details about the nature of the error encountered beyond
   * the HTTP status code, enabling finer-grained error identification and handling.
   */
  private final String errorCode;

  public PaymentProviderException(int httpStatusCode, String errorCode, String message) {
    super(message);
    this.httpStatusCode = httpStatusCode;
    this.errorCode = errorCode;
  }
}
