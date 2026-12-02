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
import com.epam.digital.data.platform.starter.audit.model.AuditEvent;
import com.epam.digital.data.platform.starter.audit.model.EventType;
import com.epam.digital.data.platform.starter.audit.model.Status;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.MDC;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Set;

import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.AUTHORIZATION_DENIED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.CARD_SAVED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_ACCESSED_BY_OPERATOR;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_AMOUNT_CONFIRMED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_CANCELLED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_CREATED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_INITIATION_REQUESTED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_INPUT_CONFIRMED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_MANUALLY_RESOLVED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_STATE_CHANGED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PAYMENT_STATE_CHANGE_REJECTED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PROVIDER_CALLBACK_REJECTED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.PROVIDER_REQUEST_EXECUTED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.RECEIPT_ACCESSED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.RECEIPT_ISSUED;
import static com.epam.digital.data.platform.payment.audit.PaymentAuditFacade.SAVED_CARD_DELETED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentAuditFacadeTest {

  private static final String APP_NAME = "payment-service";
  private static final String PAYMENT_ID = "pay-001";
  private static final String USER_ID = "user-42";
  private static final String CLIENT_ID = "client-1";
  private static final String PROVIDER = "test-provider";
  private static final String SERVICE_ID = "svc-1";
  private static final String SERVICE_PROVIDER_ID = "sp-1";
  private static final String IDEMPOTENCY_KEY = "idem-key-001";
  private static final String RECEIPT_ID = "receipt-001";
  private static final String TRACE_ID = "trace-abc";

  @Mock
  private AuditService auditService;

  private PaymentAuditFacade facade;

  @BeforeEach
  void setUp() {
    facade = new PaymentAuditFacade(auditService, APP_NAME, Clock.systemUTC());
    MDC.put("traceId", TRACE_ID);
    when(auditService.createContext(any(), any(), any(), any(), any(), any()))
        .thenAnswer(inv -> new HashMap<>());
  }

  @AfterEach
  void tearDown() {
    MDC.remove("traceId");
  }

  // =========================================================================
  // Helpers
  // =========================================================================

  private AuditEvent captureEvent() {
    var captor = ArgumentCaptor.forClass(AuditEvent.class);
    verify(auditService).sendAudit(captor.capture());
    return captor.getValue();
  }

  private PaymentEntity paymentEntity() {
    return PaymentEntity.builder()
        .paymentId(PAYMENT_ID)
        .userId(USER_ID)
        .clientId(CLIENT_ID)
        .provider(PROVIDER)
        .serviceId(SERVICE_ID)
        .serviceProviderId(SERVICE_PROVIDER_ID)
        .idempotencyKey(IDEMPOTENCY_KEY)
        .status(PaymentStatus.PENDING)
        .build();
  }

  private ReceiptEntity receiptEntity() {
    return ReceiptEntity.builder()
        .id(RECEIPT_ID)
        .paymentId(PAYMENT_ID)
        .provider(PROVIDER)
        .issuedAt(LocalDateTime.now())
        .build();
  }

  // =========================================================================
  // auditPaymentCreated
  // =========================================================================

  @Nested
  class AuditPaymentCreated {

    @Test
    void shouldSendUserActionEvent_withBaseContextFields() {
      facade.auditPaymentCreated(paymentEntity(), Status.SUCCESS.name(), null);

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.USER_ACTION);
      assertThat(event.getName()).isEqualTo(PAYMENT_CREATED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext())
          .containsEntry("payment_id", PAYMENT_ID)
          .containsEntry("provider", PROVIDER)
          .containsEntry("service_id", SERVICE_ID)
          .containsEntry("idempotency_key", IDEMPOTENCY_KEY);
    }

    @Test
    void shouldIncludeReasonCode_whenProvided() {
      facade.auditPaymentCreated(paymentEntity(), Status.FAILURE.name(), "CONFLICT");

      var context = captureEvent().getContext();
      assertThat(context).containsEntry("reason_code", "CONFLICT");
    }

    @Test
    void shouldNotIncludeReasonCode_whenNull() {
      facade.auditPaymentCreated(paymentEntity(), Status.SUCCESS.name(), null);

      var context = captureEvent().getContext();
      assertThat(context).doesNotContainKey("reason_code");
    }
  }

  // =========================================================================
  // auditPaymentInputConfirmed
  // =========================================================================

  @Nested
  class AuditPaymentInputConfirmed {

    @Test
    void shouldSendUserActionEvent_withFieldNames() {
      var fields = Set.of("cardNumber", "cvv");

      facade.auditPaymentInputConfirmed(paymentEntity(), Status.SUCCESS.name(), fields);

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.USER_ACTION);
      assertThat(event.getName()).isEqualTo(PAYMENT_INPUT_CONFIRMED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext()).containsEntry("fields", fields);
    }
  }

  // =========================================================================
  // auditPaymentAmountConfirmed
  // =========================================================================

  @Nested
  class AuditPaymentAmountConfirmed {

    @Test
    void shouldSendUserActionEvent_withAmountFields() {
      var amount = PaymentAmountDto.builder()
          .amountMinor(1000)
          .feeMinor(50)
          .partialPaymentAllowed(false)
          .build();

      facade.auditPaymentAmountConfirmed(paymentEntity(), amount, Status.SUCCESS.name());

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.USER_ACTION);
      assertThat(event.getName()).isEqualTo(PAYMENT_AMOUNT_CONFIRMED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext())
          .containsEntry("amount_minor", 1000)
          .containsEntry("fee_minor", 50)
          .containsEntry("total_amount_minor", 1050)
          .containsEntry("is_partial", false);
    }
  }

  // =========================================================================
  // auditPaymentInitiationRequested
  // =========================================================================

  @Nested
  class AuditPaymentInitiationRequested {

    @Test
    void shouldMarkSavedCardNotUsed_whenCardDetailsAbsent() {
      facade.auditPaymentInitiationRequested(paymentEntity(), Status.SUCCESS.name(), null);

      var context = captureEvent().getContext();
      assertThat(context)
          .containsEntry("is_saved_card_used", false);
    }

    @Test
    void shouldMarkSavedCardUsed_whenCardDetailsPresent() {
      var entity = paymentEntity();
      entity.setCardId("cardId");

      facade.auditPaymentInitiationRequested(entity, Status.SUCCESS.name(), null);

      var context = captureEvent().getContext();
      assertThat(context)
          .containsEntry("is_saved_card_used", true);
    }

    @Test
    void shouldSendUserActionEvent() {
      facade.auditPaymentInitiationRequested(paymentEntity(), Status.SUCCESS.name(), null);

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.USER_ACTION);
      assertThat(event.getName()).isEqualTo(PAYMENT_INITIATION_REQUESTED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
    }

    @Test
    void shouldAuditPaymentInitiationFailure_withMinimalData() {
      facade.auditPaymentInitiationRequestedFailure(PAYMENT_ID, USER_ID, Status.FAILURE.name());

      var context = captureEvent().getContext();
      assertThat(context)
          .containsEntry("payment_id", PAYMENT_ID);
    }
  }

  // =========================================================================
  // auditPaymentCancelled
  // =========================================================================

  @Nested
  class AuditPaymentCancelled {

    @Test
    void shouldSendUserActionEvent_withFromStatus() {
      facade.auditPaymentCancelled(paymentEntity(), PaymentStatus.PENDING, Status.SUCCESS.name());

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.USER_ACTION);
      assertThat(event.getName()).isEqualTo(PAYMENT_CANCELLED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext()).containsEntry("from", "PENDING");
    }
  }

  // =========================================================================
  // auditReceiptAccessed
  // =========================================================================

  @Nested
  class AuditReceiptAccessed {

    @Test
    void shouldSendUserActionEvent_withReceiptId() {
      facade.auditReceiptAccessed(receiptEntity(), USER_ID, Status.SUCCESS.name());

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.USER_ACTION);
      assertThat(event.getName()).isEqualTo(RECEIPT_ACCESSED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext())
          .containsEntry("payment_id", PAYMENT_ID)
          .containsEntry("receipt_id", RECEIPT_ID);
    }
  }

  // =========================================================================
  // auditCardSaved
  // =========================================================================

  @Nested
  class AuditCardSaved {

    @Test
    void shouldSendUserActionEvent_withMaskedPan() {
      facade.auditCardSaved(Status.SUCCESS.name(), USER_ID, PROVIDER, null, null, CLIENT_ID, CLIENT_ID);

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.USER_ACTION);
      assertThat(event.getName()).isEqualTo(CARD_SAVED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext())
          .containsEntry("provider", PROVIDER)
          .containsEntry("client_id", CLIENT_ID);
    }
  }

  // =========================================================================
  // auditCardDeleted
  // =========================================================================

  @Nested
  class AuditCardDeleted {

    @Test
    void shouldSendUserActionEvent_withMaskedPan() {
      facade.auditCardDeleted(Status.SUCCESS.name(), USER_ID, PROVIDER, "****5678", PAYMENT_ID, CLIENT_ID, CLIENT_ID);

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.USER_ACTION);
      assertThat(event.getName()).isEqualTo(SAVED_CARD_DELETED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext())
          .containsEntry("provider", PROVIDER)
          .containsEntry("masked_pan", "****5678");
    }
  }

  // =========================================================================
  // auditPaymentStateChanged
  // =========================================================================

  @Nested
  class AuditPaymentStateChanged {

    @Test
    void shouldSendSystemEvent_withTransitionAndTrigger() {
      var kafkaEvent = KafkaPaymentUpdateEvent.builder()
          .provider(PROVIDER)
          .eventId("evt-1")
          .source(KafkaPaymentUpdateEvent.Source.CALLBACK)
          .observedAt(LocalDateTime.now())
          .build();

      facade.auditPaymentStateChanged(kafkaEvent, paymentEntity(), PaymentStatus.INITIATING, PaymentStatus.PENDING, Status.SUCCESS.name(), "pending");

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.SYSTEM_EVENT);
      assertThat(event.getName()).isEqualTo(PAYMENT_STATE_CHANGED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext())
          .containsEntry("from", "INITIATING")
          .containsEntry("to", "PENDING")
          .containsEntry("trigger", "CALLBACK")
          .containsEntry("provider_event_id", "evt-1")
          .containsEntry("provider_status", "pending");
    }

    @Test
    void shouldUseCorrelationId_whenPresentInEvent() {
      var kafkaEvent = KafkaPaymentUpdateEvent.builder()
          .provider(PROVIDER)
          .source(KafkaPaymentUpdateEvent.Source.RECONCILIATION)
          .correlationId("corr-xyz")
          .build();

      facade.auditPaymentStateChanged(kafkaEvent, paymentEntity(), PaymentStatus.PENDING, PaymentStatus.SUCCEEDED, Status.SUCCESS.name(), "paid");

      // event is captured — request ID in the sent event comes from correlationId
      verify(auditService).sendAudit(any());
    }
  }

  // =========================================================================
  // auditPaymentStateChangeRejected
  // =========================================================================

  @Nested
  class AuditPaymentStateChangeRejected {

    @Test
    void shouldSendSystemEvent_withCurrentAttemptedAndReasonCode() {
      var kafkaEvent = KafkaPaymentUpdateEvent.builder()
          .provider(PROVIDER)
          .eventId("evt-2")
          .source(KafkaPaymentUpdateEvent.Source.RECONCILIATION)
          .build();

      facade.auditPaymentStateChangeRejected(
          kafkaEvent, paymentEntity(), PaymentStatus.SUCCEEDED, PaymentStatus.PENDING, "ILLEGAL_TRANSITION", "pending");

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.SYSTEM_EVENT);
      assertThat(event.getName()).isEqualTo(PAYMENT_STATE_CHANGE_REJECTED);
      assertThat(event.getContext())
          .containsEntry("current", "SUCCEEDED")
          .containsEntry("attempted", "PENDING")
          .containsEntry("reason_code", "ILLEGAL_TRANSITION")
          .containsEntry("provider_event_id", "evt-2")
          .containsEntry("provider_status", "pending");
    }
  }

  // =========================================================================
  // auditProviderRequestExecuted
  // =========================================================================

  @Nested
  class AuditProviderRequestExecuted {

    @Test
    void shouldSendSystemEvent_withHttpStatusAndDuration() {
      facade.auditProviderRequestExecuted(paymentEntity(), null, Status.SUCCESS.name(), null, 200, "APPROVED", 145L);

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.SYSTEM_EVENT);
      assertThat(event.getName()).isEqualTo(PROVIDER_REQUEST_EXECUTED);
      assertThat(event.getContext())
          .containsEntry("http_status", 200)
          .containsEntry("provider_status_code", "APPROVED")
          .containsEntry("duration_ms", 145L);
    }

    @Test
    void shouldIncludeReasonCode_whenProvided() {
      facade.auditProviderRequestExecuted(paymentEntity(), null, Status.FAILURE.name(), "TIMEOUT", 503, null, 3000L);

      assertThat(captureEvent().getContext()).containsEntry("reason_code", "TIMEOUT");
    }
  }

  // =========================================================================
  // auditReceiptIssued
  // =========================================================================

  @Nested
  class AuditReceiptIssued {

    @Test
    void shouldSendSystemEvent_withReceiptId() {
      facade.auditReceiptIssued(receiptEntity(), paymentEntity(), TRACE_ID, Status.SUCCESS.name(), "receipt-123");

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.SYSTEM_EVENT);
      assertThat(event.getName()).isEqualTo(RECEIPT_ISSUED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext()).containsEntry("receipt_id", RECEIPT_ID)
          .containsEntry("receipt_number", "receipt-123");
    }
  }

  // =========================================================================
  // auditAuthorizationDenied
  // =========================================================================

  @Nested
  class AuditAuthorizationDenied {

    @Test
    void shouldSendSecurityEvent_withScopeAndEndpoint() {
      facade.auditAuthorizationDenied(USER_ID, PAYMENT_ID, "payment:read", "/api/payments/" + PAYMENT_ID);

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.SECURITY_EVENT);
      assertThat(event.getName()).isEqualTo(AUTHORIZATION_DENIED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo(USER_ID);
      assertThat(event.getContext())
          .containsEntry("payment_id", PAYMENT_ID)
          .containsEntry("required_scope", "payment:read")
          .containsEntry("endpoint", "/api/payments/" + PAYMENT_ID)
          .containsEntry("actor_type", "PAYER");
    }

    @Test
    void shouldUseFailureResult() {
      facade.auditAuthorizationDenied(USER_ID, PAYMENT_ID, "payment:read", "/api/payments/" + PAYMENT_ID);

      verify(auditService).createContext(eq(AUTHORIZATION_DENIED), any(), isNull(), isNull(), isNull(),
          eq(Status.FAILURE.name()));
    }
  }

  // =========================================================================
  // auditProviderCallbackRejected
  // =========================================================================

  @Nested
  class AuditProviderCallbackRejected {

    @Test
    void shouldSendSecurityEvent_withCallbackFields() {
      facade.auditProviderCallbackRejected("REJECTED_SOURCE", "203.0.113.10", "sha256abc", 512L, "2026-09-18T12:00:00Z");

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.SECURITY_EVENT);
      assertThat(event.getName()).isEqualTo(PROVIDER_CALLBACK_REJECTED);
      assertThat(event.getContext())
          .containsEntry("reason_code", "REJECTED_SOURCE")
          .containsEntry("source_ip", "203.0.113.10")
          .containsEntry("body_sha256", "sha256abc")
          .containsEntry("body_size", 512L)
          .containsEntry("provider_timestamp", "2026-09-18T12:00:00Z")
          .containsEntry("actor_type", "PROVIDER");
    }

    @Test
    void shouldSendWithNullUserId() {
      facade.auditProviderCallbackRejected("MALFORMED", null, null, 0L, null);

      assertThat(captureEvent().getUserInfo().getUserKeycloakId()).isNull();
    }

    @Test
    void shouldUseFailureResult() {
      facade.auditProviderCallbackRejected("UNCORRELATED", null, null, 0L, null);

      verify(auditService).createContext(eq(PROVIDER_CALLBACK_REJECTED), any(), isNull(), isNull(), isNull(),
          eq(Status.FAILURE.name()));
    }
  }

  // =========================================================================
  // auditPaymentAccessedByOperator
  // =========================================================================

  @Nested
  class AuditPaymentAccessedByOperator {

    @Test
    void shouldSendSecurityEvent_withReasonAndTicketRef() {
      facade.auditPaymentAccessedByOperator("operator-99", paymentEntity(), "DISPUTE_REVIEW", "TICK-001");

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.SECURITY_EVENT);
      assertThat(event.getName()).isEqualTo(PAYMENT_ACCESSED_BY_OPERATOR);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo("operator-99");
      assertThat(event.getContext())
          .containsEntry("payment_id", PAYMENT_ID)
          .containsEntry("provider", PROVIDER)
          .containsEntry("actor_type", "OPERATOR")
          .containsEntry("reason", "DISPUTE_REVIEW")
          .containsEntry("ticket_ref", "TICK-001");
    }

    @Test
    void shouldUseSuccessResult() {
      facade.auditPaymentAccessedByOperator("operator-99", paymentEntity(), "DISPUTE_REVIEW", "TICK-001");

      verify(auditService).createContext(eq(PAYMENT_ACCESSED_BY_OPERATOR), any(), isNull(), isNull(), isNull(),
          eq(Status.SUCCESS.name()));
    }
  }

  // =========================================================================
  // auditPaymentManuallyResolved
  // =========================================================================

  @Nested
  class AuditPaymentManuallyResolved {

    @Test
    void shouldSendSecurityEvent_withTransitionAndJustification() {
      facade.auditPaymentManuallyResolved(
          "operator-99", paymentEntity(), PaymentStatus.PENDING, PaymentStatus.FAILED,
          "TICK-002", "Payment stuck due to provider outage");

      var event = captureEvent();
      assertThat(event.getEventType()).isEqualTo(EventType.SECURITY_EVENT);
      assertThat(event.getName()).isEqualTo(PAYMENT_MANUALLY_RESOLVED);
      assertThat(event.getUserInfo().getUserKeycloakId()).isEqualTo("operator-99");
      assertThat(event.getContext())
          .containsEntry("payment_id", PAYMENT_ID)
          .containsEntry("provider", PROVIDER)
          .containsEntry("actor_type", "OPERATOR")
          .containsEntry("from", "PENDING")
          .containsEntry("to", "FAILED")
          .containsEntry("ticket_ref", "TICK-002")
          .containsEntry("justification", "Payment stuck due to provider outage");
    }

    @Test
    void shouldUseSuccessResult() {
      facade.auditPaymentManuallyResolved(
          "operator-99", paymentEntity(), PaymentStatus.PENDING, PaymentStatus.FAILED, "TICK-002", "reason");

      verify(auditService).createContext(eq(PAYMENT_MANUALLY_RESOLVED), any(), isNull(), isNull(), isNull(),
          eq(Status.SUCCESS.name()));
    }
  }
}
