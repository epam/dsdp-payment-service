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

import com.epam.digital.data.platform.payment.exception.ReceiptNotFoundException;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.ReceiptEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReceiptEntityRepositoryTest {

  private static final String USER_ID = "user-42";
  private static final String PAYMENT_ID = "pay-001";

  @Mock
  private MongoTemplate mongoTemplate;

  private ReceiptEntityRepository repository;

  @BeforeEach
  void setUp() {
    repository = new ReceiptEntityRepository(mongoTemplate);
  }

  // =========================================================================
  // save
  // =========================================================================

  @Nested
  class Save {

    @Test
    void shouldDelegateToMongoTemplate() {
      var entity = receiptEntity();

      repository.save(entity);

      verify(mongoTemplate).save(entity);
    }
  }

  // =========================================================================
  // findByPaymentId
  // =========================================================================

  @Nested
  class FindByPaymentId {

    @Test
    void shouldReturnEntity_whenPaymentAndReceiptExist() {
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(true);
      var entity = receiptEntity();
      when(mongoTemplate.findOne(any(Query.class), eq(ReceiptEntity.class))).thenReturn(entity);

      var result = repository.findByPaymentId(USER_ID, PAYMENT_ID);

      assertThat(result).isSameAs(entity);
    }

    @Test
    void shouldThrow_whenPaymentNotFoundForUser() {
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(false);

      assertThatThrownBy(() -> repository.findByPaymentId(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class)
        .hasMessage("Payment not found for paymentId: " + PAYMENT_ID);
    }

    @Test
    void shouldThrow_whenReceiptNotFound() {
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(true);
      when(mongoTemplate.findOne(any(Query.class), eq(ReceiptEntity.class))).thenReturn(null);

      assertThatThrownBy(() -> repository.findByPaymentId(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class)
        .hasMessage("Receipt not found for paymentId: " + PAYMENT_ID);
    }

    @Test
    void shouldCheckPaymentByPaymentIdAndUserId() {
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(true);
      when(mongoTemplate.findOne(any(Query.class), eq(ReceiptEntity.class))).thenReturn(receiptEntity());

      repository.findByPaymentId(USER_ID, PAYMENT_ID);

      var captor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).exists(captor.capture(), eq(PaymentEntity.class));
      assertThat(captor.getValue().getQueryObject())
        .containsEntry("paymentId", PAYMENT_ID)
        .containsEntry("userId", USER_ID)
        .hasSize(2);
    }

    @Test
    void shouldQueryReceiptByPaymentIdOnly() {
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(true);
      when(mongoTemplate.findOne(any(Query.class), eq(ReceiptEntity.class))).thenReturn(receiptEntity());

      repository.findByPaymentId(USER_ID, PAYMENT_ID);

      var captor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findOne(captor.capture(), eq(ReceiptEntity.class));
      assertThat(captor.getValue().getQueryObject())
        .containsExactly(entry("paymentId", PAYMENT_ID));
    }

    @Test
    void receiptQueryMustNeverContainNullValues() {
      when(mongoTemplate.exists(any(Query.class), eq(PaymentEntity.class))).thenReturn(true);
      when(mongoTemplate.findOne(any(Query.class), eq(ReceiptEntity.class))).thenReturn(receiptEntity());

      repository.findByPaymentId(USER_ID, PAYMENT_ID);

      var captor = ArgumentCaptor.forClass(Query.class);
      verify(mongoTemplate).findOne(captor.capture(), eq(ReceiptEntity.class));
      assertThat(captor.getValue().getQueryObject().values()).doesNotContainNull();
    }
  }

  private ReceiptEntity receiptEntity() {
    return ReceiptEntity.builder()
      .paymentId(PAYMENT_ID)
      .provider("test-provider")
      .build();
  }
}