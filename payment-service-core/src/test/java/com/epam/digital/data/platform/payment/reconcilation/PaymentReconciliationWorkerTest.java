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

package com.epam.digital.data.platform.payment.reconcilation;

import com.epam.digital.data.platform.payment.config.PaymentConfigurationProperties;
import com.epam.digital.data.platform.payment.exception.PaymentProviderException;
import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.repository.PaymentEntityRepository;
import com.epam.digital.data.platform.payment.service.PaymentProviderAdapter;
import com.epam.digital.data.platform.payment.service.ReconciliationService;
import com.epam.digital.data.platform.starter.kafka.config.properties.KafkaProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentReconciliationWorkerTest {

  private static final String PAYMENT_ID = "pay-001";
  private static final String PROVIDER = "test-provider";
  private static final String CLAIM_ID = "claim-xyz";
  private static final String TOPIC = "payment-provider-events-topic";

  @Mock
  private PaymentEntityRepository paymentRepository;
  @Mock
  private PaymentProviderAdapter adapter;
  @Mock
  private KafkaTemplate<String, Object> kafkaTemplate;
  @Mock
  private PaymentProviderDataDto providerData;
  @Mock
  private ReconciliationService reconciliationService;

  private PaymentConfigurationProperties paymentConfigurationProperties;

  private PaymentReconciliationWorker worker;

  @BeforeEach
  void setUp() {
    var reconciliationConfig = new PaymentConfigurationProperties.Reconciliation(
        "0 * * * * *",
        Duration.ofMinutes(5),
        java.util.List.of(),
        new PaymentConfigurationProperties.Reconciliation.Backoff(
            Duration.ofSeconds(10), 2, Duration.ofMinutes(10), Duration.ofSeconds(1))
    );
    paymentConfigurationProperties = new PaymentConfigurationProperties(
        "client-1", Duration.ofHours(1), reconciliationConfig,
        new PaymentConfigurationProperties.TaskHandler(Duration.ofMinutes(5)));

    KafkaProperties kafkaProperties = new KafkaProperties();
    kafkaProperties.setTopics(Map.of(TOPIC, TOPIC));


    worker = new PaymentReconciliationWorker(
        paymentRepository,
        Map.of(PROVIDER, adapter),
        kafkaTemplate,
        paymentConfigurationProperties,
        reconciliationService,
        kafkaProperties
    );
  }

  // -------------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------------

  private PaymentEntity paymentWithClaimId(String claimId) {
    return paymentWithClaimIdAndAttempts(claimId, 0);
  }

  private PaymentEntity paymentWithClaimIdAndAttempts(String claimId, int attempts) {
    return PaymentEntity.builder()
        .paymentId(PAYMENT_ID)
        .provider(PROVIDER)
        .reconciliation(PaymentEntity.Reconciliation.builder()
            .claimId(claimId)
            .attempts(attempts)
            .build())
        .build();
  }

  // =========================================================================
  // reconcilePayments — lease loop
  // =========================================================================

  @Nested
  class ReconcileLoop {

    @Test
    void shouldDoNothing_whenNoPaymentsDue() {
      when(paymentRepository.findAndModifyWithLease(any(), any(), any())).thenReturn(null);

      worker.reconcilePayments();

      verify(paymentRepository).findAndModifyWithLease(any(), any(), any());
      verify(kafkaTemplate, never()).send(any(), any(), any());
    }

    @Test
    void shouldProcessSinglePayment_whenOnePaymentDue() {
      var payment = paymentWithClaimId(CLAIM_ID);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenReturn(providerData);

      worker.reconcilePayments();

      verify(kafkaTemplate).send(eq(TOPIC), eq(PAYMENT_ID), any(KafkaPaymentUpdateEvent.class));
    }

    @Test
    void shouldProcessMultiplePayments_whenSeveralPaymentsDue() {
      var payment1 = paymentWithClaimId("claim-1");
      var payment2 = paymentWithClaimId("claim-2");
      var payment3 = paymentWithClaimId("claim-3");
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment1)
          .thenReturn(payment2)
          .thenReturn(payment3)
          .thenReturn(null);
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenReturn(providerData);

      worker.reconcilePayments();

      verify(kafkaTemplate, times(3)).send(eq(TOPIC), eq(PAYMENT_ID), any(KafkaPaymentUpdateEvent.class));
    }

    @Test
    void shouldClaimLeaseWithCorrectDuration() {
      when(paymentRepository.findAndModifyWithLease(any(), any(), any())).thenReturn(null);

      var before = LocalDateTime.now();
      worker.reconcilePayments();
      var after = LocalDateTime.now();

      var nowCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
      var claimedUntilCaptor = ArgumentCaptor.forClass(LocalDateTime.class);
      verify(paymentRepository).findAndModifyWithLease(nowCaptor.capture(), any(), claimedUntilCaptor.capture());

      var capturedNow = nowCaptor.getValue();
      var capturedClaimedUntil = claimedUntilCaptor.getValue();
      assertThat(capturedNow).isBetween(before, after);
      assertThat(capturedClaimedUntil)
          .isAfterOrEqualTo(capturedNow.plus(paymentConfigurationProperties.reconciliation().leaseDuration()))
          .isBeforeOrEqualTo(after.plus(paymentConfigurationProperties.reconciliation().leaseDuration()));
    }

    @Test
    void shouldUseTheSameClaimIdForAllPaymentsInOneTick() {
      var payment1 = paymentWithClaimId(CLAIM_ID);
      var payment2 = paymentWithClaimId(CLAIM_ID);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment1)
          .thenReturn(payment2)
          .thenReturn(null);
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenReturn(providerData);

      worker.reconcilePayments();

      var eventCaptor = ArgumentCaptor.forClass(KafkaPaymentUpdateEvent.class);
      verify(kafkaTemplate, times(2)).send(any(), any(), eventCaptor.capture());
      var claimIds = eventCaptor.getAllValues().stream()
          .map(KafkaPaymentUpdateEvent::getReconciliationClaimId)
          .toList();
      assertThat(claimIds).allMatch(id -> id != null && id.equals(claimIds.getFirst()));
    }
  }

  // =========================================================================
  // processPayment — happy path
  // =========================================================================

  @Nested
  class ProcessPaymentHappyPath {

    @Test
    void shouldPublishKafkaEvent_withCorrectPayload() {
      var payment = paymentWithClaimId(CLAIM_ID);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenReturn(providerData);

      worker.reconcilePayments();

      var eventCaptor = ArgumentCaptor.forClass(KafkaPaymentUpdateEvent.class);
      verify(kafkaTemplate).send(eq(TOPIC), eq(PAYMENT_ID), eventCaptor.capture());

      var event = eventCaptor.getValue();
      assertThat(event.getPaymentId()).isEqualTo(PAYMENT_ID);
      assertThat(event.getProvider()).isEqualTo(PROVIDER);
      assertThat(event.getProviderData()).isSameAs(providerData);
      assertThat(event.getSource()).isEqualTo(KafkaPaymentUpdateEvent.Source.RECONCILIATION);
      assertThat(event.getReconciliationClaimId()).isEqualTo(CLAIM_ID);
      assertThat(event.getEventId()).isNotBlank();
      assertThat(event.getObservedAt()).isNotNull();
    }

    @Test
    void shouldCallGetCurrentPaymentProviderData_withPaymentId() {
      var payment = paymentWithClaimId(CLAIM_ID);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenReturn(providerData);

      worker.reconcilePayments();

      verify(adapter).getCurrentPaymentProviderData(PAYMENT_ID);
    }
  }

  // =========================================================================
  // processPayment — PaymentProviderException handling with backoff
  // =========================================================================

  @Nested
  class ProcessPaymentProviderExceptionWithBackoff {

    @Test
    void shouldApplyExponentialBackoff_whenTransient5xxError_firstAttempt() {
      var payment = paymentWithClaimIdAndAttempts(CLAIM_ID, 0);
      var nextAt = LocalDateTime.now().plusSeconds(10);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);

      var transientException = new PaymentProviderException(
          HttpStatus.SERVICE_UNAVAILABLE.value(), "SERVICE_UNAVAILABLE", "Service unavailable");
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenThrow(transientException);
      when(reconciliationService.nextAtWithBackoff(0)).thenReturn(nextAt);

      worker.reconcilePayments();

      verify(reconciliationService).nextAtWithBackoff(0);
      verify(kafkaTemplate, never()).send(any(), any(), any());

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentRepository).findAndModify(queryCaptor.capture(), updateCaptor.capture());

      var updateDoc = updateCaptor.getValue().getUpdateObject();
      assertThat(updateDoc.toString()).contains("reconciliation.nextAt");
      assertThat(updateDoc.toString()).contains("reconciliation.attempts");
    }

    @Test
    void shouldApplyExponentialBackoff_whenTransient5xxError_secondAttempt() {
      var payment = paymentWithClaimIdAndAttempts(CLAIM_ID, 1);
      var nextAt = LocalDateTime.now().plusSeconds(20);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);

      var transientException = new PaymentProviderException(
          HttpStatus.BAD_GATEWAY.value(), "BAD_GATEWAY", "Bad gateway");
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenThrow(transientException);
      when(reconciliationService.nextAtWithBackoff(1)).thenReturn(nextAt);

      worker.reconcilePayments();

      verify(reconciliationService).nextAtWithBackoff(1);
      verify(kafkaTemplate, never()).send(any(), any(), any());
    }

    @Test
    void shouldApplyExponentialBackoff_whenTransient5xxError_multipleAttempts() {
      var payment = paymentWithClaimIdAndAttempts(CLAIM_ID, 5);
      var nextAt = LocalDateTime.now().plusMinutes(5);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);

      var transientException = new PaymentProviderException(
          HttpStatus.INTERNAL_SERVER_ERROR.value(), "INTERNAL_ERROR", "Internal error");
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenThrow(transientException);
      when(reconciliationService.nextAtWithBackoff(5)).thenReturn(nextAt);

      worker.reconcilePayments();

      verify(reconciliationService).nextAtWithBackoff(5);
    }

    @Test
    void shouldIncrementAttempts_whenTransient5xxError() {
      var payment = paymentWithClaimIdAndAttempts(CLAIM_ID, 2);
      var nextAt = LocalDateTime.now().plusSeconds(40);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);

      var transientException = new PaymentProviderException(
          HttpStatus.GATEWAY_TIMEOUT.value(), "GATEWAY_TIMEOUT", "Gateway timeout");
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID)).thenThrow(transientException);
      when(reconciliationService.nextAtWithBackoff(2)).thenReturn(nextAt);

      worker.reconcilePayments();

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentRepository).findAndModify(any(Query.class), updateCaptor.capture());

      var updateDoc = updateCaptor.getValue().getUpdateObject();
      assertThat(updateDoc.toString()).contains("reconciliation.attempts");
    }

    @ParameterizedTest
    @MethodSource("parameters5xxErrors")
    void shouldHandleAllStandard5xxErrors(String status, String code, String message) {
      var payment = paymentWithClaimIdAndAttempts(CLAIM_ID, 0);
      var nextAt = LocalDateTime.now().plusSeconds(10);

      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID))
          .thenThrow(new PaymentProviderException(Integer.parseInt(status), code, message));
      when(reconciliationService.nextAtWithBackoff(0)).thenReturn(nextAt);

      worker.reconcilePayments();
      verify(reconciliationService, times(1)).nextAtWithBackoff(0);
    }

    private static String[][] parameters5xxErrors() {
      return new String[][] {
          {"500", "INTERNAL_ERROR", "Internal error"},
          {"502", "BAD_GATEWAY", "Bad gateway"},
          {"503", "SERVICE_UNAVAILABLE", "Service unavailable"},
          {"504", "GATEWAY_TIMEOUT", "Gateway timeout"}
      };
    }

    @Test
    void shouldContinueProcessingOtherPayments_after5xxError() {
      var failingPayment = paymentWithClaimIdAndAttempts("claim-fail", 0);
      var okPayment = paymentWithClaimId("claim-ok");
      var nextAt = LocalDateTime.now().plusSeconds(10);

      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(failingPayment)
          .thenReturn(okPayment)
          .thenReturn(null);

      var transientException = new PaymentProviderException(
          HttpStatus.SERVICE_UNAVAILABLE.value(), "SERVICE_UNAVAILABLE", "Service unavailable");
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID))
          .thenThrow(transientException)
          .thenReturn(providerData);
      when(reconciliationService.nextAtWithBackoff(0)).thenReturn(nextAt);

      worker.reconcilePayments();

      verify(reconciliationService).nextAtWithBackoff(0);
      // Only the second payment produces a Kafka event
      verify(kafkaTemplate, times(1)).send(any(), any(), any());
    }

    @Test
    void shouldNotThrow_whenProviderThrows5xxForEveryPayment() {
      var payment = paymentWithClaimIdAndAttempts(CLAIM_ID, 0);
      var nextAt = LocalDateTime.now().plusSeconds(10);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);
      when(reconciliationService.nextAtWithBackoff(0)).thenReturn(nextAt);
      doThrow(new PaymentProviderException(HttpStatus.SERVICE_UNAVAILABLE.value(),
          "SERVICE_UNAVAILABLE", "Service unavailable"))
          .when(adapter).getCurrentPaymentProviderData(PAYMENT_ID);

      // Must not propagate the exception — reconciliation loop should complete normally
      worker.reconcilePayments();

      verify(kafkaTemplate, never()).send(any(), any(), any());
      verify(reconciliationService).nextAtWithBackoff(0);
    }
  }

  // =========================================================================
  // processPayment — 4xx errors (unrecoverable)
  // =========================================================================

  @Nested
  class ProcessPaymentProviderException4xx {

    @Test
    void shouldSkipKafkaPublish_andContinueLoop_whenUnrecoverableProviderError() {
      var failingPayment = paymentWithClaimId("claim-fail");
      var okPayment = paymentWithClaimId("claim-ok");
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(failingPayment)
          .thenReturn(okPayment)
          .thenReturn(null);

      var unrecoverableException = new PaymentProviderException(
          HttpStatus.NOT_FOUND.value(), "NOT_FOUND", "Not found at provider");
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID))
          .thenThrow(unrecoverableException)
          .thenReturn(providerData);

      worker.reconcilePayments();

      verify(kafkaTemplate, times(1)).send(any(), any(), any());
      verify(reconciliationService, never()).nextAtWithBackoff(any(Integer.class));
    }

    @Test
    void shouldNotThrow_whenProviderThrows4xxForEveryPayment() {
      var payment = paymentWithClaimId(CLAIM_ID);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);
      doThrow(new PaymentProviderException(HttpStatus.BAD_REQUEST.value(),
          "BAD_REQUEST", "Bad request at provider"))
          .when(adapter).getCurrentPaymentProviderData(PAYMENT_ID);

      worker.reconcilePayments();

      verify(kafkaTemplate, never()).send(any(), any(), any());
      verify(reconciliationService, never()).nextAtWithBackoff(any(Integer.class));
    }

    @Test
    void shouldClearNextAt_when4xxError() {
      var payment = paymentWithClaimId(CLAIM_ID);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID))
          .thenThrow(new PaymentProviderException(400, "BAD_REQUEST", "Bad request"));

      worker.reconcilePayments();

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentRepository).findAndModify(queryCaptor.capture(), updateCaptor.capture());

      var updateDoc = updateCaptor.getValue().getUpdateObject();
      assertThat(updateDoc.toString()).contains("reconciliation.nextAt");
    }
  }

  // =========================================================================
  // processPayment — RuntimeException handling
  // =========================================================================

  @Nested
  class RuntimeExceptionTests {

    @Test
    void shouldSkipKafkaPublish_andContinueLoop_whenRuntimeException() {
      var failingPayment = paymentWithClaimId("claim-fail");
      var okPayment = paymentWithClaimId("claim-ok");
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(failingPayment)
          .thenReturn(okPayment)
          .thenReturn(null);

      var transientException = new RuntimeException("Transient error");
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID))
          .thenThrow(transientException)
          .thenReturn(providerData);

      worker.reconcilePayments();

      // Only the second payment produces a Kafka event
      verify(kafkaTemplate, times(1)).send(any(), any(), any());
      verify(paymentRepository, times(1)).findAndModify(any(), any());
      verify(reconciliationService, never()).nextAtWithBackoff(any(Integer.class));
    }

    @Test
    void shouldClearNextAt_whenRuntimeException() {
      var payment = paymentWithClaimId(CLAIM_ID);
      when(paymentRepository.findAndModifyWithLease(any(), any(), any()))
          .thenReturn(payment)
          .thenReturn(null);
      when(adapter.getCurrentPaymentProviderData(PAYMENT_ID))
          .thenThrow(new RuntimeException("Unexpected error"));

      worker.reconcilePayments();

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentRepository).findAndModify(queryCaptor.capture(), updateCaptor.capture());

      var updateDoc = updateCaptor.getValue().getUpdateObject();
      assertThat(updateDoc.toString()).contains("reconciliation.nextAt");
    }
  }
}