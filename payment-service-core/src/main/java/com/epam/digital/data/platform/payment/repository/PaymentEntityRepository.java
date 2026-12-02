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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.jspecify.annotations.Nullable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.BasicUpdate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Repository
@RequiredArgsConstructor
public class PaymentEntityRepository {

  private static final String PAYMENT_ID_FIELD = "paymentId";
  private static final String USER_ID_FIELD = "userId";
  private static final String STATUS_FIELD = "status";
  private static final String EXPIRES_AT_FIELD = "expiresAt";
  private static final String CLAIM_ID_FIELD = "reconciliation.claimId";
  private static final String CLAIMED_UNTIL_FIELD = "reconciliation.claimedUntil";

  /**
   * Represents the set of {@link PaymentStatus} values that denote a payment process
   * which has not yet been initiated. These statuses indicate that the payment is
   * still in a preparatory or awaiting state and has not progressed to the initiation
   * phase of the payment lifecycle.
   *
   * <ul>
   *   <li>{@link PaymentStatus#AWAITING_AMOUNT} - The payment is awaiting further amount input before processing.</li>
   *   <li>{@link PaymentStatus#AWAITING_INPUT} - The payment is awaiting additional input for completion.</li>
   *   <li>{@link PaymentStatus#READY} - The payment is fully prepared but initiation is pending.</li>
   * </ul>
   * <p>
   * This collection is used to filter and classify payments based on their state
   * in workflows or processes that depend on identifying statuses preceding initiation.
   */
  private static final Set<PaymentStatus> NOT_INITIATED_STATUSES = Set.of(
      PaymentStatus.AWAITING_INPUT,
      PaymentStatus.AWAITING_AMOUNT,
      PaymentStatus.READY,
      PaymentStatus.INITIATING
  );

  private final MongoTemplate mongoTemplate;

  /**
   * Inserts a new PaymentEntity into the database if it does not already exist and returns the inserted entity.
   * If the entity already exists (based on the idempotency key), it retrieves and returns the existing record.
   *
   * @param paymentEntity the PaymentEntity object to be inserted into the database.
   *                      It must contain a valid idempotency key to ensure deduplication.
   * @return the PaymentEntity after being inserted or retrieved from the database.
   * @throws IllegalStateException if the PaymentEntity could not be created.
   */
  public PaymentEntity insert(PaymentEntity paymentEntity) {
    log.debug("Inserting payment with idempotencyKey: {}", paymentEntity.getIdempotencyKey());
    var query = Query.query(Criteria.where("idempotencyKey").is(paymentEntity.getIdempotencyKey()));

    var mongoDocument = new Document();
    mongoTemplate.getConverter().write(paymentEntity, mongoDocument);

    var updateDocument = new Document("$setOnInsert", mongoDocument);
    var update = new BasicUpdate(updateDocument);

    var options = FindAndModifyOptions.options().upsert(true).returnNew(true);

    var result = mongoTemplate.findAndModify(query, update, options, PaymentEntity.class);
    if (result == null) {
      throw new IllegalStateException("PaymentEntity wasn't created");
    }
    return result;
  }

  @Nullable
  public PaymentEntity findAndModify(Query query, Update update) {
    return mongoTemplate.findAndModify(query, update, PaymentEntity.class);
  }

  public PaymentEntity findAndModifyWithStatus(String paymentId, PaymentStatus newStatus)
      throws PaymentNotFoundException, PaymentConflictException, PaymentExpiredException {
    return findAndModifyWithStatus(paymentId, newStatus, new Update());
  }

  public PaymentEntity findAndModifyWithStatus(String paymentId, @Nullable String userId, PaymentStatus newStatus)
      throws PaymentNotFoundException, PaymentConflictException, PaymentExpiredException {
    return findAndModifyWithStatus(paymentId, userId, newStatus, new Update());
  }

  public PaymentEntity findAndModifyWithStatus(String paymentId, PaymentStatus newStatus, Update update)
      throws PaymentNotFoundException, PaymentConflictException, PaymentExpiredException {
    return findAndModifyWithStatus(paymentId, null, newStatus, update);
  }

  public PaymentEntity findAndModifyWithStatus(
      String paymentId,
      @Nullable String userId,
      PaymentStatus newStatus,
      Update update)
      throws PaymentNotFoundException, PaymentConflictException, PaymentExpiredException {
    log.debug("Updating payment status to {} for paymentId: {}", newStatus, paymentId);
    var allowedSources = PaymentStatus.getAllowedSources(newStatus);
    var query = new Query()
        .addCriteria(Criteria.where(PAYMENT_ID_FIELD).eq(paymentId))
        .addCriteria(Criteria.where(STATUS_FIELD).in(allowedSources));
    if (Objects.nonNull(userId)) {
      query.addCriteria(Criteria.where(USER_ID_FIELD).eq(userId));
    }

    // Skip expiration check for AWAITING_INPUT (allows revival)
    if (NOT_INITIATED_STATUSES.contains(newStatus) && newStatus != PaymentStatus.AWAITING_INPUT) {
      query.addCriteria(Criteria.where(EXPIRES_AT_FIELD).gte(LocalDateTime.now()));
    }

    update.set(STATUS_FIELD, newStatus);

    var result = mongoTemplate.findAndModify(query, withAuditFields(update),
        FindAndModifyOptions.options().returnNew(true), PaymentEntity.class);
    if (result == null) {
      throw getFailUpdateCause(paymentId, userId, newStatus);
    }
    return result;
  }

  /**
   * Retrieves the payment provider associated with the given paymentId.
   * Queries the database for a PaymentEntity with the specified paymentId
   * and returns the provider field. Throws an exception if the payment
   * cannot be found.
   *
   * @param paymentId the unique identifier of the payment to retrieve the provider for.
   *                  Must not be null or empty.
   * @return the provider associated with the specified paymentId.
   * @throws PaymentNotFoundException if no PaymentEntity with the given paymentId is found.
   */
  public String getPaymentProvider(String paymentId) throws PaymentNotFoundException {
    return getPaymentProvider(paymentId, null);
  }

  public String getPaymentProvider(String paymentId, @Nullable String userId) throws PaymentNotFoundException {
    log.debug("Fetching provider for paymentId: {}", paymentId);
    var query = Query.query(Criteria.where(PAYMENT_ID_FIELD).is(paymentId));
    if (Objects.nonNull(userId)) {
      query.addCriteria(Criteria.where(USER_ID_FIELD).eq(userId));
    }
    query.fields().include("provider");

    var result = mongoTemplate.findOne(query, PaymentEntity.class);
    if (result == null) {
      throw new PaymentNotFoundException(paymentId, "Payment not found for paymentId: " + paymentId);
    }
    return result.getProvider();
  }

  public PaymentEntity findByPaymentId(String paymentId) throws PaymentNotFoundException {
    return findByPaymentId(paymentId, null);
  }

  public PaymentEntity findByPaymentId(String paymentId, @Nullable String userId) throws PaymentNotFoundException {
    log.debug("Fetching payment for paymentId: {}", paymentId);
    var query = Query.query(Criteria.where(PAYMENT_ID_FIELD).is(paymentId));
    if (Objects.nonNull(userId)) {
      query.addCriteria(Criteria.where(USER_ID_FIELD).eq(userId));
    }
    var result = mongoTemplate.findOne(query, PaymentEntity.class);
    if (Objects.isNull(result)) {
      throw new PaymentNotFoundException(paymentId, "Payment not found for paymentId: " + paymentId);
    }
    return result;
  }

  /**
   * Atomically claims a single {@link PaymentEntity} for reconciliation processing.
   *
   * <p>Finds the oldest due payment (by {@code reconciliation.nextAt}) whose lease is either
   * unclaimed or expired, and stamps the caller's {@code claimId} and {@code claimedUntil}
   * onto it in a single {@code findAndModify} operation. This ensures only one worker
   * can process a given payment at a time even under concurrent execution.
   *
   * <p>Eligible payments must satisfy all the following:
   * <ul>
   *   <li>{@code status} is one of {@code INITIATING}, {@code PENDING}, or {@code REVERSING}</li>
   *   <li>{@code reconciliation.nextAt} &le; {@code now}</li>
   *   <li>{@code reconciliation.claimedUntil} is {@code null} (unclaimed) or &le; {@code now} (expired)</li>
   * </ul>
   *
   * @param now          the current timestamp used as the upper bound for {@code nextAt}
   *                     and the expiry check for {@code claimedUntil}.
   * @param claimId      a unique identifier for the calling worker instance.
   * @param claimedUntil the timestamp until which the lease is held by this worker.
   * @return the claimed {@link PaymentEntity} with updated lease fields, or {@code null}
   * if no eligible payment is available.
   */
  @Nullable
  public PaymentEntity findAndModifyWithLease(LocalDateTime now, String claimId, LocalDateTime claimedUntil) {
    var query = new Query()
        .addCriteria(Criteria.where(STATUS_FIELD)
            .in(PaymentStatus.INITIATING, PaymentStatus.PENDING, PaymentStatus.REVERSING))
        .addCriteria(Criteria.where("reconciliation.nextAt").lte(now))
        .addCriteria(new Criteria().orOperator(
            Criteria.where(CLAIMED_UNTIL_FIELD).isNull(),
            Criteria.where(CLAIMED_UNTIL_FIELD).lte(now)))
        .with(Sort.by("reconciliation.nextAt"));

    var update = new Update()
        .set(CLAIM_ID_FIELD, claimId)
        .set(CLAIMED_UNTIL_FIELD, claimedUntil);

    return mongoTemplate.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true),
        PaymentEntity.class);
  }

  /**
   * Atomically updates reconciliation scheduling fields for a payment identified by {@code paymentId},
   * guarded by an optional {@code claimId} ownership check.
   *
   * <p>Used by the {@code PaymentStateProcessor} to reschedule or release the reconciliation lease
   * after a provider observation without changing the payment's canonical status. Two cases:
   *
   * <ul>
   *   <li><b>Reconciliation source:</b> {@code claimId} is non-null. The update is applied only if
   *       the stored {@code reconciliation.claimId} matches, preventing a worker from overwriting
   *       a lease it no longer owns.</li>
   *   <li><b>Callback source (no active lease):</b> {@code claimId} is {@code null}. The update
   *       is applied only if no active lease exists ({@code reconciliation.claimId} is null),
   *       preventing a callback from evicting an active worker lease.</li>
   * </ul>
   *
   * @param paymentId the payment to update.
   * @param claimId   the expected current {@code reconciliation.claimId}; {@code null} when called
   *                  from a callback path (matches only documents with no active lease).
   * @param update    the reconciliation fields to apply (e.g. {@code nextAt}, {@code claimId},
   *                  {@code claimedUntil}).
   * @return the updated {@link PaymentEntity}, or {@code null} if the claimId guard did not match.
   */
  @Nullable
  public PaymentEntity findAndModifyReconciliation(String paymentId, @Nullable String claimId, Update update) {
    log.debug("Updating reconciliation for paymentId: {}, claimId: {}", paymentId, claimId);
    var query = new Query()
        .addCriteria(Criteria.where(PAYMENT_ID_FIELD).eq(paymentId))
        .addCriteria(Criteria.where(CLAIM_ID_FIELD).is(claimId));

    return mongoTemplate.findAndModify(query, update, FindAndModifyOptions.options().returnNew(true),
        PaymentEntity.class);
  }

  private RuntimeException getFailUpdateCause(String paymentId, @Nullable String userId, PaymentStatus newStatus) {
    // Updating payment is failed so check the cause
    var existQuery = Query.query(Criteria.where(PAYMENT_ID_FIELD).eq(paymentId));
    if (Objects.nonNull(userId)) {
      existQuery.addCriteria(Criteria.where(USER_ID_FIELD).eq(userId));
    }
    // Check if the payment exists and is available for the current user
    if (mongoTemplate.exists(existQuery, PaymentEntity.class)) {
      // Payment exists, check if the payment is expired
      if (NOT_INITIATED_STATUSES.contains(newStatus)) {
        existQuery.addCriteria(Criteria.where(EXPIRES_AT_FIELD).gte(LocalDateTime.now()));
        if (!mongoTemplate.exists(existQuery, PaymentEntity.class)) {
          // Payment is expired, update the status to EXPIRED
          expirePayment(paymentId);
          return new PaymentExpiredException("Payment expired");
        }
      }
      // Payment is not expired, so the status transition is not allowed
      return new PaymentConflictException(newStatus);
    }
    // The payment doesn't exist or not available for current user
    return new PaymentNotFoundException(paymentId, "Payment not found for paymentId: " + paymentId);
  }

  private void expirePayment(String paymentId) {
    var query = Query.query(Criteria.where(PAYMENT_ID_FIELD).eq(paymentId));
    var update = new Update().set(STATUS_FIELD, PaymentStatus.EXPIRED);
    mongoTemplate.findAndModify(query, withAuditFields(update), PaymentEntity.class);
  }

  private Update withAuditFields(Update update) {
    return update.set("updatedAt", LocalDateTime.now())
        .inc("version", 1);
  }
}
