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

import lombok.Builder;
import lombok.Data;

import java.util.Map;

/**
 * Input passed to {@link com.epam.digital.data.platform.payment.service.PaymentProviderAdapter#preparePayment}
 * when initiating the payment preparation flow with a provider.
 *
 * <p>The adapter uses this DTO to contact the payment provider and determine the next step:
 * either return the payment amount directly or request additional input from the user
 * (e.g., card selection, installment plan, confirmation).
 */
@Data
@Builder
public class PaymentProviderPaymentDto {

  /**
   * Unique identifier of the payment being prepared.
   */
  private String paymentId;

  /**
   * Name of the payment provider handling this payment (e.g. {@code "stub"}, {@code "liqpay"}).
   */
  private String provider;

  /**
   * Identifier of the service on behalf of which the payment is being made.
   * Passed to the provider to associate the payment with the originating service.
   */
  private String serviceId;

  /**
   * A map used to store additional, provider-specific input data required during the payment preparation flow.
   * <p>
   * This field enables the support of custom properties that may not be explicitly defined in the DTO.
   * These properties can be used by the payment provider to handle additional configuration or input
   * during the interaction, such as metadata, custom attributes, or dynamic parameters.
   * <p>
   * Key: A string representing the name of the property, typically relevant to the provider's API or logic.
   * Value: An object representing the value of the property, allowing flexibility in data representation.
   */
  private Map<String, Object> additionalProperties;
}
