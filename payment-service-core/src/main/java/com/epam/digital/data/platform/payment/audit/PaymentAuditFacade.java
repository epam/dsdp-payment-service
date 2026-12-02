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

package com.epam.digital.data.platform.payment.audit;

import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.model.PaymentAmountDto;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.ReceiptEntity;
import com.epam.digital.data.platform.starter.audit.model.AuditSourceInfo;
import com.epam.digital.data.platform.starter.audit.model.AuditUserInfo;
import com.epam.digital.data.platform.starter.audit.model.EventType;
import com.epam.digital.data.platform.starter.audit.model.Status;
import com.epam.digital.data.platform.starter.audit.model.Step;
import com.epam.digital.data.platform.starter.audit.service.AbstractAuditFacade;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import org.jspecify.annotations.Nullable;
import org.slf4j.MDC;

import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class PaymentAuditFacade extends AbstractAuditFacade {

  private static final String CONTEXT_REASON_CODE = "reason_code";
  private static final String CONTEXT_PROVIDER = "provider";
  private static final String CONTEXT_PROVIDER_TIMESTAMP = "provider_timestamp";
  private static final String CONTEXT_ACTOR_TYPE = "actor_type";
  private static final String CONTEXT_MASKED_PAN = "masked_pan";
  private static final String CONTEXT_PAYMENT_ID = "payment_id";

  private static final String ACTOR_PAYER = "PAYER";
  private static final String ACTOR_SYSTEM = "SYSTEM";
  private static final String ACTOR_PROVIDER = "PROVIDER";
  private static final String ACTOR_OPERATOR = "OPERATOR";

  public static final String PAYMENT_CREATED = "PAYMENT_CREATED";
  public static final String PAYMENT_INPUT_CONFIRMED = "PAYMENT_INPUT_CONFIRMED";
  public static final String PAYMENT_AMOUNT_CONFIRMED = "PAYMENT_AMOUNT_CONFIRMED";
  public static final String PAYMENT_INITIATION_REQUESTED = "PAYMENT_INITIATION_REQUESTED";
  public static final String RECEIPT_ACCESSED = "RECEIPT_ACCESSED";
  public static final String CARD_SAVED = "CARD_SAVED";
  public static final String SAVED_CARD_DELETED = "SAVED_CARD_DELETED";
  public static final String PAYMENT_CANCELLED = "PAYMENT_CANCELLED";
  public static final String PAYMENT_STATE_CHANGED = "PAYMENT_STATE_CHANGED";
  public static final String PAYMENT_STATE_CHANGE_REJECTED = "PAYMENT_STATE_CHANGE_REJECTED";
  public static final String PROVIDER_REQUEST_EXECUTED = "PROVIDER_REQUEST_EXECUTED";
  public static final String RECEIPT_ISSUED = "RECEIPT_ISSUED";

  public static final String AUTHORIZATION_DENIED = "AUTHORIZATION_DENIED";
  public static final String PROVIDER_CALLBACK_REJECTED = "PROVIDER_CALLBACK_REJECTED";
  public static final String PAYMENT_ACCESSED_BY_OPERATOR = "PAYMENT_ACCESSED_BY_OPERATOR";
  public static final String PAYMENT_MANUALLY_RESOLVED = "PAYMENT_MANUALLY_RESOLVED";

  private final String appName;

  public PaymentAuditFacade(AuditService auditService, String appName, Clock clock) {
    super(auditService, appName, clock);
    this.appName = appName;
  }

  public void auditPaymentCreated(PaymentEntity entity, String result, String reasonCode) {
    var context = buildBaseContext(PAYMENT_CREATED, entity.getClientId(), entity.getProvider(), ACTOR_PAYER, result);
    context.put(CONTEXT_PAYMENT_ID, entity.getPaymentId());
    context.put("service_provider_id", entity.getServiceProviderId());
    context.put("service_id", entity.getServiceId());
    context.put("idempotency_key", entity.getIdempotencyKey());
    if (reasonCode != null) {
      context.put(CONTEXT_REASON_CODE, reasonCode);
    }
    sendUserActionEvent(PAYMENT_CREATED, entity.getUserId(), entity.getClientId(), context);
  }

  public void auditPaymentInputConfirmed(PaymentEntity entity, String result, Set<String> fieldNames) {
    var context = buildBaseContext(PAYMENT_INPUT_CONFIRMED, entity.getClientId(), entity.getProvider(), ACTOR_PAYER,
        result);
    context.put(CONTEXT_PAYMENT_ID, entity.getPaymentId());
    context.put("fields", fieldNames);
    sendUserActionEvent(PAYMENT_INPUT_CONFIRMED, entity.getUserId(), entity.getClientId(), context);
  }

  public void auditPaymentAmountConfirmed(PaymentEntity entity, PaymentAmountDto amountWithFee, String result) {
    var context = buildBaseContext(PAYMENT_AMOUNT_CONFIRMED, entity.getClientId(), entity.getProvider(),
        ACTOR_PAYER, result);
    context.put(CONTEXT_PAYMENT_ID, entity.getPaymentId());
    context.put("amount_minor", amountWithFee.getAmountMinor());
    context.put("fee_minor", amountWithFee.getFeeMinor());
    context.put("total_amount_minor", amountWithFee.getTotalAmountMinor());
    context.put("is_partial", amountWithFee.isPartialPaymentAllowed());
    sendUserActionEvent(PAYMENT_AMOUNT_CONFIRMED, entity.getUserId(), entity.getClientId(), context);
  }

  public void auditPaymentInitiationRequested(PaymentEntity entity, String result, @Nullable String maskedPan) {
    var context = buildBaseContext(PAYMENT_INITIATION_REQUESTED, entity.getClientId(), entity.getProvider(),
        ACTOR_PAYER, result);
    var amount = entity.getAmount();
    if (amount != null) {
      context.put("amount", amount.getAmountMinor());
    }
    if (maskedPan != null) {
      context.put(CONTEXT_MASKED_PAN, maskedPan);
    }
    context.put(CONTEXT_PAYMENT_ID, entity.getPaymentId());
    var cardId = entity.getCardId();
    context.put("is_saved_card_used", cardId != null);
    sendUserActionEvent(PAYMENT_INITIATION_REQUESTED, entity.getUserId(), entity.getClientId(), context);
  }

  public void auditPaymentInitiationRequestedFailure(String paymentId, String userId, String result) {
    var context = buildBaseContext(PAYMENT_INITIATION_REQUESTED, null, null, ACTOR_PAYER, result);
    context.put(CONTEXT_PAYMENT_ID, paymentId);
    sendUserActionEvent(PAYMENT_INITIATION_REQUESTED, userId, null, context);
  }

  public void auditPaymentCancelled(PaymentEntity entity, PaymentStatus from, String result) {
    var context = buildBaseContext(PAYMENT_CANCELLED, entity.getClientId(), entity.getProvider(), ACTOR_PAYER, result);
    context.put(CONTEXT_PAYMENT_ID, entity.getPaymentId());
    context.put("from", from.name());
    sendUserActionEvent(PAYMENT_CANCELLED, entity.getUserId(), entity.getClientId(), context);
  }

  public void auditReceiptAccessed(ReceiptEntity receipt, String userId, String result) {
    var context = buildBaseContext(RECEIPT_ACCESSED, null, receipt.getProvider(),
        ACTOR_PAYER, result);
    context.put(CONTEXT_PAYMENT_ID, receipt.getPaymentId());
    context.put("receipt_id", receipt.getId());
    sendUserActionEvent(RECEIPT_ACCESSED, userId, null, context);
  }

  public void auditCardSaved(String result, String userId, String provider, @Nullable String maskedPan,
                             @Nullable String paymentId, @Nullable String clientId, String paymentClientId) {
    var context = buildBaseContext(CARD_SAVED, clientId, provider, ACTOR_PAYER, result);
    if (maskedPan != null) {
      context.put(CONTEXT_MASKED_PAN, maskedPan);
    }
    if (paymentId != null) {
      context.put(CONTEXT_PAYMENT_ID, paymentId);
    }
    var event = createBaseAuditEvent(EventType.USER_ACTION, CARD_SAVED, requestId())
        .setSourceInfo(sourceInfo(paymentClientId))
        .setUserInfo(userInfo(userId))
        .setContext(context)
        .build();
    auditService.sendAudit(event);
  }

  public void auditCardDeleted(String result, String userId, String provider, String maskedPan, String paymentId,
                               String clientId, String paymentClientId) {
    var context = buildBaseContext(SAVED_CARD_DELETED, clientId, provider, ACTOR_PAYER, result);
    context.put(CONTEXT_PAYMENT_ID, paymentId);
    context.put(CONTEXT_MASKED_PAN, maskedPan);
    var event = createBaseAuditEvent(EventType.USER_ACTION, SAVED_CARD_DELETED, requestId())
        .setSourceInfo(sourceInfo(paymentClientId))
        .setUserInfo(userInfo(userId))
        .setContext(context)
        .build();
    auditService.sendAudit(event);
  }

  public void auditPaymentStateChanged(
      KafkaPaymentUpdateEvent event, PaymentEntity payment, PaymentStatus from, PaymentStatus to, String result,
      @Nullable String providerStatus) {
    var trigger = event.getSource().name();
    var actorType = actorTypeFrom(event.getSource());
    var context = buildBaseContext(PAYMENT_STATE_CHANGED, payment.getClientId(),
        payment.getProvider(), actorType, result);
    context.put("from", from.name());
    context.put("to", to.name());
    context.put("payment_version", payment.getVersion());
    context.put("trigger", trigger);
    context.put("provider_event_id", event.getEventId());
    context.put("provider_status", providerStatus);
    var observedAt = event.getObservedAt();
    context.put(CONTEXT_PROVIDER_TIMESTAMP, observedAt != null ? observedAt.toString() : null);
    sendSystemEvent(PAYMENT_STATE_CHANGED, payment.getUserId(), requestIdFrom(event), context, payment.getClientId());
  }

  public void auditPaymentStateChangeRejected(
      KafkaPaymentUpdateEvent event, PaymentEntity payment, PaymentStatus current, PaymentStatus attempted,
      String reasonCode, @Nullable String providerStatus) {
    var context = buildBaseContext(PAYMENT_STATE_CHANGE_REJECTED, payment.getClientId(), payment.getProvider(),
        ACTOR_SYSTEM, Status.FAILURE.name());
    context.put(CONTEXT_PAYMENT_ID, payment.getPaymentId());
    context.put("current", current.name());
    context.put("attempted", attempted.name());
    context.put("provider_status", providerStatus);
    context.put("provider_event_id", event.getEventId());
    context.put(CONTEXT_REASON_CODE, reasonCode);
    var observedAt = event.getObservedAt();
    context.put(CONTEXT_PROVIDER_TIMESTAMP, observedAt != null ? observedAt.toString() : null);
    sendSystemEvent(PAYMENT_STATE_CHANGE_REJECTED, payment.getUserId(), requestIdFrom(event), context,
        payment.getClientId());
  }

  public void auditProviderRequestExecuted(
    PaymentEntity payment, @Nullable String transactionId, String result, @Nullable String reasonCode,
    @Nullable Integer httpStatus, @Nullable String providerStatusCode, long durationMs) {
    var context = buildBaseContext(PROVIDER_REQUEST_EXECUTED, payment.getClientId(),
        payment.getProvider(), ACTOR_SYSTEM, result);
    context.put(CONTEXT_PAYMENT_ID, payment.getPaymentId());
    context.put("action", "PAYMENT");
    context.put("http_status", httpStatus);
    context.put("provider_status_code", providerStatusCode);
    context.put("transaction_id", transactionId);
    context.put("duration_ms", durationMs);
    if (reasonCode != null) {
      context.put(CONTEXT_REASON_CODE, reasonCode);
    }
    sendSystemEvent(PROVIDER_REQUEST_EXECUTED, payment.getUserId(), requestId(), context, payment.getClientId());
  }

  public void auditReceiptIssued(ReceiptEntity receipt, PaymentEntity payment, String requestId, String result,
                                 @Nullable String receiptNumber) {
    var context = buildBaseContext(RECEIPT_ISSUED, payment.getClientId(), payment.getProvider(),
        ACTOR_SYSTEM, result);
    context.put(CONTEXT_PAYMENT_ID, payment.getPaymentId());
    context.put("receipt_id", receipt.getId());
    if (receiptNumber != null) {
      context.put("receipt_number", receiptNumber);
    }
    context.put(CONTEXT_PROVIDER_TIMESTAMP, receipt.getIssuedAt().toString());
    sendSystemEvent(RECEIPT_ISSUED, payment.getUserId(), requestId, context, payment.getClientId());
  }

  public void auditAuthorizationDenied(String userId, String paymentId, String requiredScope, String endpoint) {
    var context = auditService.createContext(AUTHORIZATION_DENIED, Step.AFTER.name(), null, null, null,
        Status.FAILURE.name());
    context.put(CONTEXT_PAYMENT_ID, paymentId);
    context.put("required_scope", requiredScope);
    context.put("endpoint", endpoint);
    context.put(CONTEXT_ACTOR_TYPE, ACTOR_PAYER);
    sendSecurityEvent(AUTHORIZATION_DENIED, userId, requestId(), context, null);
  }

  public void auditProviderCallbackRejected(String reasonCode, String sourceIp, String bodySha256, long bodySize,
                                            String providerTimestamp) {
    var context = auditService.createContext(PROVIDER_CALLBACK_REJECTED, Step.AFTER.name(), null, null, null,
        Status.FAILURE.name());
    context.put(CONTEXT_REASON_CODE, reasonCode);
    context.put("source_ip", sourceIp);
    context.put("body_sha256", bodySha256);
    context.put("body_size", bodySize);
    context.put(CONTEXT_PROVIDER_TIMESTAMP, providerTimestamp);
    context.put(CONTEXT_ACTOR_TYPE, ACTOR_PROVIDER);
    sendSecurityEvent(PROVIDER_CALLBACK_REJECTED, null, requestId(), context, null);
  }

  public void auditPaymentAccessedByOperator(String operatorUserId, PaymentEntity entity, String reason,
                                             String ticketRef) {
    var context = buildBaseContext(PAYMENT_ACCESSED_BY_OPERATOR, entity.getClientId(),
        entity.getProvider(), ACTOR_OPERATOR, Status.SUCCESS.name());
    context.put(CONTEXT_PAYMENT_ID, entity.getPaymentId());
    context.put("reason", reason);
    context.put("ticket_ref", ticketRef);
    sendSecurityEvent(PAYMENT_ACCESSED_BY_OPERATOR, operatorUserId, requestId(), context, entity.getClientId());
  }

  public void auditPaymentManuallyResolved(
      String operatorUserId, PaymentEntity entity, PaymentStatus from, PaymentStatus to,
      String ticketRef, String justification) {
    var context = buildBaseContext(PAYMENT_MANUALLY_RESOLVED, entity.getClientId(),
        entity.getProvider(), ACTOR_OPERATOR, Status.SUCCESS.name());
    context.put(CONTEXT_PAYMENT_ID, entity.getPaymentId());
    context.put("from", from.name());
    context.put("to", to.name());
    context.put("ticket_ref", ticketRef);
    context.put("justification", justification);
    sendSecurityEvent(PAYMENT_MANUALLY_RESOLVED, operatorUserId, requestId(), context, entity.getClientId());
  }

  private void sendUserActionEvent(String eventName, String userId, String paymentClientId,
                                   Map<String, Object> context) {
    var event = createBaseAuditEvent(EventType.USER_ACTION, eventName, requestId())
        .setSourceInfo(sourceInfo(paymentClientId))
        .setUserInfo(userInfo(userId))
        .setContext(context)
        .build();
    auditService.sendAudit(event);
  }

  private void sendSystemEvent(String eventName, String userId, String requestId, Map<String, Object> context,
                               String paymentClientId) {
    var event = createBaseAuditEvent(EventType.SYSTEM_EVENT, eventName, requestId)
        .setSourceInfo(sourceInfo(paymentClientId))
        .setUserInfo(userInfo(userId))
        .setContext(context)
        .build();
    auditService.sendAudit(event);
  }

  private void sendSecurityEvent(String eventName, String userId, String requestId, Map<String, Object> context,
                                 String paymentClientId) {
    var event = createBaseAuditEvent(EventType.SECURITY_EVENT, eventName, requestId)
        .setSourceInfo(sourceInfo(paymentClientId))
        .setUserInfo(userInfo(userId))
        .setContext(context)
        .build();
    auditService.sendAudit(event);
  }

  private Map<String, Object> buildBaseContext(
      String eventName, String clientId, String provider, String actorType, String result) {
    var context = auditService.createContext(eventName, Step.AFTER.name(), null, null, null, result);
    context.put("client_id", clientId);
    context.put(CONTEXT_PROVIDER, provider);
    context.put(CONTEXT_ACTOR_TYPE, actorType);
    context.put("audit_id", UUID.randomUUID());
    return context;
  }

  private AuditSourceInfo sourceInfo(String paymentClientId) {
    return AuditSourceInfo.AuditSourceInfoBuilder.anAuditSourceInfo()
        .system(appName)
        .application(paymentClientId)
        .build();
  }

  private AuditUserInfo userInfo(String keycloakId) {
    return AuditUserInfo.AuditUserInfoBuilder.anAuditUserInfo()
        .userKeycloakId(keycloakId)
        .build();
  }

  private String requestId() {
    return MDC.get("traceId");
  }

  private String requestIdFrom(KafkaPaymentUpdateEvent event) {
    var correlationId = event.getCorrelationId();
    return correlationId != null ? correlationId : requestId();
  }

  private String actorTypeFrom(KafkaPaymentUpdateEvent.Source source) {
    return switch (source) {
      case CALLBACK -> ACTOR_PROVIDER;
      case RECONCILIATION -> ACTOR_SYSTEM;
    };
  }
}
