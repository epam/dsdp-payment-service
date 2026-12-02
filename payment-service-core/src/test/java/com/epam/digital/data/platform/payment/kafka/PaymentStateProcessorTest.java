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

package com.epam.digital.data.platform.payment.kafka;

import com.epam.digital.data.platform.payment.model.CardEntity;
import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.model.PaymentAmountDto;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.ReceiptEntity;
import com.epam.digital.data.platform.payment.repository.PaymentEntityRepository;
import com.epam.digital.data.platform.payment.repository.ReceiptEntityRepository;
import com.epam.digital.data.platform.payment.audit.PaymentAuditFacade;
import com.epam.digital.data.platform.payment.service.PaymentProviderAdapter;
import com.epam.digital.data.platform.payment.service.ReconciliationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentStateProcessorTest {

  private static final String PAYMENT_ID = "pay-001";
  private static final String PROVIDER = "test-provider";
  private static final String CLAIM_ID = "claim-abc";

  @Mock
  private PaymentProviderAdapter adapter;
  @Mock
  private PaymentEntityRepository paymentRepository;
  @Mock
  private ReceiptEntityRepository receiptRepository;
  @Mock
  private ReconciliationService reconciliationService;
  @Mock
  private PaymentAuditFacade auditFacade;
  @Mock
  private PaymentProviderDataDto providerData;

  private PaymentStateProcessor processor;

  @BeforeEach
  void setUp() {
    processor = new PaymentStateProcessor(
        Map.of(PROVIDER, adapter),
        paymentRepository,
        receiptRepository,
        reconciliationService,
        auditFacade
    );
  }

  // -------------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------------

  private KafkaPaymentUpdateEvent eventWithSource(KafkaPaymentUpdateEvent.Source source) {
    return KafkaPaymentUpdateEvent.builder()
        .paymentId(PAYMENT_ID)
        .provider(PROVIDER)
        .providerData(providerData)
        .reconciliationClaimId(CLAIM_ID)
        .source(source)
        .build();
  }

  private KafkaPaymentUpdateEvent reconciliationEvent() {
    return eventWithSource(KafkaPaymentUpdateEvent.Source.RECONCILIATION);
  }

  private KafkaPaymentUpdateEvent callbackEvent() {
    return eventWithSource(KafkaPaymentUpdateEvent.Source.CALLBACK);
  }

  private PaymentEntity paymentWith(PaymentStatus status) {
    return PaymentEntity.builder()
        .paymentId(PAYMENT_ID)
        .provider(PROVIDER)
        .status(status)
        .createdAt(LocalDateTime.now().minusMinutes(5))
        .reconciliation(PaymentEntity.Reconciliation.builder()
            .claimId(CLAIM_ID)
            .claimedUntil(LocalDateTime.now().plusMinutes(10))
            .build())
        .build();
  }

  private PaymentEntity paymentWithNoLease(PaymentStatus status) {
    return PaymentEntity.builder()
        .paymentId(PAYMENT_ID)
        .provider(PROVIDER)
        .status(status)
        .createdAt(LocalDateTime.now().minusMinutes(5))
        .reconciliation(PaymentEntity.Reconciliation.builder()
            .build())
        .build();
  }

  // =========================================================================
  // Case 1: Idempotent update — target == current
  // =========================================================================

  @Nested
  class IdempotentUpdate {

    @Test
    void shouldRescheduleReconciliation_whenStatusUnchanged_andSourceIsReconciliation() {
      var payment = paymentWith(PaymentStatus.PENDING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(reconciliationService.nextAt(any())).thenReturn(LocalDateTime.now().plusMinutes(1));

      processor.process(reconciliationEvent());

      verify(paymentRepository).findAndModifyReconciliation(eq(PAYMENT_ID), eq(CLAIM_ID), any(Update.class));
      verify(paymentRepository, never()).findAndModify(any(Query.class), any(Update.class));
    }

    @Test
    void shouldRescheduleReconciliation_whenStatusUnchanged_andCallbackSourceWithNoActiveLease() {
      var payment = paymentWithNoLease(PaymentStatus.PENDING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(reconciliationService.nextAt(any())).thenReturn(LocalDateTime.now().plusMinutes(1));

      processor.process(callbackEvent());

      verify(paymentRepository).findAndModifyReconciliation(eq(PAYMENT_ID), eq(CLAIM_ID), any(Update.class));
    }

    @Test
    void shouldNotRescheduleReconciliation_whenStatusUnchanged_andCallbackSourceWithActiveLease() {
      // Active lease: claimedUntil is in the future, AND claimId is set (belongs to another worker)
      var differentClaimId = "other-worker-claim";
      var payment = PaymentEntity.builder()
          .paymentId(PAYMENT_ID)
          .provider(PROVIDER)
          .status(PaymentStatus.PENDING)
          .createdAt(LocalDateTime.now().minusMinutes(5))
          .reconciliation(PaymentEntity.Reconciliation.builder()
              .claimId(differentClaimId)
              .claimedUntil(LocalDateTime.now().plusMinutes(10))
              .build())
          .build();
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);

      processor.process(callbackEvent());

      verify(paymentRepository, never()).findAndModifyReconciliation(any(), any(), any());
      verify(paymentRepository, never()).findAndModify(any(Query.class), any(Update.class));
    }

    @Test
    void shouldNotRescheduleReconciliation_whenStatusIsTerminalAndUnchanged() {
      var payment = paymentWith(PaymentStatus.SUCCEEDED);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.SUCCEEDED);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);

      processor.process(reconciliationEvent());

      verify(paymentRepository, never()).findAndModifyReconciliation(any(), any(), any());
      verify(paymentRepository, never()).findAndModify(any(Query.class), any(Update.class));
    }

    @Test
    void shouldPassClaimIdToFindAndModifyReconciliation_forReconciliationSource() {
      var payment = paymentWithNoLease(PaymentStatus.INITIATING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.INITIATING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(reconciliationService.nextAt(any())).thenReturn(LocalDateTime.now().plusSeconds(30));

      processor.process(reconciliationEvent());

      verify(paymentRepository).findAndModifyReconciliation(eq(PAYMENT_ID), eq(CLAIM_ID), any());
    }

    @Test
    void shouldRescheduleReconciliation_whenCallbackSourceAndLeaseIsExpired() {
      var payment = PaymentEntity.builder()
          .paymentId(PAYMENT_ID)
          .provider(PROVIDER)
          .status(PaymentStatus.PENDING)
          .createdAt(LocalDateTime.now().minusMinutes(5))
          .reconciliation(PaymentEntity.Reconciliation.builder()
              .claimId("some-other-claim")
              .claimedUntil(LocalDateTime.now().minusMinutes(1))
              .build())
          .build();
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(reconciliationService.nextAt(any())).thenReturn(LocalDateTime.now().plusMinutes(1));

      processor.process(callbackEvent());

      verify(paymentRepository).findAndModifyReconciliation(eq(PAYMENT_ID), eq(CLAIM_ID), any(Update.class));
    }
  }

  // =========================================================================
  // Case 2: Allowed transition
  // =========================================================================

  @Nested
  class AllowedTransition {

    @Test
    void shouldApplyTransitionWithLeaseGuard_whenClaimIdMatches() {
      var payment = paymentWith(PaymentStatus.INITIATING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      // Simulate claimId match — repository returns a non-null entity
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class)))
          .thenReturn(payment);

      processor.process(reconciliationEvent());

      verify(paymentRepository).findAndModify(any(Query.class), any(Update.class));
    }

    @Test
    void shouldClearReconciliationSchedule_whenTransitioningToTerminalStatus_andClaimIdMatches() {
      var payment = paymentWith(PaymentStatus.PENDING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.SUCCEEDED);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class)))
          .thenReturn(payment);

      when(adapter.getCardDetailsFromProviderData(providerData)).thenReturn(new CardEntity());

      processor.process(reconciliationEvent());

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentRepository).findAndModify(any(Query.class), updateCaptor.capture());

      var updateFields = updateCaptor.getValue().getUpdateObject();
      @SuppressWarnings("unchecked")
      var setFields = (java.util.Map<String, Object>) updateFields.get("$set");
      assertThat(setFields).containsEntry("reconciliation.nextAt", null)
          .containsEntry("reconciliation.claimId", null)
          .containsEntry("reconciliation.claimedUntil", null);
    }

    @Test
    void shouldReleaseLeaseAndReschedule_whenTransitioningToNonTerminalStatus_andClaimIdMatches() {
      var payment = paymentWith(PaymentStatus.INITIATING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class)))
          .thenReturn(payment);
      when(reconciliationService.nextAt(any())).thenReturn(LocalDateTime.now().plusMinutes(1));

      processor.process(reconciliationEvent());

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentRepository).findAndModify(any(Query.class), updateCaptor.capture());

      @SuppressWarnings("unchecked")
      var setFields = (java.util.Map<String, Object>) updateCaptor.getValue().getUpdateObject().get("$set");
      assertThat(setFields).containsEntry("reconciliation.claimId", null)
          .containsEntry("reconciliation.claimedUntil", null);
    }

    @Test
    void shouldApplyTerminalTransitionWithoutLeaseGuard_whenClaimIdMismatch_andStatusIsTerminal() {
      var payment = paymentWith(PaymentStatus.PENDING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.SUCCEEDED);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      // The first call (with claimId guard) returns null → mismatch
      // Second call (without a guard) proceeds normally
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class)))
          .thenReturn(null)
          .thenReturn(payment);

      when(adapter.getCardDetailsFromProviderData(providerData)).thenReturn(new CardEntity());

      processor.process(reconciliationEvent());

      // findAndModify called twice: once with guard, once without
      verify(paymentRepository, org.mockito.Mockito.times(2))
          .findAndModify(any(Query.class), any(Update.class));
    }

    @Test
    void shouldNotApplyTransition_whenClaimIdMismatch_andStatusIsNotTerminal() {
      var payment = paymentWith(PaymentStatus.INITIATING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      // claimId mismatch
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class))).thenReturn(null);

      processor.process(reconciliationEvent());

      // Only one attempt (with guard); no fallback for non-terminal target
      verify(paymentRepository, org.mockito.Mockito.times(1))
          .findAndModify(any(Query.class), any(Update.class));
    }

    @Test
    void shouldSaveReceiptAndSetCardDetails_whenTransitioningToSucceeded() {
      var payment = paymentWith(PaymentStatus.PENDING);
      payment.setAmount(PaymentAmountDto.builder().build());
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.SUCCEEDED);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class)))
          .thenReturn(payment);

      var cardEntity = new CardEntity();
      cardEntity.setMaskedPan("****1234");

      when(adapter.getCardDetailsFromProviderData(providerData)).thenReturn(cardEntity);

      processor.process(reconciliationEvent());

      var receiptCaptor = ArgumentCaptor.forClass(ReceiptEntity.class);
      verify(receiptRepository).save(receiptCaptor.capture());

      var savedReceipt = receiptCaptor.getValue();
      assertThat(savedReceipt.getPaymentId()).isEqualTo(PAYMENT_ID);
      assertThat(savedReceipt.getProvider()).isEqualTo(PROVIDER);
      assertThat(savedReceipt.getProviderData()).isSameAs(providerData);

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentRepository).findAndModify(any(Query.class), updateCaptor.capture());
      @SuppressWarnings("unchecked")
      var setFields = (java.util.Map<String, Object>) updateCaptor.getValue().getUpdateObject().get("$set");
      assertThat(setFields).containsEntry("cardDetails", cardEntity);
    }

    @Test
    void shouldNotSaveReceipt_whenTransitioningToNonSucceededStatus() {
      var payment = paymentWith(PaymentStatus.INITIATING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.FAILED);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class)))
          .thenReturn(payment);

      processor.process(reconciliationEvent());

      verify(receiptRepository, never()).save(any());
    }

    @Test
    void shouldCallAuditStateChanged_whenTransitionAppliedWithLeaseGuard() {
      var payment = paymentWith(PaymentStatus.INITIATING);
      var event = reconciliationEvent();
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class))).thenReturn(payment);
      when(reconciliationService.nextAt(any())).thenReturn(LocalDateTime.now().plusMinutes(1));

      when(adapter.getProviderPaymentStatus(providerData)).thenReturn("pending");

      processor.process(event);

      verify(auditFacade).auditPaymentStateChanged(event, payment, PaymentStatus.INITIATING, PaymentStatus.PENDING, "SUCCESS", "pending");
    }

    @Test
    void shouldCallAuditPaymentCancelled_whenTransitioningToCancelled() {
      var payment = paymentWith(PaymentStatus.READY);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.CANCELLED);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class))).thenReturn(payment);

      processor.process(reconciliationEvent());

      verify(auditFacade).auditPaymentCancelled(payment, PaymentStatus.READY, "SUCCESS");
    }

    @Test
    void shouldCallAuditReceiptFailureAndRethrow_whenReceiptSaveFails() {
      var payment = paymentWith(PaymentStatus.PENDING);
      payment.setAmount(PaymentAmountDto.builder().build());
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.SUCCEEDED);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);

      when(adapter.getCardDetailsFromProviderData(providerData)).thenReturn(new CardEntity());
      doThrow(new RuntimeException("db failure")).when(receiptRepository).save(any(ReceiptEntity.class));

      var event = reconciliationEvent();
      assertThatThrownBy(() -> processor.process(event))
          .isInstanceOf(RuntimeException.class)
          .hasMessage("db failure");

      verify(auditFacade).auditReceiptIssued(any(ReceiptEntity.class), eq(payment), any(), eq("FAILURE"), isNull());
    }

    @Test
    void shouldCallAuditStateChanged_whenTerminalTransitionAppliedWithoutLeaseGuard() {
      var payment = paymentWith(PaymentStatus.PENDING);
      var event = reconciliationEvent();
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.FAILED);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class)))
          .thenReturn(null)
          .thenReturn(payment);

      processor.process(event);

      verify(auditFacade).auditPaymentStateChanged(event, payment, PaymentStatus.PENDING, PaymentStatus.FAILED, "SUCCESS", null);
    }

    @Test
    void shouldIncrementVersionInUpdate() {
      var payment = paymentWith(PaymentStatus.INITIATING);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);
      when(paymentRepository.findAndModify(any(Query.class), any(Update.class)))
          .thenReturn(payment);
      when(reconciliationService.nextAt(any())).thenReturn(LocalDateTime.now().plusSeconds(30));

      processor.process(reconciliationEvent());

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentRepository).findAndModify(any(Query.class), updateCaptor.capture());
      @SuppressWarnings("unchecked")
      var incFields = (java.util.Map<String, Object>) updateCaptor.getValue().getUpdateObject().get("$inc");
      assertThat(incFields).containsEntry("version", 1);
    }
  }

  // =========================================================================
  // Case 3: Illegal / stale transition — ignored entirely
  // =========================================================================

  @Nested
  class IllegalTransition {

    @Test
    void shouldIgnore_whenTransitionIsNotAllowed() {
      // SUCCEEDED -> INITIATING is not an allowed transition
      var payment = paymentWith(PaymentStatus.SUCCEEDED);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.INITIATING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);

      processor.process(reconciliationEvent());

      verify(paymentRepository, never()).findAndModify(any(Query.class), any(Update.class));
      verify(paymentRepository, never()).findAndModifyReconciliation(any(), any(), any());
      verify(receiptRepository, never()).save(any());
    }

    @Test
    void shouldIgnore_whenTransitionFromTerminalToUnrelatedStatus() {
      // FAILED -> PENDING is not an allowed transition
      var payment = paymentWith(PaymentStatus.FAILED);
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.PENDING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);

      processor.process(callbackEvent());

      verify(paymentRepository, never()).findAndModify(any(Query.class), any(Update.class));
      verify(paymentRepository, never()).findAndModifyReconciliation(any(), any(), any());
    }

    @Test
    void shouldCallAuditStateChangeRejected_whenTransitionIsIllegal() {
      // SUCCEEDED -> INITIATING is not an allowed transition
      var payment = paymentWith(PaymentStatus.SUCCEEDED);
      var event = reconciliationEvent();
      when(adapter.getPaymentStatusFromProviderData(providerData)).thenReturn(PaymentStatus.INITIATING);
      when(paymentRepository.findByPaymentId(PAYMENT_ID)).thenReturn(payment);

      processor.process(event);

      verify(auditFacade).auditPaymentStateChangeRejected(event, payment,
          PaymentStatus.SUCCEEDED, PaymentStatus.INITIATING, "ILLEGAL_TRANSITION", null);
    }
  }
}
