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

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Validates that the annotated {@link String} value corresponds to a registered
 * payment provider — i.e., it is a key present in the {@code paymentProviderAdapters} map.
 *
 * <p>The set of valid values is resolved at runtime from the Spring application context,
 * so unknown or unconfigured providers are rejected with a 400 response before any
 * service logic is executed.
 */
@Documented
@Constraint(validatedBy = ValidProviderValidator.class)
@Target({ElementType.FIELD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
public @interface ValidProvider {

  String message() default "Unknown payment provider";

  Class<?>[] groups() default {};

  Class<? extends Payload>[] payload() default {};
}
