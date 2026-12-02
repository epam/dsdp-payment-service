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

package com.epam.digital.data.platform.payment.validation;

import com.epam.digital.data.platform.payment.service.PaymentProviderAdapter;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import lombok.RequiredArgsConstructor;

import java.util.Map;

/**
 * Validates that a provider value is a key present in the registered
 * {@code paymentProviderAdapters} map.
 *
 * <p>Spring injects this validator as a bean, so the adapters map is available
 * at validation time without any static state or application-context lookups.
 */
@RequiredArgsConstructor
public class ValidProviderValidator implements ConstraintValidator<ValidProvider, String> {

  private final Map<String, PaymentProviderAdapter> paymentProviderAdapters;

  @Override
  public boolean isValid(String value, ConstraintValidatorContext context) {
    return paymentProviderAdapters.containsKey(value);
  }
}
