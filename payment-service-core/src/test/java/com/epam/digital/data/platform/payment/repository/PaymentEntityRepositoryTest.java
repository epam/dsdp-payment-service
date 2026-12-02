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

package com.epam.digital.data.platform.payment.repository;

import com.epam.digital.data.platform.payment.exception.PaymentConflictException;
import com.epam.digital.data.platform.payment.exception.PaymentExpiredException;
import com.epam.digital.data.platform.payment.exception.PaymentNotFoundException;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.convert.MongoConverter;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentEntityRepositoryTest {

  private static final String PAYMENT_ID = "pay-001";
  private static final String USER_ID = "user-42";
  private static final String CLAIM_ID = "claim-xyz";
  private static final String IDEMPOTENCY_KEY = "idem-key-1";

  @Mock
  private MongoTemplate mongoTemplate;
  @Mock
  private MongoConverter mongoConverter;

  private PaymentEntityRepository repository;

  @BeforeEach
  void setUp() {
    repository = new PaymentEntityRepository(mongoTemplate);
  }

  @Test
  void genericUpdateDoesNotInvokeEncryption() {
    var query = new Query();
    var update = new Update().set("status", PaymentStatus.PENDING);
    repository.findAndModify(query, update);
    verify(mongoTemplate).findAndModify(query, update, PaymentEntity.class);
  }

  // =========================================================================
  // insert
  // =========================================================================

  @Nested
  class Insert {

    @Test
    void shouldReturnEntity_whenInsertSucceeds() {
      var entity = entityWith(PaymentStatus.PREPARING);
      when(mongoTemplate.getConverter()).thenReturn(mongoConverter);
      when(mongoTemplate.findAndModify(any(Query.class), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class))).thenReturn(entity);

      var result = repository.insert(entity);

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldThrowIllegalStateException_whenMongoReturnsNull() {
      var entity = entityWith(PaymentStatus.PREPARING);
      when(mongoTemplate.getConverter()).thenReturn(mongoConverter);
      when(mongoTemplate.findAndModify(any(Query.class), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class))).thenReturn(null);

      assertThatThrownBy(() -> repository.insert(entity))
          .isInstanceOf(IllegalStateException.class)
          .hasMessageContaining("PaymentEntity wasn't created");
    }

    @Test
    void shouldUseIdempotencyKeyInQuery() {
      var entity = entityWith(PaymentStatus.PREPARING);
      entity.setIdempotencyKey(IDEMPOTENCY_KEY);
      when(mongoTemplate.getConverter()).thenReturn(mongoConverter);
      when(mongoTemplate.findAndModify(any(Query.class), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class))).thenReturn(entity);

      repository.insert(entity);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject().toJson())
          .contains(IDEMPOTENCY_KEY);
    }
  }

  // =========================================================================
  // findAndModify (raw)
  // =========================================================================

  @Nested
  class FindAndModifyRaw {

    @Test
    void shouldDelegateToMongoTemplate_andReturnResult() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          eq(PaymentEntity.class))).thenReturn(entity);

      var result = repository.findAndModify(new Query(), new Update());

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldReturnNull_whenMongoReturnsNull() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          eq(PaymentEntity.class))).thenReturn(null);

      var result = repository.findAndModify(new Query(), new Update());

      assertThat(result).isNull();
    }
  }

  // =========================================================================
  // findAndModifyWithStatus
  // =========================================================================

  @Nested
  class FindAndModifyWithStatus {

    @Test
    void shouldReturnEntity_whenTransitionSucceeds() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      var result = repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.SUCCEEDED);

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldReturnEntity_whenTransitionSucceeds_withUserId() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      var result = repository.findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.SUCCEEDED);

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldIncludeUserIdInQuery_whenProvided() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.SUCCEEDED);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject()).containsKey(USER_ID_FIELD_NAME);
    }

    @Test
    void shouldNotIncludeUserIdInQuery_whenNotProvided() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.SUCCEEDED);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject()).doesNotContainKey(USER_ID_FIELD_NAME);
    }

    @Test
    void shouldIncludeExpiresAtFilter_whenTargetIsNotInitiatedStatus() {
      var entity = entityWith(PaymentStatus.READY);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.INITIATING);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject()).containsKey("expiresAt");
    }

    @Test
    void shouldNotIncludeExpiresAtFilter_whenTargetIsTerminalStatus() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.SUCCEEDED);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject()).doesNotContainKey("expiresAt");
    }

    @Test
    void shouldThrowPaymentNotFoundException_whenPaymentDoesNotExist() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(false);

      assertThatThrownBy(() -> repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.SUCCEEDED))
          .isInstanceOf(PaymentNotFoundException.class);
    }

    @Test
    void shouldThrowPaymentNotFoundException_whenPaymentDoesNotExist_withUserId() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(false);

      assertThatThrownBy(() ->
          repository.findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.SUCCEEDED))
          .isInstanceOf(PaymentNotFoundException.class);
    }

    @Test
    void shouldThrowPaymentConflictException_whenPaymentExistsButTransitionNotAllowed() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);
      // exists query returns true → payment found, terminal target → no expiry check → conflict
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(true);

      assertThatThrownBy(() -> repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.SUCCEEDED))
          .isInstanceOf(PaymentConflictException.class);
    }

    @Test
    void shouldThrowPaymentExpiredException_whenPaymentIsExpired() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);
      // First exists() → payment found; second exists() (with expiresAt filter) → false → expired
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class)))
          .thenReturn(true)
          .thenReturn(false);

      // INITIATING is in NOT_INITIATED_STATUSES, so expiry check runs
      assertThatThrownBy(() -> repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.INITIATING))
          .isInstanceOf(PaymentExpiredException.class);
    }

    @Test
    void shouldExpirePayment_whenPaymentIsExpired() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class)))
          .thenReturn(null)   // findAndModifyWithStatus attempt
          .thenReturn(null);  // expirePayment call
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class)))
          .thenReturn(true)
          .thenReturn(false);

      assertThatThrownBy(() -> repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.INITIATING))
          .isInstanceOf(PaymentExpiredException.class);

      // expirePayment calls findAndModify without FindAndModifyOptions → verify it was called twice total
      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(mongoTemplate, org.mockito.Mockito.atLeastOnce())
          .findAndModify(queryCaptor.capture(), updateCaptor.capture(), eq(PaymentEntity.class));
      // The last findAndModify call (expirePayment) must set status to EXPIRED
      var lastUpdate = updateCaptor.getAllValues().getLast();
      assertThat(lastUpdate.getUpdateObject().get("$set"))
          .hasFieldOrPropertyWithValue("status", PaymentStatus.EXPIRED);
    }

    @ParameterizedTest
    @EnumSource(value = PaymentStatus.class, names = {"AWAITING_AMOUNT", "READY", "INITIATING"})
    void shouldIncludeExpiresAtFilter_forAllNotInitiatedStatuses(PaymentStatus targetStatus) {
      var entity = entityWith(PaymentStatus.PREPARING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.findAndModifyWithStatus(PAYMENT_ID, targetStatus);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject()).containsKey("expiresAt");
    }

    @Test
    void shouldSkipExpiresAtFilter_whenTargetIsAwaitingInput() {
      var entity = entityWith(PaymentStatus.READY);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.AWAITING_INPUT);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(), any(FindAndModifyOptions.class),
          eq(PaymentEntity.class));
      // Should NOT contain expiresAt filter because AWAITING_INPUT is the revival status
      assertThat(queryCaptor.getValue().getQueryObject()).doesNotContainKey("$or");
      assertThat(queryCaptor.getValue().getQueryObject()).doesNotContainKey("expiresAt");
    }

    @Test
    void shouldAllowExpiredPaymentTransition_toAwaitingInput() {
      // This test verifies that expired payments can transition to AWAITING_INPUT
      // without throwing PaymentExpiredException
      var entity = entityWith(PaymentStatus.AWAITING_INPUT);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      // Should not throw - expired payment can be revived by transitioning to AWAITING_INPUT
      var result = repository.findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.AWAITING_INPUT);

      assertThat(result).isSameAs(entity);
    }
  }

  // =========================================================================
  // getPaymentProvider
  // =========================================================================

  @Nested
  class GetPaymentProvider {

    @Test
    void shouldReturnProvider_whenPaymentFound() {
      var entity = entityWith(PaymentStatus.PENDING);
      entity.setProvider("liqpay");
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(entity);

      var provider = repository.getPaymentProvider(PAYMENT_ID);

      assertThat(provider).isEqualTo("liqpay");
    }

    @Test
    void shouldReturnProvider_whenPaymentFound_withUserId() {
      var entity = entityWith(PaymentStatus.PENDING);
      entity.setProvider("liqpay");
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(entity);

      var provider = repository.getPaymentProvider(PAYMENT_ID, USER_ID);

      assertThat(provider).isEqualTo("liqpay");
    }

    @Test
    void shouldThrowPaymentNotFoundException_whenPaymentNotFound() {
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(null);

      assertThatThrownBy(() -> repository.getPaymentProvider(PAYMENT_ID))
          .isInstanceOf(PaymentNotFoundException.class)
          .hasMessageContaining(PAYMENT_ID);
    }

    @Test
    void shouldIncludeUserIdInQuery_whenProvided() {
      var entity = entityWith(PaymentStatus.PENDING);
      entity.setProvider("liqpay");
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.getPaymentProvider(PAYMENT_ID, USER_ID);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findOne(queryCaptor.capture(), eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject().toJson())
          .contains(USER_ID);
    }
  }

  // =========================================================================
  // findByPaymentId
  // =========================================================================

  @Nested
  class FindByPaymentId {

    @Test
    void shouldReturnEntity_whenFound() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(entity);

      var result = repository.findByPaymentId(PAYMENT_ID);

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldReturnEntity_whenFound_withUserId() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(entity);

      var result = repository.findByPaymentId(PAYMENT_ID, USER_ID);

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldThrowPaymentNotFoundException_whenNotFound() {
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(null);

      assertThatThrownBy(() -> repository.findByPaymentId(PAYMENT_ID))
          .isInstanceOf(PaymentNotFoundException.class)
          .hasMessageContaining(PAYMENT_ID);
    }

    @Test
    void shouldThrowPaymentNotFoundException_whenNotFound_withUserId() {
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(null);

      assertThatThrownBy(() -> repository.findByPaymentId(PAYMENT_ID, USER_ID))
          .isInstanceOf(PaymentNotFoundException.class);
    }

    @Test
    void shouldIncludeUserIdInQuery_whenProvided() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.findByPaymentId(PAYMENT_ID, USER_ID);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findOne(queryCaptor.capture(), eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject().toJson())
          .contains(USER_ID);
    }

    @Test
    void shouldNotIncludeUserIdInQuery_whenNotProvided() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findOne(any(Query.class), eq(PaymentEntity.class))).thenReturn(entity);

      repository.findByPaymentId(PAYMENT_ID);

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findOne(queryCaptor.capture(), eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject().toJson())
          .doesNotContain(USER_ID_FIELD_NAME);
    }
  }

  // =========================================================================
  // findAndModifyWithLease
  // =========================================================================

  @Nested
  class FindAndModifyWithLease {

    @Test
    void shouldReturnClaimedPayment_whenEligiblePaymentExists() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      var now = LocalDateTime.now();
      var claimedUntil = now.plusMinutes(5);
      var result = repository.findAndModifyWithLease(now, CLAIM_ID, claimedUntil);

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldReturnNull_whenNoEligiblePayment() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);

      var result = repository.findAndModifyWithLease(LocalDateTime.now(), CLAIM_ID,
          LocalDateTime.now().plusMinutes(5));

      assertThat(result).isNull();
    }

    @Test
    void shouldSetClaimIdAndClaimedUntilInUpdate() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);

      var now = LocalDateTime.now();
      var claimedUntil = now.plusMinutes(5);
      repository.findAndModifyWithLease(now, CLAIM_ID, claimedUntil);

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(mongoTemplate).findAndModify(any(Query.class), updateCaptor.capture(),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class));

      @SuppressWarnings("unchecked")
      var setFields = (java.util.Map<String, Object>) updateCaptor.getValue().getUpdateObject().get("$set");
      assertThat(setFields).containsEntry("reconciliation.claimId", CLAIM_ID)
          .containsEntry("reconciliation.claimedUntil", claimedUntil);
    }

    @Test
    void shouldFilterByEligibleStatuses() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);

      repository.findAndModifyWithLease(LocalDateTime.now(), CLAIM_ID, LocalDateTime.now().plusMinutes(5));

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class));
      // Status filter uses $in with PaymentStatus values — inspect via Document key presence
      var queryDoc = queryCaptor.getValue().getQueryObject();
      assertThat(queryDoc).containsKey("status");
      @SuppressWarnings("unchecked")
      var statusFilter = (java.util.Map<String, Object>) queryDoc.get("status");
      assertThat(statusFilter).containsKey("$in");
      @SuppressWarnings("unchecked")
      var statuses = (java.util.List<Object>) statusFilter.get("$in");
      assertThat(statuses).containsExactlyInAnyOrder(
          PaymentStatus.INITIATING, PaymentStatus.PENDING, PaymentStatus.REVERSING);
    }
  }

  // =========================================================================
  // findAndModifyReconciliation
  // =========================================================================

  @Nested
  class FindAndModifyReconciliation {

    @Test
    void shouldReturnUpdatedEntity_whenClaimIdMatches() {
      var entity = entityWith(PaymentStatus.PENDING);
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(entity);

      var result = repository.findAndModifyReconciliation(PAYMENT_ID, CLAIM_ID, new Update());

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldReturnNull_whenClaimIdDoesNotMatch() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);

      var result = repository.findAndModifyReconciliation(PAYMENT_ID, CLAIM_ID, new Update());

      assertThat(result).isNull();
    }

    @Test
    void shouldAcceptNullClaimId_forCallbackPath() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);

      // Should not throw
      repository.findAndModifyReconciliation(PAYMENT_ID, null, new Update());

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class));
      assertThat(queryCaptor.getValue().getQueryObject().toJson())
          .contains("claimId");
    }

    @Test
    void shouldFilterByPaymentIdAndClaimId() {
      when(mongoTemplate.findAndModify(any(Query.class), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class))).thenReturn(null);

      repository.findAndModifyReconciliation(PAYMENT_ID, CLAIM_ID, new Update());

      var queryCaptor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findAndModify(queryCaptor.capture(), any(Update.class),
          any(FindAndModifyOptions.class), eq(PaymentEntity.class));
      var queryDoc = queryCaptor.getValue().getQueryObject();
      assertThat(queryDoc).containsKey(PAYMENT_ID_FIELD_NAME)
          .containsKey("reconciliation.claimId");
    }
  }

  // -------------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------------

  private static final String USER_ID_FIELD_NAME = "userId";
  private static final String PAYMENT_ID_FIELD_NAME = "paymentId";

  private PaymentEntity entityWith(PaymentStatus status) {
    return PaymentEntity.builder()
        .paymentId(PAYMENT_ID)
        .status(status)
        .reconciliation(PaymentEntity.Reconciliation.builder().build())
        .build();
  }
}
