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

import java.util.HashMap;
import java.util.Map;

/**
 * Data Transfer Object for initiating a payment.
 * <p>
 * This class encapsulates the data required for starting a payment process. It includes
 * the payment provider information and other supplemental properties that might be needed
 * for processing the payment.
 * <p>
 * Fields:
 * - `url`: The URL to which the payment request should be sent or processed.
 * - `paymentProviderDataDto`: A provider-specific data object carrying metadata and status
 * information from the payment provider. This object is not passed to the user.
 * - `additionalProperties`: A map containing additional key-value pairs that can be used to
 * pass optional or custom attributes related to the payment initialization. These properties
 * are passed to user response.
 */
@Data
@Builder
public class InitiatePaymentDto {

  private String url;
  private String transactionId;

  private PaymentProviderDataDto paymentProviderDataDto;

  @Builder.Default
  private Map<String, Object> additionalProperties = new HashMap<>();
}
