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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.NonNull;
import org.slf4j.MDC;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
// TODO logs, metrics and auditing
public class PaymentReconciliationWorker {
  private final PaymentEntityRepository paymentRepository;
  private final Map<String, PaymentProviderAdapter> paymentProviderAdapters;
  private final KafkaTemplate<String, Object> kafkaTemplate;
  private final PaymentConfigurationProperties paymentConfigurationProperties;
  private final ReconciliationService reconciliationService;
  private final KafkaProperties kafkaProperties;

  @Scheduled(cron = "${payment.reconciliation.cron}")
  public void reconcilePayments() {
    log.debug("Reconciliation tick started");
    var now = LocalDateTime.now();
    var claimId = UUID.randomUUID().toString();
    var claimedUntil = now.plus(paymentConfigurationProperties.reconciliation().leaseDuration());

    PaymentEntity payment;
    while ((payment = paymentRepository.findAndModifyWithLease(now, claimId, claimedUntil)) != null) {
      processPayment(payment);
    }
    log.debug("Reconciliation tick completed, no payments to process");
  }

  private void processPayment(PaymentEntity payment) {
    log.debug("Reconciling paymentId: {}, provider: {}", payment.getPaymentId(), payment.getProvider());
    var adapter = paymentProviderAdapters.get(payment.getProvider());
    try {
      var providerData = adapter.getCurrentPaymentProviderData(payment.getPaymentId());
      var kafkaEvent = kafkaPaymentUpdateEvent(providerData, payment, LocalDateTime.now());
      kafkaTemplate.send(kafkaProperties.getTopics().get("payment-provider-events-topic"),
          payment.getPaymentId(), kafkaEvent);
    } catch (PaymentProviderException e) {
      var status = HttpStatus.valueOf(e.getHttpStatusCode());
      if (status.is5xxServerError()) {
        log.warn("Transient provider error for paymentId: {}, will retry later", payment.getPaymentId(), e);
        var currentAttempts = payment.getReconciliation().getAttempts();
        var nextAt = reconciliationService.nextAtWithBackoff(currentAttempts);

        log.info("Scheduling retry for paymentId: {} at {} (attempt {})",
            payment.getPaymentId(), nextAt, currentAttempts + 1);

        var update = new Update()
            .set("reconciliation.nextAt", nextAt)
            .inc("reconciliation.attempts", 1)
            .set("reconciliation.claimId", null)
            .set("reconciliation.claimedUntil", null);

        var query = Query.query(Criteria.where("paymentId").eq(payment.getPaymentId()));
        paymentRepository.findAndModify(query, update);
      } else {
        log.error("Unrecoverable provider error for paymentId: {}, status: {}", payment.getPaymentId(), status, e);
        setReconciliationNextAtAsNull(payment.getPaymentId());
      }
    } catch (RuntimeException e) {
      log.error("Unexpected error for paymentId: {}. Ignoring...", payment.getPaymentId(), e);
      setReconciliationNextAtAsNull(payment.getPaymentId());
    }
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
        .source(KafkaPaymentUpdateEvent.Source.RECONCILIATION)
        .reconciliationClaimId(payment.getReconciliation().getClaimId())
        .observedAt(now)
        .correlationId(MDC.get("traceId"))
        .build();
  }


  private void setReconciliationNextAtAsNull(@NonNull String paymentId) {
    var query = Query.query(Criteria.where("paymentId").eq(paymentId));
    var update = new Update().set("reconciliation.nextAt", null);
    paymentRepository.findAndModify(query, update);
  }
}
