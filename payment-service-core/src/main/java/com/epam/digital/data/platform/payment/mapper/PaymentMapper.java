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

package com.epam.digital.data.platform.payment.mapper;

import com.epam.digital.data.platform.payment.model.AwaitingInputPaymentDto;
import com.epam.digital.data.platform.payment.model.ConfirmAmountResponse;
import com.epam.digital.data.platform.payment.model.InitiatePaymentDto;
import com.epam.digital.data.platform.payment.model.InitiatePaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentAmountDto;
import com.epam.digital.data.platform.payment.model.PaymentAmountResponse;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentProviderPaymentDto;
import com.epam.digital.data.platform.payment.model.PaymentResponse;
import com.epam.digital.data.platform.payment.model.PaymentSummaryRequest;
import com.epam.digital.data.platform.payment.model.PaymentSummaryResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;
import org.mapstruct.Named;

import java.time.LocalDateTime;

@Mapper(
    componentModel = MappingConstants.ComponentModel.SPRING
)
public interface PaymentMapper {

  @Mapping(target = "paymentId", expression = "java(java.util.UUID.randomUUID().toString())")
  @Mapping(target = "clientId", source = "clientId")
  @Mapping(target = "serviceProviderId", ignore = true)
  @Mapping(target = "serviceId", source = "request.serviceId")
  @Mapping(target = "provider", source = "request.provider")
  @Mapping(target = "idempotencyKey", source = "request.idempotencyKey")
  @Mapping(target = "status", constant = "PREPARING")
  @Mapping(target = "version", constant = "0")
  @Mapping(target = "createdAt", source = "now")
  PaymentEntity toPaymentEntity(PaymentSummaryRequest request, String clientId, LocalDateTime now);

  @Mapping(target = "paymentId", source = "paymentId")
  @Mapping(target = "amount", source = "amount", qualifiedByName = "toPaymentAmountModel")
  @Mapping(target = "additionalInputRequired", source = "additionalInputRequired")
  @Mapping(target = "additionalInputSchema", source = "additionalInputSchema")
  PaymentSummaryResponse toPaymentSummaryResponse(PaymentEntity paymentEntity);

  @Mapping(target = "paymentId", source = "paymentId")
  @Mapping(target = "amount", source = "amount", qualifiedByName = "toPaymentAmountModel")
  @Mapping(target = "additionalInputRequired", source = "additionalInputRequired")
  @Mapping(target = "additionalInputSchema", source = "additionalInputSchema")
  PaymentSummaryResponse toPaymentSummaryResponse(AwaitingInputPaymentDto awaitingInputPaymentDto);

  @Named("toPaymentAmountModel")
  @Mapping(target = "currency", source = "amount.currency")
  @Mapping(target = "amountDue", source = "amount.amount")
  @Mapping(target = "fee", source = "amount.fee")
  @Mapping(target = "totalAmount", source = "amount.totalAmount")
  @Mapping(target = "partialPaymentAllowed", source = "amount.partialPaymentAllowed")
  @Mapping(target = "minAmount", source = "amount.minAmount")
  @Mapping(target = "maxAmount", source = "amount.maxAmount")
  PaymentAmountResponse toPaymentAmountModel(PaymentAmountDto amount);

  @Mapping(target = "paymentId", source = "paymentEntity.paymentId")
  @Mapping(target = "provider", source = "paymentEntity.provider")
  @Mapping(target = "serviceId", source = "paymentEntity.serviceId")
  PaymentProviderPaymentDto toPaymentProviderPaymentDto(PaymentEntity paymentEntity);

  @Mapping(target = "paymentId", source = "paymentId")
  @Mapping(target = "amount", source = "amount", qualifiedByName = "toPaymentAmountModel")
  ConfirmAmountResponse toConfirmAmountResponse(String paymentId, PaymentAmountDto amount);

  @Mapping(target = "url", source = "initiatePaymentDto.url")
  @Mapping(target = "additionalProperties", source = "initiatePaymentDto.additionalProperties")
  InitiatePaymentResponse toInitiatePaymentResponse(InitiatePaymentDto initiatePaymentDto);

  @Mapping(target = "paymentId", source = "paymentEntity.paymentId")
  @Mapping(target = "clientId", source = "paymentEntity.clientId")
  @Mapping(target = "userId", source = "paymentEntity.userId")
  @Mapping(target = "serviceProviderId", source = "paymentEntity.serviceProviderId")
  @Mapping(target = "serviceId", source = "paymentEntity.serviceId")
  @Mapping(target = "provider", source = "paymentEntity.provider")
  @Mapping(target = "idempotencyKey", source = "paymentEntity.idempotencyKey")
  @Mapping(target = "status", source = "paymentEntity.status")
  @Mapping(target = "version", source = "paymentEntity.version")
  @Mapping(target = "createdAt", source = "paymentEntity.createdAt")
  @Mapping(target = "expiresAt", source = "paymentEntity.expiresAt")
  @Mapping(target = "updatedAt", source = "paymentEntity.updatedAt")
  @Mapping(target = "receiptId", source = "paymentEntity.receiptId")
  @Mapping(target = "amount", source = "paymentEntity.amount", qualifiedByName = "toPaymentAmountModel")
  PaymentResponse toPaymentResponse(PaymentEntity paymentEntity);

  @Mapping(target = "currency", source = "currency")
  @Mapping(target = "amountMinor", source = "amountMinor")
  @Mapping(target = "feeMinor", source = "feeMinor")
  @Mapping(target = "partialPaymentAllowed", source = "partialPaymentAllowed")
  @Mapping(target = "minAmountMinor", source = "minAmountMinor")
  @Mapping(target = "maxAmountMinor", source = "maxAmountMinor")
  PaymentAmountDto copy(PaymentAmountDto amount);
}
