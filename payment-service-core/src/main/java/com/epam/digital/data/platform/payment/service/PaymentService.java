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

package com.epam.digital.data.platform.payment.service;

import com.epam.digital.data.platform.payment.audit.PaymentAuditFacade;
import com.epam.digital.data.platform.payment.config.PaymentConfigurationProperties;
import com.epam.digital.data.platform.payment.exception.PaymentConflictException;
import com.epam.digital.data.platform.payment.exception.PaymentProviderException;
import com.epam.digital.data.platform.payment.exception.UnprocessableAmountException;
import com.epam.digital.data.platform.payment.mapper.PaymentMapper;
import com.epam.digital.data.platform.payment.model.AwaitingInputPaymentDto;
import com.epam.digital.data.platform.payment.model.ConfirmAmountRequest;
import com.epam.digital.data.platform.payment.model.ConfirmAmountResponse;
import com.epam.digital.data.platform.payment.model.InitiatePaymentRequest;
import com.epam.digital.data.platform.payment.model.InitiatePaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentAmountDto;
import com.epam.digital.data.platform.payment.model.PaymentAmountRequest;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.model.PaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.PaymentSummaryRequest;
import com.epam.digital.data.platform.payment.model.PaymentSummaryResponse;
import com.epam.digital.data.platform.payment.repository.PaymentEntityRepository;
import com.epam.digital.data.platform.payment.util.SecurityContextUtils;
import com.epam.digital.data.platform.starter.audit.model.Status;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;

@RequiredArgsConstructor
@Service
@Slf4j
public class PaymentService {

  private static final String EXPIRES_AT_FIELD = "expiresAt";

  private final PaymentEntityRepository paymentEntityRepository;
  private final PaymentConfigurationProperties paymentConfigurationProperties;
  private final PaymentMapper mapper;
  private final ReconciliationService reconciliationService;

  private final Map<String, PaymentProviderAdapter> paymentProviderAdapters;
  private final PaymentAuditFacade auditFacade;

  public PaymentSummaryResponse create(String userId, PaymentSummaryRequest request) {
    log.info("Init payment for serviceId: {}, provider: {}", request.getServiceId(), request.getProvider());

    var paymentEntity = mapper.toPaymentEntity(request, paymentConfigurationProperties.clientId(), LocalDateTime.now());
    paymentEntity.setUserId(userId);
    paymentEntity = paymentEntityRepository.insert(paymentEntity);

    if (!paymentEntity.getStatus().equals(PaymentStatus.PREPARING)) {
      log.debug("Payment with idempotencyKey: {} already exists", request.getIdempotencyKey());
      try {
        return getExistingPaymentSummary(request, paymentEntity);
      } catch (PaymentConflictException e) {
        auditFacade.auditPaymentCreated(paymentEntity, Status.FAILURE.name(), "IDEMPOTENCY_CONFLICT");
        throw e;
      }
    }

    var paymentProviderAdapter = getPaymentProviderAdapter(request.getProvider());
    var paymentProviderPaymentDto = mapper.toPaymentProviderPaymentDto(paymentEntity);
    try {
      paymentProviderPaymentDto.setAdditionalProperties(request.getAdditionalProperties());
      var awaitingInputPaymentDto = paymentProviderAdapter.preparePayment(paymentProviderPaymentDto);
      updatePayment(awaitingInputPaymentDto);
      auditFacade.auditPaymentCreated(paymentEntity, Status.SUCCESS.name(), null);
      return mapper.toPaymentSummaryResponse(awaitingInputPaymentDto);
    } catch (PaymentProviderException e) {
      paymentEntityRepository.findAndModifyWithStatus(paymentEntity.getPaymentId(), PaymentStatus.FAILED);
      throw e;
    }
  }

  public PaymentSummaryResponse confirmInput(String paymentId, JsonNode request) {
    var payment = returnPaymentToAwaitingInput(paymentId);
    var provider = payment.getProvider();
    var paymentProviderAdapter = getPaymentProviderAdapter(provider);
    try {
      var awaitingInputPaymentDto = paymentProviderAdapter.confirmPayment(paymentId, request);

      updatePayment(awaitingInputPaymentDto);
      auditFacade.auditPaymentInputConfirmed(payment, Status.SUCCESS.name(), new HashSet<>(request.propertyNames()));
      return mapper.toPaymentSummaryResponse(awaitingInputPaymentDto);
    } catch (Exception e) {
      auditFacade.auditPaymentInputConfirmed(payment, Status.FAILURE.name(), new HashSet<>(request.propertyNames()));
      throw e;
    }
  }

  public ConfirmAmountResponse confirmAmount(String paymentId, ConfirmAmountRequest request) {
    var payment = returnPaymentToAwaitingAmount(paymentId);

    var paymentAmount = payment.getAmount();
    if (Objects.isNull(paymentAmount)) {
      throw new IllegalStateException("Payment amount is not set");
    }

    var requestAmount = request.getAmount();
    var newAmountMinor = resolveAndValidateAmount(requestAmount, paymentAmount);

    var newAmountDto = mapper.copy(paymentAmount);
    newAmountDto.setAmountMinor(newAmountMinor);

    var paymentProviderAdapter = getPaymentProviderAdapter(payment.getProvider());
    var amountWithFee = paymentProviderAdapter.calculateFee(paymentId, newAmountDto, request.getAdditionalProperties());

    try {
      updatePaymentWithFee(paymentId, amountWithFee, !payment.isAdditionalInputRequired());
      auditFacade.auditPaymentAmountConfirmed(payment, amountWithFee, Status.SUCCESS.name());
      return mapper.toConfirmAmountResponse(paymentId, amountWithFee);
    } catch (Exception e){
      auditFacade.auditPaymentAmountConfirmed(payment, amountWithFee, Status.FAILURE.name());
      throw e;
    }
  }

  /**
   * Resolves the final amount in minor units from the request and validates it
   * against the constraints carried by the existing payment amount.
   *
   * <p>Rules applied in order:
   * <ol>
   *   <li>If {@code requestAmount} is {@code null} — use the payment's own amount; currency is implicitly correct.</li>
   *   <li>Currency must not differ from the payment's currency.</li>
   *   <li>If partial payment is <em>not</em> allowed — the requested amount must equal the payment amount.</li>
   *   <li>If partial payment <em>is</em> allowed — the requested amount must be within [{@code minAmount},
   *   {@code maxAmount}].</li>
   * </ol>
   *
   * @param requestAmount the amount submitted by the client, or {@code null} to accept the payment amount as-is.
   * @param paymentAmount the amount stored on the payment entity.
   * @return the resolved amount in minor units to use for fee calculation.
   * @throws IllegalArgumentException if any constraint is violated.
   */
  private Integer resolveAndValidateAmount(
      @Nullable PaymentAmountRequest requestAmount,
      PaymentAmountDto paymentAmount) {
    if (Objects.isNull(requestAmount)) {
      return paymentAmount.getAmountMinor();
    }

    if (!Objects.equals(requestAmount.getCurrency(), paymentAmount.getCurrency())) {
      throw UnprocessableAmountException.currencyMismatch("Currency must not be changed");
    }

    var newAmountMinor = requestAmount.getAmountMinor();

    if (!paymentAmount.isPartialPaymentAllowed()) {
      if (!Objects.equals(newAmountMinor, paymentAmount.getAmountMinor())) {
        throw UnprocessableAmountException.partialPaymentNotAllowed(
            "Amount must not be changed when partial payment is not allowed");
      }
      return newAmountMinor;
    }

    var minAmountMinor = paymentAmount.getMinAmountMinor();
    if (minAmountMinor != null && newAmountMinor < minAmountMinor) {
      var minAmount = paymentAmount.getMinAmount();
      var newAmount = requestAmount.getAmount();
      throw UnprocessableAmountException.minimalAmountNotReached(minAmount, newAmount,
          "Amount %s is below the minimum allowed %s".formatted(newAmount, minAmount));
    }
    var maxAmountMinor = paymentAmount.getMaxAmountMinor();
    if (maxAmountMinor != null && newAmountMinor > maxAmountMinor) {
      var maxAmount = paymentAmount.getMaxAmount();
      var newAmount = requestAmount.getAmount();
      throw UnprocessableAmountException.maximalAmountExceeded(maxAmount, newAmount,
          "Amount %s exceeds the maximum allowed %s".formatted(newAmount, maxAmount));
    }

    return newAmountMinor;
  }

  public InitiatePaymentResponse initiatePayment(String paymentId, InitiatePaymentRequest request) {
    PaymentEntity payment;
    try {
      payment = movePaymentToInitiating(paymentId);
      auditFacade.auditPaymentInitiationRequested(payment, Status.SUCCESS.name(), null);
    } catch (Exception e) {
      auditFacade.auditPaymentInitiationRequestedFailure(paymentId, SecurityContextUtils.getCurrentUserId(),
          Status.FAILURE.name());
      throw e;
    }

    var paymentProviderAdapter = getPaymentProviderAdapter(payment.getProvider());

    var startNanos = System.nanoTime();
    try {
      var initiatePaymentDto = paymentProviderAdapter.initiatePayment(paymentId, request.getRedirectUrl(),
          request.getAdditionalProperties());
      updatePaymentWithProviderData(paymentId, initiatePaymentDto.getPaymentProviderDataDto());
      auditFacade.auditProviderRequestExecuted(payment, initiatePaymentDto.getTransactionId(), Status.SUCCESS.name(),
          null, null, null, (System.nanoTime() - startNanos) / 1_000_000);
      return mapper.toInitiatePaymentResponse(initiatePaymentDto);
    } catch (PaymentProviderException e) {
      auditFacade.auditProviderRequestExecuted(payment, null, Status.FAILURE.name(), "ERROR",
          e.getHttpStatusCode(), null, (System.nanoTime() - startNanos) / 1_000_000);
      throw e;
    }
  }

  private PaymentEntity movePaymentToInitiating(String paymentId) {
    var update = new Update()
        .set("reconciliation.nextAt", reconciliationService.nextAt(Duration.ZERO))
        .set("reconciliation.attempts", 0);

    return paymentEntityRepository.findAndModifyWithStatus(paymentId, SecurityContextUtils.getCurrentUserId(),
        PaymentStatus.INITIATING, update);
  }

  public PaymentResponse getPayment(String paymentId) {
    var paymentEntity = paymentEntityRepository.findByPaymentId(paymentId, SecurityContextUtils.getCurrentUserId());
    return mapper.toPaymentResponse(paymentEntity);
  }

  /**
   * Cancels a payment identified by {@code paymentId} on behalf of the currently authenticated user.
   *
   * <p>Only payments in cancellable states ({@code AWAITING_INPUT}, {@code AWAITING_AMOUNT},
   * {@code READY}) can be cancelled. Attempting to cancel a payment in any other state will result
   * in a {@link PaymentConflictException} thrown by the repository layer.
   *
   * <p>An audit event is emitted after the status transition, recording the previous status
   * and the outcome of the operation.
   *
   * @param paymentId the unique identifier of the payment to cancel
   * @throws com.epam.digital.data.platform.payment.exception.PaymentNotFoundException if no payment
   *     with the given {@code paymentId} belonging to the current user exists
   * @throws PaymentConflictException if the payment is in a state that does not allow cancellation
   */
  public void cancel(String paymentId) {
    var userId = SecurityContextUtils.getCurrentUserId();
    var payment = paymentEntityRepository.findByPaymentId(paymentId, userId);
    var previousStatus = payment.getStatus();
    try {
      paymentEntityRepository.findAndModifyWithStatus(paymentId, userId, PaymentStatus.CANCELLED);
      auditFacade.auditPaymentCancelled(payment, previousStatus, Status.SUCCESS.name());
    } catch (Exception e) {
      auditFacade.auditPaymentCancelled(payment, previousStatus, Status.FAILURE.name());
      throw e;
    }
  }

  private PaymentSummaryResponse getExistingPaymentSummary(
      PaymentSummaryRequest paymentSummaryRequest,
      PaymentEntity existingPayment
  ) {
    if (paymentSummaryRequest.getServiceId().equals(existingPayment.getServiceId()) &&
        paymentSummaryRequest.getProvider().equals(existingPayment.getProvider())) {
      return mapper.toPaymentSummaryResponse(existingPayment);
    }
    log.warn("Payment serviceId or provider do not match for idempotencyKey: {}", existingPayment.getIdempotencyKey());
    throw new PaymentConflictException("Payment serviceId and provider do not match");
  }

  private PaymentProviderAdapter getPaymentProviderAdapter(String provider) {
    var result = paymentProviderAdapters.get(provider);
    if (result == null) {
      throw new IllegalArgumentException("Payment provider not found");
    }
    return result;
  }

  private void updatePayment(AwaitingInputPaymentDto awaitingInputPaymentDto) {
    var newStatus = awaitingInputPaymentDto.isAdditionalInputRequired()
        ? PaymentStatus.AWAITING_INPUT : PaymentStatus.AWAITING_AMOUNT;

    var expiresAt = LocalDateTime.now().plus(paymentConfigurationProperties.expirationPeriod());

    var update = new Update()
        .set("status", PaymentStatus.AWAITING_AMOUNT)
        .set("amount", awaitingInputPaymentDto.getAmount())
        .set("additionalInputRequired", awaitingInputPaymentDto.isAdditionalInputRequired())
        .set("additionalInputSchema", awaitingInputPaymentDto.getAdditionalInputSchema())
        .set(EXPIRES_AT_FIELD, expiresAt);
    if (awaitingInputPaymentDto.getPaymentProviderDataDto() != null) {
      update.set("providerData", awaitingInputPaymentDto.getPaymentProviderDataDto());
    }

    paymentEntityRepository.findAndModifyWithStatus(awaitingInputPaymentDto.getPaymentId(), newStatus, update);
  }

  private PaymentEntity returnPaymentToAwaitingInput(String paymentId) {
    var userId = SecurityContextUtils.getCurrentUserId();
    var payment = paymentEntityRepository.findByPaymentId(paymentId, userId);
    if (payment.getStatus() == PaymentStatus.AWAITING_INPUT) {
      return payment;
    }

    // Renew expiration - repository will skip expiration check for AWAITING_INPUT target
    var expiresAt = LocalDateTime.now().plus(paymentConfigurationProperties.expirationPeriod());
    var update = new Update().set(EXPIRES_AT_FIELD, expiresAt);

    return paymentEntityRepository.findAndModifyWithStatus(
        paymentId, userId, PaymentStatus.AWAITING_INPUT, update
    );
  }

  private PaymentEntity returnPaymentToAwaitingAmount(String paymentId) {
    var userId = SecurityContextUtils.getCurrentUserId();
    var payment = paymentEntityRepository.findByPaymentId(paymentId, userId);
    if (payment.getStatus() == PaymentStatus.AWAITING_AMOUNT) {
      return payment;
    }
    if (payment.getStatus() == PaymentStatus.READY) {
      // return the payment to AWAITING_AMOUNT status if it is in READY status.
      return paymentEntityRepository.findAndModifyWithStatus(paymentId, userId, PaymentStatus.AWAITING_AMOUNT);
    } else {
      throw new PaymentConflictException(PaymentStatus.AWAITING_AMOUNT);
    }
  }

  private void updatePaymentWithFee(String paymentId, PaymentAmountDto amountWithFee, boolean renewExpiresAt) {
    var update = new Update()
        .set("amount", amountWithFee);

    if (renewExpiresAt) {
      update.set(EXPIRES_AT_FIELD, LocalDateTime.now().plus(paymentConfigurationProperties.expirationPeriod()));
    }

    paymentEntityRepository.findAndModifyWithStatus(paymentId, PaymentStatus.READY, update);
  }

  private void updatePaymentWithProviderData(String paymentId, PaymentProviderDataDto providerData) {
    try {
      var update = new Update().set("providerData", providerData);
      paymentEntityRepository.findAndModifyWithStatus(paymentId, PaymentStatus.PENDING, update);
    } catch (PaymentConflictException e) {
      log.trace("Payment already has status: {}.", PaymentStatus.PENDING, e);
    }
  }
}
