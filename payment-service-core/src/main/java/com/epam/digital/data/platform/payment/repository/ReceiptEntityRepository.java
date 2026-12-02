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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

@Slf4j
@Repository
@RequiredArgsConstructor
public class ReceiptEntityRepository {

  private final MongoTemplate mongoTemplate;

  public void save(ReceiptEntity receiptEntity) {
    log.debug("Saving receipt for paymentId: {}", receiptEntity.getPaymentId());
    mongoTemplate.save(receiptEntity);
  }

  public ReceiptEntity findByPaymentId(String userId, String paymentId) {
    var paymentQuery = Query.query(Criteria.where("paymentId").is(paymentId))
      .addCriteria(Criteria.where("userId").is(userId));
    if (!mongoTemplate.exists(paymentQuery, PaymentEntity.class)) {
      throw new ReceiptNotFoundException(paymentId, "Payment not found for paymentId: " + paymentId);
    }

    var query = Query.query(Criteria.where("paymentId").is(paymentId));
    var result = mongoTemplate.findOne(query, ReceiptEntity.class);
    if (result == null) {
      throw new ReceiptNotFoundException(paymentId, "Receipt not found for paymentId: " + paymentId);
    }
    return result;
  }

}
