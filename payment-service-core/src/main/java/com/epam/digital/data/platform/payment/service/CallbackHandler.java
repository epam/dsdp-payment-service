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

package com.epam.digital.data.platform.payment.service;

import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.repository.PaymentEntityRepository;
import com.epam.digital.data.platform.starter.kafka.config.properties.KafkaProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
// TODO metrics and auditing and security check (as callback endpoint is not secured by the access token)
public class CallbackHandler {

  private final PaymentEntityRepository repository;
  private final Map<String, PaymentProviderAdapter> paymentProviderAdapters;
  private final KafkaTemplate<String, Object> kafkaTemplate;
  private final KafkaProperties kafkaProperties;

  public void handleCallback(String paymentId, JsonNode request) {
    log.info("Received callback for paymentId: {}", paymentId);
    var payment = repository.findByPaymentId(paymentId);
    var paymentProvider = payment.getProvider();
    var adapter = paymentProviderAdapters.get(paymentProvider);
    var paymentProviderDataDto = adapter.mapCallbackRequestToProviderDataDto(paymentId, request);
    var paymentUpdateEvent = kafkaPaymentUpdateEvent(paymentProviderDataDto, payment, LocalDateTime.now());

    log.debug("Sending payment update event for paymentId: {}", paymentId);
    var result = kafkaTemplate.send(kafkaProperties.getTopics().get("payment-provider-events-topic"),
        paymentId, paymentUpdateEvent);
    result.whenComplete((unused, throwable) -> {
      if (throwable != null) {
        log.error("Failed to send payment update event for paymentId: {}", paymentId, throwable);
      } else {
        log.info("Payment update event sent for paymentId: {}", paymentId);
      }
    });
  }

  private KafkaPaymentUpdateEvent kafkaPaymentUpdateEvent(
      PaymentProviderDataDto actualProviderDataDto,
      PaymentEntity payment,
      LocalDateTime now) {
    return KafkaPaymentUpdateEvent.builder()
        .eventId(UUID.randomUUID().toString())
        .paymentId(payment.getPaymentId())
        .provider(payment.getProvider())
        .providerData(actualProviderDataDto)
        .source(KafkaPaymentUpdateEvent.Source.CALLBACK)
        .reconciliationClaimId(null)
        .observedAt(now)
        .correlationId(MDC.get("traceId"))
        .build();
  }

}
