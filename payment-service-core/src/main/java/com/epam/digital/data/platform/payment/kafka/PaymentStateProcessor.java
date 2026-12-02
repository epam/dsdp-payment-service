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

import com.epam.digital.data.platform.payment.audit.PaymentAuditFacade;
import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.ReceiptEntity;
import com.epam.digital.data.platform.payment.repository.PaymentEntityRepository;
import com.epam.digital.data.platform.payment.repository.ReceiptEntityRepository;
import com.epam.digital.data.platform.payment.service.PaymentProviderAdapter;
import com.epam.digital.data.platform.payment.service.ReconciliationService;
import com.epam.digital.data.platform.starter.audit.model.Status;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * Consumes {@code PROVIDER_STATUS_OBSERVED} events from Kafka and applies the canonical
 * payment state transition in MongoDB.
 *
 * <p>Three cases are handled after mapping the provider status to a canonical target:
 *
 * <ol>
 *   <li><b>target == current</b> — idempotent metadata update ({@code providerData}),
 *       then reschedule the reconciliation lease per source/claimId rules.</li>
 *   <li><b>allowed transition</b> — atomic status update, then handle the lease:
 *       <ul>
 *         <li>If the event's {@code reconciliationClaimId} matches the stored claimId,
 *             the lease is released/cleared as part of the same atomic write.</li>
 *         <li>If the claimId is stale, the financial transition is still applied,
 *             but the existing lease is left untouched.</li>
 *       </ul>
 *   </li>
 *   <li><b>illegal/stale transition</b> — ignored entirely; the reconciliation lease
 *       is not modified.</li>
 * </ol>
 *
 * <p>All MongoDB writes are atomic {@code findAndModify} operations; Kafka offsets are committed
 * only after a successful (or idempotently satisfied) writing.
 */
@Slf4j
@Component
@RequiredArgsConstructor
// TODO metrics and auditing
public class PaymentStateProcessor {

  private static final String PAYMENT_ID_FIELD = "paymentId";
  private static final String STATUS_FIELD = "status";
  private static final String CARD_DETAILS_FIELD = "cardDetails";
  private static final String CLAIM_ID_FIELD = "reconciliation.claimId";
  private static final String CLAIMED_UNTIL_FIELD = "reconciliation.claimedUntil";
  private static final String RECONCILIATION_NEXT_AT_FIELD = "reconciliation.nextAt";
  private static final String UPDATED_AT_FIELD = "updatedAt";
  private static final String VERSION_FIELD = "version";

  private final Map<String, PaymentProviderAdapter> paymentProviderAdapters;
  private final PaymentEntityRepository paymentRepository;
  private final ReceiptEntityRepository receiptRepository;
  private final ReconciliationService reconciliationService;
  private final PaymentAuditFacade auditFacade;

  @KafkaListener(
      topics = "#{kafkaProperties.topics.get('payment-provider-events-topic')}",
      groupId = "#{kafkaProperties.consumer.groupId}",
      containerFactory = "concurrentKafkaListenerContainerFactory",
      autoStartup = "true")
  public void process(KafkaPaymentUpdateEvent event) {
    var adapter = paymentProviderAdapters.get(event.getProvider());
    var newStatus = adapter.getPaymentStatusFromProviderData(event.getProviderData());
    var now = LocalDateTime.now();
    var payment = paymentRepository.findByPaymentId(event.getPaymentId());
    var currentStatus = payment.getStatus();

    if (currentStatus == newStatus) {
      log.info("Idempotent status {} for paymentId: {}, source: {}",
          currentStatus, event.getPaymentId(), event.getSource());
      applyIdempotentUpdate(event, payment, now);
      return;
    }

    if (newStatus == PaymentStatus.CANCELLED) {
      auditFacade.auditPaymentCancelled(payment, currentStatus, Status.SUCCESS.name());
    }

    if (currentStatus.isTransitionAllowed(newStatus)) {
      log.info("Applying status transition {} -> {} for paymentId: {}", currentStatus, newStatus, event.getPaymentId());
      applyTransition(event, payment, newStatus, now);
      return;
    }

    // illegal/stale transition — ignore, do not touch lease
    log.warn("Ignoring illegal status transition {} -> {} for payment {}",
        currentStatus, newStatus, event.getPaymentId());
    auditFacade.auditPaymentStateChangeRejected(event, payment, currentStatus, newStatus, "ILLEGAL_TRANSITION",
        adapter.getProviderPaymentStatus(event.getProviderData()));
  }

  /**
   * Handles the {@code target == current} case.
   *
   * <p>The status is already at the target — no state change is needed.
   * Only the reconciliation lease is rescheduled according to source/claimId rules.
   */
  private void applyIdempotentUpdate(
      KafkaPaymentUpdateEvent event, PaymentEntity payment, LocalDateTime now) {

    rescheduleReconciliation(event, payment, now);
  }

  /**
   * Handles an allowed status transition
   *
   * <p>First attempts the transition atomically together with releasing the lease (claimId guard).
   * If the claimId did not match (stale worker), applies the financial transition
   * without touching the existing lease. This is only safe because for a <em>final</em> target
   * status the lease is cleared unconditionally; for a <em>non-final</em> target status with a
   * mismatched claimId the existing lease belongs to another worker and must remain unchanged.
   */
  private void applyTransition(
      KafkaPaymentUpdateEvent event, PaymentEntity payment, PaymentStatus newStatus, LocalDateTime now) {

    var transitioned = applyTransitionWithLeaseGuard(event, payment, newStatus, now);
    if (transitioned) {
      return;
    }

    // claimId mismatch — only apply the transition for final statuses.
    // A finished payment needs no further reconciliation regardless of who held the lease.
    // For non-final statuses the existing lease belongs to another worker and must remain untouched.
    if (newStatus.isTerminal()) {
      log.warn("ClaimId mismatch for paymentId: {}, applying terminal transition {} -> {} without lease guard",
          event.getPaymentId(), payment.getStatus(), newStatus);
      applyTerminalTransitionWithoutLeaseGuard(event, payment, newStatus, now);
    } else {
      log.warn("ClaimId mismatch for paymentId: {}, skipping non-terminal transition {} -> {}",
          event.getPaymentId(), payment.getStatus(), newStatus);
    }
  }

  /**
   * Attempts an atomic status transition together with releasing or clearing the reconciliation lease.
   *
   * <p>The query is guarded by {@code reconciliation.claimId == event.reconciliationClaimId}.
   * For a final target status, reconciliation scheduling fields are cleared entirely.
   * For a non-final target status, the lease is released and {@code nextAt} is rescheduled.
   * When the target status is {@link PaymentStatus#SUCCEEDED}, {@code cardDetails} is populated
   * from the provider data.
   *
   * @return {@code true} if the transition was applied (claimId matched).
   */
  private boolean applyTransitionWithLeaseGuard(
      KafkaPaymentUpdateEvent event, PaymentEntity payment, PaymentStatus newStatus, LocalDateTime now) {

    var query = new Query()
        .addCriteria(Criteria.where(PAYMENT_ID_FIELD).eq(event.getPaymentId()))
        .addCriteria(Criteria.where(STATUS_FIELD).is(payment.getStatus()))
        .addCriteria(Criteria.where(CLAIM_ID_FIELD).is(event.getReconciliationClaimId()));

    var update = buildTransitionUpdate(payment, event, newStatus, now);

    if (newStatus.isTerminal()) {
      clearReconciliationSchedule(update);
    } else {
      var age = Duration.between(payment.getCreatedAt(), now);
      update.set(RECONCILIATION_NEXT_AT_FIELD, reconciliationService.nextAt(age));
      update.set(CLAIM_ID_FIELD, null);
      update.set(CLAIMED_UNTIL_FIELD, null);
    }

    var transitioned = paymentRepository.findAndModify(query, update) != null;
    if (transitioned) {
      auditFacade.auditPaymentStateChanged(event, payment, payment.getStatus(), newStatus, Status.SUCCESS.name(),
          paymentProviderAdapters.get(event.getProvider()).getProviderPaymentStatus(event.getProviderData()));
    }
    return transitioned;
  }

  /**
   * Applies a terminal status transition without touching the reconciliation lease.
   *
   * <p>Called when the event's {@code reconciliationClaimId} did not match the stored claimId
   * but the target status is final. A finished payment needs no further
   * reconciliation regardless of who held the lease, so scheduling fields are cleared
   * unconditionally.
   * When the target status is {@link PaymentStatus#SUCCEEDED}, {@code cardDetails} is populated
   * from the provider data.
   */
  private void applyTerminalTransitionWithoutLeaseGuard(
      KafkaPaymentUpdateEvent event, PaymentEntity payment, PaymentStatus newStatus, LocalDateTime now) {

    var query = new Query()
        .addCriteria(Criteria.where(PAYMENT_ID_FIELD).eq(event.getPaymentId()))
        .addCriteria(Criteria.where(STATUS_FIELD).is(payment.getStatus()));

    var update = buildTransitionUpdate(payment, event, newStatus, now);

    clearReconciliationSchedule(update);

    if (paymentRepository.findAndModify(query, update) != null) {
      auditFacade.auditPaymentStateChanged(event, payment, payment.getStatus(), newStatus, Status.SUCCESS.name(),
          paymentProviderAdapters.get(event.getProvider()).getProviderPaymentStatus(event.getProviderData()));
    }
  }

  private Update buildTransitionUpdate(PaymentEntity payment, KafkaPaymentUpdateEvent event,
                                       PaymentStatus newStatus, LocalDateTime now) {
    var update = new Update()
        .set(STATUS_FIELD, newStatus)
        .set("providerData", event.getProviderData())
        .set(UPDATED_AT_FIELD, now)
        .inc(VERSION_FIELD, 1);

    if (newStatus == PaymentStatus.SUCCEEDED) {
      var provider = event.getProvider();
      var adapter = paymentProviderAdapters.get(provider);
      update.set(CARD_DETAILS_FIELD, adapter.getCardDetailsFromProviderData(event.getProviderData()));

      var receiptEntity = ReceiptEntity.builder()
          .paymentId(event.getPaymentId())
          .provider(event.getProvider())
          .issuedAt(LocalDateTime.now())
          .description(null)
          .amount(payment.getAmount())
          .providerData(event.getProviderData())
          .build();
      var receiptNumber = payment.getProviderData() != null
          ? adapter.getReceiptFromProviderData(payment.getProviderData()).getReceiptNumber()
          : null;
      try {
        receiptRepository.save(receiptEntity);
        log.info("Receipt saved for paymentId: {}", event.getPaymentId());
        auditFacade.auditReceiptIssued(receiptEntity, payment, requestIdFrom(event), Status.SUCCESS.name(), receiptNumber);
      } catch (Exception e) {
        auditFacade.auditReceiptIssued(receiptEntity, payment, requestIdFrom(event), Status.FAILURE.name(), receiptNumber);
        throw e;
      }
    }
    return update;
  }

  /**
   * Reschedules the reconciliation lease after an idempotent observation (target == current).
   *
   * <p>For a {@link KafkaPaymentUpdateEvent.Source#CALLBACK} event, the lease is only rescheduled when no active worker
   * lease currently exists, to avoid evicting a running worker.
   * For a {@link KafkaPaymentUpdateEvent.Source#RECONCILIATION} event, the update is guarded by claimId ownership.
   */
  private void rescheduleReconciliation(
      KafkaPaymentUpdateEvent event, PaymentEntity payment, LocalDateTime now) {

    if (payment.getStatus().isTerminal()) {
      return;
    }

    if (event.getSource() == KafkaPaymentUpdateEvent.Source.CALLBACK && hasActiveLease(payment, now)) {
      return;
    }

    var age = Duration.between(payment.getCreatedAt(), now);
    var update = new Update()
        .set(RECONCILIATION_NEXT_AT_FIELD, reconciliationService.nextAt(age))
        .set(CLAIM_ID_FIELD, null)
        .set(CLAIMED_UNTIL_FIELD, null)
        .set(UPDATED_AT_FIELD, now)
        .inc(VERSION_FIELD, 1);

    paymentRepository.findAndModifyReconciliation(event.getPaymentId(), event.getReconciliationClaimId(), update);
  }

  /**
   * Clears all reconciliation scheduling fields. Applied when the payment reaches a terminal state.
   */
  private void clearReconciliationSchedule(Update update) {
    update.set(RECONCILIATION_NEXT_AT_FIELD, null);
    update.set(CLAIM_ID_FIELD, null);
    update.set(CLAIMED_UNTIL_FIELD, null);
  }

  private String requestIdFrom(KafkaPaymentUpdateEvent event) {
    return event.getCorrelationId();
  }

  /**
   * Returns {@code true} if the payment currently holds an active (non-expired) reconciliation lease.
   */
  private boolean hasActiveLease(PaymentEntity payment, LocalDateTime now) {
    var reconciliation = payment.getReconciliation();
    return reconciliation.getClaimId() != null
        && reconciliation.getClaimedUntil() != null
        && reconciliation.getClaimedUntil().isAfter(now);
  }
}
