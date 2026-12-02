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
 * Represents an exception thrown when saving a card operation is not supported.
 * <p>
 * This exception is intended to signal that the current payment provider does not
 * support the functionality for saving card details. It typically occurs when a caller
 * attempts to use card-saving functionality in a context where it is not implemented
 * or allowed.
 * <p>
 * Use this exception to notify the caller about the lack of support for saving card
 * operations within the current payment provider adapter.
 */
public class SavingCardNotSupportedException extends UnsupportedOperationException {
  public SavingCardNotSupportedException(String message) {
    super(message);
  }
}
