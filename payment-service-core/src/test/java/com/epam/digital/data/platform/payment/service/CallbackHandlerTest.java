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

import com.epam.digital.data.platform.payment.exception.PaymentNotFoundException;
import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.repository.PaymentEntityRepository;
import com.epam.digital.data.platform.starter.kafka.config.properties.KafkaProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.kafka.core.KafkaTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CallbackHandlerTest {

  private static final String PAYMENT_ID = "pay-001";
  private static final String PROVIDER = "test-provider";
  private static final String TOPIC = "payment-provider-events-topic";


  @Mock
  private PaymentEntityRepository repository;
  @Mock
  private PaymentProviderAdapter adapter;
  @Mock
  private KafkaTemplate<String, Object> kafkaTemplate;
  @Mock
  private PaymentProviderDataDto providerData;

  private KafkaProperties kafkaProperties;
  private CallbackHandler handler;

  @BeforeEach
  void setUp() {
    kafkaProperties = new KafkaProperties();
    kafkaProperties.setTopics(Map.of(TOPIC, TOPIC));


    handler = new CallbackHandler(
        repository,
        Map.of(PROVIDER, adapter),
        kafkaTemplate,
        kafkaProperties
    );
  }

  // =========================================================================
  // handleCallback — happy path
  // =========================================================================

  @Nested
  class HappyPath {

    @Test
    void shouldSendKafkaEvent_withCorrectPayload() {
      var payment = paymentEntity();
      var request = jsonNode();
      when(repository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(adapter.mapCallbackRequestToProviderDataDto(PAYMENT_ID, request)).thenReturn(providerData);
      when(kafkaTemplate.send(eq(TOPIC), eq(PAYMENT_ID), any()))
          .thenReturn(CompletableFuture.completedFuture(null));

      handler.handleCallback(PAYMENT_ID, request);

      var eventCaptor = ArgumentCaptor.forClass(KafkaPaymentUpdateEvent.class);
      verify(kafkaTemplate).send(eq(TOPIC), eq(PAYMENT_ID), eventCaptor.capture());

      var event = eventCaptor.getValue();
      assertThat(event.getPaymentId()).isEqualTo(PAYMENT_ID);
      assertThat(event.getProvider()).isEqualTo(PROVIDER);
      assertThat(event.getProviderData()).isSameAs(providerData);
      assertThat(event.getSource()).isEqualTo(KafkaPaymentUpdateEvent.Source.CALLBACK);
      assertThat(event.getReconciliationClaimId()).isNull();
      assertThat(event.getEventId()).isNotBlank();
      assertThat(event.getObservedAt()).isNotNull().isBeforeOrEqualTo(LocalDateTime.now());
    }

    @Test
    void shouldLookUpAdapterByProviderFromPayment() {
      var payment = paymentEntity();
      var request = jsonNode();
      when(repository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(adapter.mapCallbackRequestToProviderDataDto(PAYMENT_ID, request)).thenReturn(providerData);
      when(kafkaTemplate.send(any(), any(), any()))
          .thenReturn(CompletableFuture.completedFuture(null));

      handler.handleCallback(PAYMENT_ID, request);

      verify(adapter).mapCallbackRequestToProviderDataDto(PAYMENT_ID, request);
    }

    @Test
    void shouldFindPaymentByPaymentId() {
      var payment = paymentEntity();
      var request = jsonNode();
      when(repository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(adapter.mapCallbackRequestToProviderDataDto(any(), any())).thenReturn(providerData);
      when(kafkaTemplate.send(any(), any(), any()))
          .thenReturn(CompletableFuture.completedFuture(null));

      handler.handleCallback(PAYMENT_ID, request);

      verify(repository).findByPaymentId(PAYMENT_ID);
    }
  }

  // =========================================================================
  // handleCallback — Kafka send failure (logged, not propagated)
  // =========================================================================

  @Nested
  class KafkaSendFailure {

    @Test
    void shouldNotThrow_whenKafkaSendCompletesExceptionally() {
      var payment = paymentEntity();
      var request = jsonNode();
      when(repository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(adapter.mapCallbackRequestToProviderDataDto(any(), any())).thenReturn(providerData);
      when(kafkaTemplate.send(any(), any(), any()))
          .thenReturn(CompletableFuture.failedFuture(new RuntimeException("broker unavailable")));

      // Must not propagate — failure is only logged
      handler.handleCallback(PAYMENT_ID, request);

      verify(kafkaTemplate).send(any(), any(), any());
    }
  }

  // =========================================================================
  // handleCallback — PaymentNotFoundException propagates
  // =========================================================================

  @Nested
  class PaymentNotFound {

    @Test
    void shouldPropagateException_whenPaymentNotFound() {
      var request = jsonNode();
      when(repository.findByPaymentId(PAYMENT_ID))
          .thenThrow(new PaymentNotFoundException(PAYMENT_ID, "Payment not found"));

      assertThatThrownBy(() -> handler.handleCallback(PAYMENT_ID, request))
          .isInstanceOf(com.epam.digital.data.platform.payment.exception.PaymentNotFoundException.class);

      verify(kafkaTemplate, never()).send(any(), any(), any());
    }
  }

  // -------------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------------

  private PaymentEntity paymentEntity() {
    return PaymentEntity.builder()
        .paymentId(PAYMENT_ID)
        .provider(PROVIDER)
        .reconciliation(PaymentEntity.Reconciliation.builder().build())
        .build();
  }

  private JsonNode jsonNode() {
    return new ObjectMapper().createObjectNode();
  }
}
