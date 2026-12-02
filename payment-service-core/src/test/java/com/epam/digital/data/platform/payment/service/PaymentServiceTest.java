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
import com.epam.digital.data.platform.payment.model.InitiatePaymentDto;
import com.epam.digital.data.platform.payment.model.InitiatePaymentRequest;
import com.epam.digital.data.platform.payment.model.InitiatePaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentAmountDto;
import com.epam.digital.data.platform.payment.model.PaymentAmountRequest;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.model.PaymentProviderPaymentDto;
import com.epam.digital.data.platform.payment.model.PaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.PaymentSummaryRequest;
import com.epam.digital.data.platform.payment.model.PaymentSummaryResponse;
import com.epam.digital.data.platform.payment.repository.PaymentEntityRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import tools.jackson.databind.node.JsonNodeFactory;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PaymentServiceTest {

  private static final String USER_ID = "user-99";
  private static final String PAYMENT_ID = "pay-001";
  private static final String PROVIDER = "test-provider";
  private static final String SERVICE_ID = "svc-42";
  private static final String CLIENT_ID = "svc-42";
  private static final String IDEMPOTENCY_KEY = "idem-key-001";

  @Mock
  private PaymentEntityRepository paymentEntityRepository;
  @Mock
  private PaymentConfigurationProperties paymentConfigurationProperties;
  @Mock
  private PaymentMapper mapper;
  @Mock
  private ReconciliationService reconciliationService;
  @Mock
  private PaymentProviderAdapter adapter;
  @Mock
  private PaymentAuditFacade auditFacade;

  private PaymentService paymentService;

  @BeforeEach
  void setUp() {
    paymentService = new PaymentService(
        paymentEntityRepository,
        paymentConfigurationProperties,
        mapper,
        reconciliationService,
        Map.of(PROVIDER, adapter),
        auditFacade
    );
    var principal = new User(USER_ID, "", Collections.emptyList());
    var auth = new UsernamePasswordAuthenticationToken(principal, null, Collections.emptyList());
    SecurityContextHolder.getContext().setAuthentication(auth);

    lenient().doReturn(CLIENT_ID)
        .when(paymentConfigurationProperties).clientId();
    lenient().doReturn(Duration.ofMinutes(10))
        .when(paymentConfigurationProperties).expirationPeriod();
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  // =========================================================================
  // create
  // =========================================================================

  @Nested
  class Create {

    @Test
    void shouldPrepareNewPaymentAndReturnSummaryResponse() {
      var request = summaryRequest();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PREPARING);
      var providerPaymentDto = PaymentProviderPaymentDto.builder().paymentId(PAYMENT_ID).build();
      var awaitingDto = awaitingInputDto(false);
      var expectedResponse = new PaymentSummaryResponse();

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class)))
          .thenReturn(entity);
      when(paymentEntityRepository.insert(entity)).thenReturn(entity);
      when(mapper.toPaymentProviderPaymentDto(entity)).thenReturn(providerPaymentDto);
      when(adapter.preparePayment(providerPaymentDto)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(expectedResponse);

      var result = paymentService.create(USER_ID, request);

      assertThat(result).isSameAs(expectedResponse);
      verify(paymentEntityRepository).insert(entity);
      verify(adapter).preparePayment(providerPaymentDto);
    }

    @Test
    void shouldReturnExistingPaymentSummary_whenIdempotencyKeyAlreadyExists_andServiceIdAndProviderMatch() {
      var request = summaryRequest();
      var existingEntity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_AMOUNT);
      var expectedResponse = new PaymentSummaryResponse();

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class)))
          .thenReturn(existingEntity);
      when(paymentEntityRepository.insert(existingEntity)).thenReturn(existingEntity);
      when(mapper.toPaymentSummaryResponse(existingEntity)).thenReturn(expectedResponse);

      var result = paymentService.create(USER_ID, request);

      assertThat(result).isSameAs(expectedResponse);
      verify(adapter, never()).preparePayment(any());
    }

    @Test
    void shouldThrowPaymentConflictException_whenExistingPaymentHasDifferentServiceId() {
      var request = summaryRequest();
      var existingEntity = entityWithStatus(PROVIDER, "other-service", PaymentStatus.AWAITING_AMOUNT);

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class)))
          .thenReturn(existingEntity);
      when(paymentEntityRepository.insert(existingEntity)).thenReturn(existingEntity);

      assertThatThrownBy(() -> paymentService.create(USER_ID, request))
          .isInstanceOf(PaymentConflictException.class)
          .hasMessageContaining("Payment serviceId and provider do not match");
    }

    @Test
    void shouldThrowPaymentConflictException_whenExistingPaymentHasDifferentProvider() {
      var request = summaryRequest();
      var existingEntity = entityWithStatus("other-provider", SERVICE_ID, PaymentStatus.AWAITING_AMOUNT);

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class)))
          .thenReturn(existingEntity);
      when(paymentEntityRepository.insert(existingEntity)).thenReturn(existingEntity);

      assertThatThrownBy(() -> paymentService.create(USER_ID, request))
          .isInstanceOf(PaymentConflictException.class)
          .hasMessageContaining("Payment serviceId and provider do not match");
    }

    @Test
    void shouldMarkPaymentAsFailed_andRethrow_whenProviderThrowsPaymentProviderException() {
      var request = summaryRequest();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PREPARING);
      var providerPaymentDto = PaymentProviderPaymentDto.builder().paymentId(PAYMENT_ID).build();

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class)))
          .thenReturn(entity);
      when(paymentEntityRepository.insert(entity)).thenReturn(entity);
      when(mapper.toPaymentProviderPaymentDto(entity)).thenReturn(providerPaymentDto);
      when(adapter.preparePayment(providerPaymentDto))
          .thenThrow(new PaymentProviderException(500, "PROVIDER_ERROR", "Provider error"));

      assertThatThrownBy(() -> paymentService.create(USER_ID, request))
          .isInstanceOf(PaymentProviderException.class);

      verify(paymentEntityRepository).findAndModifyWithStatus(PAYMENT_ID, PaymentStatus.FAILED);
    }

    @Test
    void shouldThrowIllegalArgumentException_whenProviderNotRegistered() {
      var request = summaryRequest();
      request.setProvider("unknown-provider");
      var entity = entityWithStatus("unknown-provider", SERVICE_ID, PaymentStatus.PREPARING);

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class)))
          .thenReturn(entity);
      when(paymentEntityRepository.insert(entity)).thenReturn(entity);

      assertThatThrownBy(() -> paymentService.create(USER_ID, request))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Payment provider not found");
    }

    @Test
    void shouldUpdatePaymentWithAwaitingInputStatus_whenAdditionalInputIsRequired() {
      var request = summaryRequest();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PREPARING);
      var providerPaymentDto = PaymentProviderPaymentDto.builder().paymentId(PAYMENT_ID).build();
      var awaitingDto = awaitingInputDto(true);
      var expectedResponse = new PaymentSummaryResponse();

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class)))
          .thenReturn(entity);
      when(paymentEntityRepository.insert(entity)).thenReturn(entity);
      when(mapper.toPaymentProviderPaymentDto(entity)).thenReturn(providerPaymentDto);
      when(adapter.preparePayment(providerPaymentDto)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(expectedResponse);

      paymentService.create(USER_ID, request);

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID),
          eq(PaymentStatus.AWAITING_INPUT), updateCaptor.capture());
    }

    @Test
    void shouldUpdatePaymentWithAwaitingAmountStatus_whenAdditionalInputIsNotRequired() {
      var request = summaryRequest();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PREPARING);
      var providerPaymentDto = PaymentProviderPaymentDto.builder().paymentId(PAYMENT_ID).build();
      var awaitingDto = awaitingInputDto(false);
      var expectedResponse = new PaymentSummaryResponse();

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class)))
          .thenReturn(entity);
      when(paymentEntityRepository.insert(entity)).thenReturn(entity);
      when(mapper.toPaymentProviderPaymentDto(entity)).thenReturn(providerPaymentDto);
      when(adapter.preparePayment(providerPaymentDto)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(expectedResponse);

      paymentService.create(USER_ID, request);

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID),
          eq(PaymentStatus.AWAITING_AMOUNT), updateCaptor.capture());
    }

    @Test
    void shouldCallAuditWithSuccess_whenPaymentCreatedSuccessfully() {
      var request = summaryRequest();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PREPARING);
      var providerPaymentDto = PaymentProviderPaymentDto.builder().paymentId(PAYMENT_ID).build();
      var awaitingDto = awaitingInputDto(false);

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class))).thenReturn(entity);
      when(paymentEntityRepository.insert(entity)).thenReturn(entity);
      when(mapper.toPaymentProviderPaymentDto(entity)).thenReturn(providerPaymentDto);
      when(adapter.preparePayment(providerPaymentDto)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(new PaymentSummaryResponse());

      paymentService.create(USER_ID, request);

      verify(auditFacade).auditPaymentCreated(entity, "SUCCESS", null);
    }

    @Test
    void shouldCallAuditWithFailure_whenIdempotencyConflictThrown() {
      var request = summaryRequest();
      var existingEntity = entityWithStatus("other-provider", SERVICE_ID, PaymentStatus.AWAITING_AMOUNT);

      when(mapper.toPaymentEntity(eq(request), eq(CLIENT_ID), any(LocalDateTime.class))).thenReturn(existingEntity);
      when(paymentEntityRepository.insert(existingEntity)).thenReturn(existingEntity);

      assertThatThrownBy(() -> paymentService.create(USER_ID, request))
          .isInstanceOf(PaymentConflictException.class);

      verify(auditFacade).auditPaymentCreated(existingEntity, "FAILURE", "IDEMPOTENCY_CONFLICT");
    }
  }

  // =========================================================================
  // confirmInput
  // =========================================================================

  @Nested
  class ConfirmInput {

    @Test
    void shouldDelegateToAdapterAndReturnMappedResponse() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      var awaitingDto = awaitingInputDto(false);
      awaitingDto.setPaymentProviderDataDto(new PaymentProviderDataDto() {
      });
      var expectedResponse = new PaymentSummaryResponse();

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(entity);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(expectedResponse);

      var result = paymentService.confirmInput(PAYMENT_ID, jsonInput);

      assertThat(result).isSameAs(expectedResponse);
      verify(adapter).confirmPayment(PAYMENT_ID, jsonInput);
    }

    @Test
    void shouldUpdatePaymentAfterConfirmInput() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var entityPreparing = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PREPARING);
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      var awaitingDto = awaitingInputDto(false);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(entityPreparing);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class)))
          .thenReturn(entity);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(new PaymentSummaryResponse());

      paymentService.confirmInput(PAYMENT_ID, jsonInput);

      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID),
          eq(PaymentStatus.AWAITING_AMOUNT), any(Update.class));
    }

    @Test
    void shouldThrowIllegalArgumentException_whenProviderNotFound() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var entity = entityWithStatus("unknown-provider", SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(entity);

      assertThatThrownBy(() -> paymentService.confirmInput(PAYMENT_ID, jsonInput))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Payment provider not found");
    }

    @Test
    void shouldCallAuditWithSuccess_whenConfirmInputSucceeds() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      var awaitingDto = awaitingInputDto(false);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(entity);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(new PaymentSummaryResponse());

      paymentService.confirmInput(PAYMENT_ID, jsonInput);

      verify(auditFacade).auditPaymentInputConfirmed(eq(entity), eq("SUCCESS"), any());
    }

    @Test
    void shouldCallAuditWithFailureAndRethrow_whenAdapterThrows() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(entity);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenThrow(new RuntimeException("provider error"));

      assertThatThrownBy(() -> paymentService.confirmInput(PAYMENT_ID, jsonInput))
          .isInstanceOf(RuntimeException.class)
          .hasMessage("provider error");

      verify(auditFacade).auditPaymentInputConfirmed(eq(entity), eq("FAILURE"), any());
    }

    @Test
    void shouldNotModifyStatus_whenPaymentAlreadyInAwaitingInput() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      var awaitingDto = awaitingInputDto(false);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(entity);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(new PaymentSummaryResponse());

      paymentService.confirmInput(PAYMENT_ID, jsonInput);

      verify(paymentEntityRepository, never()).findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class));
    }

    @Test
    void shouldReviveExpiredPayment_andRenewExpiration_whenConfirmInputCalled() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var expiredPayment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var revivedPayment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      var awaitingDto = awaitingInputDto(false);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(expiredPayment);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class))).thenReturn(revivedPayment);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(new PaymentSummaryResponse());

      paymentService.confirmInput(PAYMENT_ID, jsonInput);

      // Verify that expiresAt was renewed in the update
      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), updateCaptor.capture());

      @SuppressWarnings("unchecked")
      var setFields = (java.util.Map<String, Object>) updateCaptor.getValue().getUpdateObject().get("$set");
      assertThat(setFields).containsKey("expiresAt");
      var newExpiresAt = (LocalDateTime) setFields.get("expiresAt");
      assertThat(newExpiresAt).isAfter(LocalDateTime.now().minusSeconds(5));
    }

    @Test
    void shouldAllowConfirmInput_whenPaymentIsInInitiatingStatus() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var paymentInInitiating = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.INITIATING);
      var revivedPayment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      var awaitingDto = awaitingInputDto(false);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(paymentInInitiating);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class))).thenReturn(revivedPayment);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(new PaymentSummaryResponse());

      paymentService.confirmInput(PAYMENT_ID, jsonInput);

      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class));
    }

    @Test
    void shouldAllowConfirmInput_whenPaymentIsInPendingStatus() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var paymentInPending = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PENDING);
      var revivedPayment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      var awaitingDto = awaitingInputDto(false);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(paymentInPending);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class))).thenReturn(revivedPayment);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(new PaymentSummaryResponse());

      paymentService.confirmInput(PAYMENT_ID, jsonInput);

      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class));
    }

    @Test
    void shouldAllowMultipleRevivals_withNoLimit() {
      var jsonInput = JsonNodeFactory.instance.objectNode();
      var expiredPayment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var revivedPayment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      var awaitingDto = awaitingInputDto(false);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(expiredPayment);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class))).thenReturn(revivedPayment);
      when(adapter.confirmPayment(PAYMENT_ID, jsonInput)).thenReturn(awaitingDto);
      when(mapper.toPaymentSummaryResponse(awaitingDto)).thenReturn(new PaymentSummaryResponse());

      // Call confirmInput 3 times to verify no limit on revivals
      paymentService.confirmInput(PAYMENT_ID, jsonInput);
      paymentService.confirmInput(PAYMENT_ID, jsonInput);
      paymentService.confirmInput(PAYMENT_ID, jsonInput);

      verify(paymentEntityRepository, times(3)).findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.AWAITING_INPUT), any(Update.class));
    }
  }

  // =========================================================================
  // confirmAmount
  // =========================================================================

  @Nested
  class ConfirmAmount {

    @Test
    void shouldCalculateFeeAndReturnConfirmAmountResponse_whenNullAmountInRequest() {
      var request = confirmAmountRequest(null);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var amountWithFee = amountDto(1000, false, null, null);
      var expectedResponse = new ConfirmAmountResponse();
      var copiedAmount = amountDto(1000, false, null, null);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(expectedResponse);

      var result = paymentService.confirmAmount(PAYMENT_ID, request);

      assertThat(result).isSameAs(expectedResponse);
    }

    @Test
    void shouldUseRequestAmountMinor_whenRequestAmountProvided_andPartialPaymentAllowed() {
      var requestAmountRequest = amountRequest("USD", 500);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, true, 100, 2000);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, true, 100, 2000);
      var amountWithFee = amountDto(500, true, 100, 2000);
      var expectedResponse = new ConfirmAmountResponse();

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(expectedResponse);

      var result = paymentService.confirmAmount(PAYMENT_ID, request);

      assertThat(result).isSameAs(expectedResponse);
      assertThat(copiedAmount.getAmountMinor()).isEqualTo(500);
    }

    @Test
    void shouldThrowIllegalStateException_whenPaymentAmountIsNull() {
      var request = confirmAmountRequest(null);
      var payment = entityWithAmountAndStatus(PROVIDER, null, PaymentStatus.AWAITING_AMOUNT);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      assertThatThrownBy(() -> paymentService.confirmAmount(PAYMENT_ID, request))
          .isInstanceOf(IllegalStateException.class)
          .hasMessage("Payment amount is not set");
    }

    @Test
    void shouldThrowUnprocessableAmountException_whenCurrencyDiffers() {
      var requestAmountRequest = amountRequest("EUR", 1000);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      assertThatThrownBy(() -> paymentService.confirmAmount(PAYMENT_ID, request))
          .isInstanceOf(UnprocessableAmountException.class)
          .hasMessage("Currency must not be changed");
    }

    @Test
    void shouldThrowUnprocessableAmountException_whenPartialNotAllowed_andAmountDiffers() {
      var requestAmountRequest = amountRequest("USD", 500);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      assertThatThrownBy(() -> paymentService.confirmAmount(PAYMENT_ID, request))
          .isInstanceOf(UnprocessableAmountException.class)
          .hasMessage("Amount must not be changed when partial payment is not allowed");
    }

    @Test
    void shouldSucceed_whenPartialNotAllowed_andAmountMatchesExactly() {
      var requestAmountRequest = amountRequest("USD", 1000);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, false, null, null);
      var amountWithFee = amountDto(1000, false, null, null);
      var expectedResponse = new ConfirmAmountResponse();

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(expectedResponse);

      var result = paymentService.confirmAmount(PAYMENT_ID, request);

      assertThat(result).isSameAs(expectedResponse);
    }

    @Test
    void shouldThrowUnprocessableAmountException_whenAmountBelowMinimum() {
      var requestAmountRequest = amountRequest("USD", 50);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, true, 100, 2000);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      assertThatThrownBy(() -> paymentService.confirmAmount(PAYMENT_ID, request))
          .isInstanceOf(UnprocessableAmountException.class)
          .hasMessageContaining("below the minimum allowed");
    }

    @Test
    void shouldThrowUnprocessableAmountException_whenAmountAboveMaximum() {
      var requestAmountRequest = amountRequest("USD", 3000);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, true, 100, 2000);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      assertThatThrownBy(() -> paymentService.confirmAmount(PAYMENT_ID, request))
          .isInstanceOf(UnprocessableAmountException.class)
          .hasMessageContaining("exceeds the maximum allowed");
    }

    @Test
    void shouldAcceptAmount_whenEqualToMinimum() {
      var requestAmountRequest = amountRequest("USD", 100);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, true, 100, 2000);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, true, 100, 2000);
      var amountWithFee = amountDto(100, true, 100, 2000);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(new ConfirmAmountResponse());

      paymentService.confirmAmount(PAYMENT_ID, request);

      verify(adapter).calculateFee(PAYMENT_ID, copiedAmount, Map.of());
    }

    @Test
    void shouldAcceptAmount_whenEqualToMaximum() {
      var requestAmountRequest = amountRequest("USD", 2000);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, true, 100, 2000);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, true, 100, 2000);
      var amountWithFee = amountDto(2000, true, 100, 2000);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(new ConfirmAmountResponse());

      paymentService.confirmAmount(PAYMENT_ID, request);

      verify(adapter).calculateFee(PAYMENT_ID, copiedAmount, Map.of());
    }

    @Test
    void shouldAcceptAnyPositiveAmount_whenMinAndMaxAreNull_andPartialAllowed() {
      var requestAmountRequest = amountRequest("USD", 9999);
      var request = confirmAmountRequest(requestAmountRequest);
      var paymentAmount = amountDto(1000, true, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, true, null, null);
      var amountWithFee = amountDto(9999, true, null, null);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(new ConfirmAmountResponse());

      paymentService.confirmAmount(PAYMENT_ID, request);

      verify(adapter).calculateFee(PAYMENT_ID, copiedAmount, Map.of());
    }

    @Test
    void shouldReturnPaymentToAwaitingAmount_whenPaymentIsInReadyStatus() {
      var request = confirmAmountRequest(null);
      var paymentAmount = amountDto(1000, false, null, null);
      var paymentInReady = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.READY);
      var paymentReturnedToAwaiting = entityWithAmountAndStatus(PROVIDER, paymentAmount,
          PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, false, null, null);
      var amountWithFee = amountDto(1000, false, null, null);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(paymentInReady);
      when(paymentEntityRepository.findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.AWAITING_AMOUNT))
          .thenReturn(paymentReturnedToAwaiting);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(new ConfirmAmountResponse());

      paymentService.confirmAmount(PAYMENT_ID, request);

      verify(paymentEntityRepository).findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.AWAITING_AMOUNT);
    }

    @Test
    void shouldThrowPaymentConflictException_whenPaymentIsNotInAwaitingAmountOrReadyStatus() {
      var request = confirmAmountRequest(null);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.PENDING);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      assertThatThrownBy(() -> paymentService.confirmAmount(PAYMENT_ID, request))
          .isInstanceOf(PaymentConflictException.class)
          .hasMessage("Payment status transition to AWAITING_AMOUNT is not allowed");
    }

    @Test
    void shouldUpdatePaymentWithReadyStatus_afterFeeCalculation() {
      var request = confirmAmountRequest(null);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, false, null, null);
      var amountWithFee = amountDto(1000, false, null, null);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(new ConfirmAmountResponse());

      paymentService.confirmAmount(PAYMENT_ID, request);

      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID),
          eq(PaymentStatus.READY), any(Update.class));
    }

    @Test
    void shouldThrowIllegalArgumentException_whenProviderNotFound() {
      var request = confirmAmountRequest(null);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus("unknown-provider", paymentAmount,
          PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, false, null, null);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);

      assertThatThrownBy(() -> paymentService.confirmAmount(PAYMENT_ID, request))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Payment provider not found");
    }

    @Test
    void shouldCallAuditWithSuccess_whenConfirmAmountSucceeds() {
      var request = confirmAmountRequest(null);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, false, null, null);
      var amountWithFee = amountDto(1000, false, null, null);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(new ConfirmAmountResponse());

      paymentService.confirmAmount(PAYMENT_ID, request);

      verify(auditFacade).auditPaymentAmountConfirmed(payment, amountWithFee, "SUCCESS");
    }

    @Test
    void shouldCallAuditWithFailureAndRethrow_whenRepositoryThrows() {
      var request = confirmAmountRequest(null);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = entityWithAmountAndStatus(PROVIDER, paymentAmount, PaymentStatus.AWAITING_AMOUNT);
      var copiedAmount = amountDto(1000, false, null, null);
      var amountWithFee = amountDto(1000, false, null, null);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(PaymentStatus.READY), any(Update.class)))
          .thenThrow(new RuntimeException("db error"));

      assertThatThrownBy(() -> paymentService.confirmAmount(PAYMENT_ID, request))
          .isInstanceOf(RuntimeException.class);

      verify(auditFacade).auditPaymentAmountConfirmed(payment, amountWithFee, "FAILURE");
    }

    @Test
    void shouldNotSetExpiresAt_whenAdditionalInputRequired() {
      var request = confirmAmountRequest(null);
      var paymentAmount = amountDto(1000, false, null, null);
      var payment = PaymentEntity.builder()
          .paymentId(PAYMENT_ID)
          .provider(PROVIDER)
          .serviceId(SERVICE_ID)
          .userId(USER_ID)
          .status(PaymentStatus.AWAITING_AMOUNT)
          .amount(paymentAmount)
          .additionalInputRequired(true)
          .build();
      var copiedAmount = amountDto(1000, false, null, null);
      var amountWithFee = amountDto(1000, false, null, null);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(mapper.copy(paymentAmount)).thenReturn(copiedAmount);
      when(adapter.calculateFee(PAYMENT_ID, copiedAmount, Map.of())).thenReturn(amountWithFee);
      when(mapper.toConfirmAmountResponse(PAYMENT_ID, amountWithFee)).thenReturn(new ConfirmAmountResponse());

      paymentService.confirmAmount(PAYMENT_ID, request);

      var updateCaptor = ArgumentCaptor.forClass(Update.class);
      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID), eq(PaymentStatus.READY), updateCaptor.capture());
      @SuppressWarnings("unchecked")
      var setFields = (java.util.Map<String, Object>) updateCaptor.getValue().getUpdateObject().get("$set");
      assertThat(setFields).doesNotContainKey("expiresAt");
    }
  }

  // =========================================================================
  // initiatePayment
  // =========================================================================

  @Nested
  class InitiatePayment {

    @Test
    void shouldCallAdapterAndReturnInitiatePaymentResponse() {
      var request = initiatePaymentRequest();
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var providerDataDto = providerDataDto();
      var initiateDto = InitiatePaymentDto.builder()
          .url("https://provider.com/pay")
          .paymentProviderDataDto(providerDataDto)
          .build();
      var expectedResponse = new InitiatePaymentResponse();
      var nextAt = LocalDateTime.now().plusMinutes(5);

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class))).thenReturn(payment);
      when(adapter.initiatePayment(PAYMENT_ID, "https://example.com/callback",
          request.getAdditionalProperties())).thenReturn(initiateDto);
      when(mapper.toInitiatePaymentResponse(initiateDto)).thenReturn(expectedResponse);

      var result = paymentService.initiatePayment(PAYMENT_ID, request);

      assertThat(result).isSameAs(expectedResponse);
    }

    @Test
    void shouldUpdatePaymentWithPendingStatus_afterSuccessfulInitiation() {
      var request = initiatePaymentRequest();
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var providerDataDto = providerDataDto();
      var initiateDto = InitiatePaymentDto.builder()
          .url("https://provider.com/pay")
          .paymentProviderDataDto(providerDataDto)
          .build();
      var nextAt = LocalDateTime.now().plusMinutes(5);

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class))).thenReturn(payment);
      when(adapter.initiatePayment(any(), any(), any())).thenReturn(initiateDto);
      when(mapper.toInitiatePaymentResponse(any())).thenReturn(new InitiatePaymentResponse());

      paymentService.initiatePayment(PAYMENT_ID, request);

      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID),
          eq(PaymentStatus.PENDING), any(Update.class));
    }

    @Test
    void shouldMovePaymentToInitiatingStatus_withResetReconciliation() {
      var request = initiatePaymentRequest();
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var providerDataDto = providerDataDto();
      var initiateDto = InitiatePaymentDto.builder()
          .url("https://provider.com/pay")
          .paymentProviderDataDto(providerDataDto)
          .build();
      var nextAt = LocalDateTime.now().plusMinutes(5);

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class))).thenReturn(payment);
      when(adapter.initiatePayment(any(), any(), any())).thenReturn(initiateDto);
      when(mapper.toInitiatePaymentResponse(any())).thenReturn(new InitiatePaymentResponse());

      paymentService.initiatePayment(PAYMENT_ID, request);

      verify(reconciliationService).nextAt(Duration.ZERO);
      verify(paymentEntityRepository).findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class));
    }

    @Test
    void shouldSilentlyIgnorePaymentConflictException_fromUpdatePaymentWithProviderData() {
      var request = initiatePaymentRequest();
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var providerDataDto = providerDataDto();
      var initiateDto = InitiatePaymentDto.builder()
          .url("https://provider.com/pay")
          .paymentProviderDataDto(providerDataDto)
          .build();
      var nextAt = LocalDateTime.now().plusMinutes(5);

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class))).thenReturn(payment);
      when(adapter.initiatePayment(any(), any(), any())).thenReturn(initiateDto);
      // Simulate payment already having PENDING status (race condition)
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(PaymentStatus.PENDING),
          any(Update.class))).thenThrow(new PaymentConflictException("Already PENDING"));
      when(mapper.toInitiatePaymentResponse(any())).thenReturn(new InitiatePaymentResponse());

      // Should not throw; the conflict is swallowed by design
      var result = paymentService.initiatePayment(PAYMENT_ID, request);

      assertThat(result).isNotNull();
    }

    @Test
    void shouldThrowIllegalArgumentException_whenProviderNotFound() {
      var request = initiatePaymentRequest();
      var payment = entityWithStatus("unknown-provider", SERVICE_ID, PaymentStatus.READY);
      var nextAt = LocalDateTime.now().plusMinutes(5);

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class))).thenReturn(payment);

      assertThatThrownBy(() -> paymentService.initiatePayment(PAYMENT_ID, request))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Payment provider not found");
    }

    @Test
    void shouldCallAuditPaymentInitiationRequested_onSuccess() {
      var request = initiatePaymentRequest();
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var providerDataDto = providerDataDto();
      var initiateDto = InitiatePaymentDto.builder()
          .url("https://provider.com/pay")
          .paymentProviderDataDto(providerDataDto)
          .build();
      var nextAt = LocalDateTime.now().plusMinutes(5);

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class))).thenReturn(payment);
      when(adapter.initiatePayment(any(), any(), any())).thenReturn(initiateDto);
      when(mapper.toInitiatePaymentResponse(any())).thenReturn(new InitiatePaymentResponse());

      paymentService.initiatePayment(PAYMENT_ID, request);

      verify(auditFacade).auditPaymentInitiationRequested(payment, "SUCCESS", null);
    }

    @Test
    void shouldCallAuditProviderRequestSuccess_whenInitiationSucceeds() {
      var request = initiatePaymentRequest();
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var providerDataDto = providerDataDto();
      var initiateDto = InitiatePaymentDto.builder()
          .url("https://provider.com/pay")
          .paymentProviderDataDto(providerDataDto)
          .build();
      var nextAt = LocalDateTime.now().plusMinutes(5);

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class))).thenReturn(payment);
      when(adapter.initiatePayment(any(), any(), any())).thenReturn(initiateDto);
      when(mapper.toInitiatePaymentResponse(any())).thenReturn(new InitiatePaymentResponse());

      paymentService.initiatePayment(PAYMENT_ID, request);

      verify(auditFacade).auditProviderRequestExecuted(eq(payment), eq(null), eq("SUCCESS"), eq(null), eq(null), eq(null), anyLong());
    }

    @Test
    void shouldCallAuditProviderRequestFailureAndRethrow_whenProviderThrows() {
      var request = initiatePaymentRequest();
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      var nextAt = LocalDateTime.now().plusMinutes(5);
      var ex = new PaymentProviderException(503, "UNAVAILABLE", "Provider unavailable");

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class))).thenReturn(payment);
      when(adapter.initiatePayment(any(), any(), any())).thenThrow(ex);

      assertThatThrownBy(() -> paymentService.initiatePayment(PAYMENT_ID, request))
          .isInstanceOf(PaymentProviderException.class);

      verify(auditFacade).auditProviderRequestExecuted(eq(payment), eq(null), eq("FAILURE"), eq("ERROR"), eq(503), eq(null), anyLong());
    }

    @Test
    void shouldAuditPaymentInitiationFailure_whenMovePaymentToInitiatingThrows() {
      var request = initiatePaymentRequest();
      var nextAt = LocalDateTime.now().plusMinutes(5);

      when(reconciliationService.nextAt(Duration.ZERO)).thenReturn(nextAt);
      when(paymentEntityRepository.findAndModifyWithStatus(eq(PAYMENT_ID), eq(USER_ID),
          eq(PaymentStatus.INITIATING), any(Update.class)))
          .thenThrow(new RuntimeException("Database error"));

      assertThatThrownBy(() -> paymentService.initiatePayment(PAYMENT_ID, request))
          .isInstanceOf(RuntimeException.class);

      verify(auditFacade).auditPaymentInitiationRequestedFailure(PAYMENT_ID, USER_ID,"FAILURE");
    }
  }

  // =========================================================================
  // getPayment
  // =========================================================================

  @Nested
  class GetPayment {

    @Test
    void shouldReturnMappedPaymentResponse() {
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PENDING);
      var expectedResponse = new PaymentResponse();

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(entity);
      when(mapper.toPaymentResponse(entity)).thenReturn(expectedResponse);

      var result = paymentService.getPayment(PAYMENT_ID);

      assertThat(result).isSameAs(expectedResponse);
    }

    @Test
    void shouldUseCurrentUserIdWhenFetchingPayment() {
      var entity = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PENDING);

      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(entity);
      when(mapper.toPaymentResponse(entity)).thenReturn(new PaymentResponse());

      paymentService.getPayment(PAYMENT_ID);

      verify(paymentEntityRepository).findByPaymentId(PAYMENT_ID, USER_ID);
    }
  }

  // =========================================================================
  // cancel
  // =========================================================================

  @Nested
  class Cancel {

    @Test
    void shouldTransitionPaymentToCancelledStatus() {
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_AMOUNT);
      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      paymentService.cancel(PAYMENT_ID);

      verify(paymentEntityRepository).findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.CANCELLED);
    }

    @Test
    void shouldCallAuditWithSuccess_whenCancellationSucceeds() {
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_AMOUNT);
      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      paymentService.cancel(PAYMENT_ID);

      verify(auditFacade).auditPaymentCancelled(payment, PaymentStatus.AWAITING_AMOUNT, "SUCCESS");
    }

    @Test
    void shouldRecordPreviousStatus_inAuditEvent() {
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      paymentService.cancel(PAYMENT_ID);

      verify(auditFacade).auditPaymentCancelled(payment, PaymentStatus.READY, "SUCCESS");
    }

    @Test
    void shouldCallAuditWithFailureAndRethrow_whenRepositoryThrows() {
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.READY);
      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);
      when(paymentEntityRepository.findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.CANCELLED))
          .thenThrow(new PaymentConflictException(PaymentStatus.CANCELLED));

      assertThatThrownBy(() -> paymentService.cancel(PAYMENT_ID))
          .isInstanceOf(PaymentConflictException.class);

      verify(auditFacade).auditPaymentCancelled(payment, PaymentStatus.READY, "FAILURE");
    }

    @Test
    void shouldUseCurrentUserIdWhenCancellingPayment() {
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.AWAITING_INPUT);
      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      paymentService.cancel(PAYMENT_ID);

      verify(paymentEntityRepository).findByPaymentId(PAYMENT_ID, USER_ID);
      verify(paymentEntityRepository).findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.CANCELLED);
    }

    @Test
    void shouldCancelPayment_whenPaymentIsInInitiatingStatus() {
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.INITIATING);
      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      paymentService.cancel(PAYMENT_ID);

      verify(paymentEntityRepository).findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.CANCELLED);
      verify(auditFacade).auditPaymentCancelled(payment, PaymentStatus.INITIATING, "SUCCESS");
    }

    @Test
    void shouldCancelPayment_whenPaymentIsInPendingStatus() {
      var payment = entityWithStatus(PROVIDER, SERVICE_ID, PaymentStatus.PENDING);
      when(paymentEntityRepository.findByPaymentId(PAYMENT_ID, USER_ID)).thenReturn(payment);

      paymentService.cancel(PAYMENT_ID);

      verify(paymentEntityRepository).findAndModifyWithStatus(PAYMENT_ID, USER_ID, PaymentStatus.CANCELLED);
      verify(auditFacade).auditPaymentCancelled(payment, PaymentStatus.PENDING, "SUCCESS");
    }
  }

  // =========================================================================
  // Helpers
  // =========================================================================

  private PaymentSummaryRequest summaryRequest() {
    var request = new PaymentSummaryRequest();
    request.setProvider(PROVIDER);
    request.setServiceId(SERVICE_ID);
    request.setIdempotencyKey(IDEMPOTENCY_KEY);
    return request;
  }

  private PaymentEntity entityWithStatus(String provider, String serviceId, PaymentStatus status) {
    return PaymentEntity.builder()
        .paymentId(PaymentServiceTest.PAYMENT_ID)
        .provider(provider)
        .serviceId(serviceId)
        .idempotencyKey(IDEMPOTENCY_KEY)
        .userId(USER_ID)
        .status(status)
        .build();
  }

  private PaymentEntity entityWithAmountAndStatus(String provider, PaymentAmountDto amount,
                                                  PaymentStatus status) {
    return PaymentEntity.builder()
        .paymentId(PaymentServiceTest.PAYMENT_ID)
        .provider(provider)
        .serviceId(SERVICE_ID)
        .idempotencyKey(IDEMPOTENCY_KEY)
        .userId(USER_ID)
        .status(status)
        .amount(amount)
        .build();
  }

  private AwaitingInputPaymentDto awaitingInputDto(boolean additionalInputRequired) {
    return AwaitingInputPaymentDto.builder()
        .paymentId(PaymentServiceTest.PAYMENT_ID)
        .additionalInputRequired(additionalInputRequired)
        .build();
  }

  private PaymentAmountDto amountDto(int amountMinor, boolean partialPaymentAllowed,
                                     Integer minAmountMinor, Integer maxAmountMinor) {
    return PaymentAmountDto.builder()
        .amountMinor(amountMinor)
        .currency("USD")
        .partialPaymentAllowed(partialPaymentAllowed)
        .minAmountMinor(minAmountMinor)
        .maxAmountMinor(maxAmountMinor)
        .build();
  }

  private ConfirmAmountRequest confirmAmountRequest(PaymentAmountRequest amountRequest) {
    var request = new ConfirmAmountRequest();
    request.setAmount(amountRequest);
    return request;
  }

  /**
   * Creates a {@link PaymentAmountRequest} with the given currency and amount in minor units.
   * Uses a 2-decimal-digit currency (e.g., USD) so that minor unit 100 == 1.00 USD.
   */
  private PaymentAmountRequest amountRequest(String currency, int amountMinor) {
    var request = new PaymentAmountRequest();
    request.setCurrency(currency);
    // PaymentAmountRequest stores amount in major units; convert minor → major for USD (100 = 1.00)
    request.setAmount(new java.math.BigDecimal(amountMinor).movePointLeft(2));
    return request;
  }

  private InitiatePaymentRequest initiatePaymentRequest() {
    var request = new InitiatePaymentRequest();
    request.setRedirectUrl("https://example.com/callback");
    return request;
  }

  private PaymentProviderDataDto providerDataDto() {
    return new PaymentProviderDataDto() {};
  }
}
