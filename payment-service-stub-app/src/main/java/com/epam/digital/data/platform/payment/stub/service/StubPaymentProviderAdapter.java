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

package com.epam.digital.data.platform.payment.stub.service;

import com.epam.digital.data.platform.payment.exception.PaymentProviderException;
import com.epam.digital.data.platform.payment.mapper.PaymentMapper;
import com.epam.digital.data.platform.payment.model.AwaitingInputPaymentDto;
import com.epam.digital.data.platform.payment.model.CardEntity;
import com.epam.digital.data.platform.payment.model.InitiatePaymentDto;
import com.epam.digital.data.platform.payment.model.PaymentAmountDto;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.model.PaymentProviderPaymentDto;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.ReceiptDto;
import com.epam.digital.data.platform.payment.service.PaymentProviderAdapter;
import com.epam.digital.data.platform.payment.stub.model.StubPaymentProviderData;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class StubPaymentProviderAdapter extends PaymentProviderAdapter {
  private static final String PAYMENT_PROVIDER = "stub";
  private static final String CONFIRMATION_FIELD = "confirmation";
  private static final String STATUS_FIELD = "status";

  private static final Integer PAYMENT_AMOUNT_MINOR = 4242;
  private static final Integer PAYMENT_MIN_AMOUNT_MINOR = 202;
  private static final Integer PAYMENT_FEE_MINOR = 1010;

  private final Map<String, PaymentStatus> paymentProviderStatusMap = new ConcurrentHashMap<>();

  private final PaymentMapper paymentMapper;

  @Override
  public String getProvider() {
    return PAYMENT_PROVIDER;
  }

  @Override
  public AwaitingInputPaymentDto preparePayment(PaymentProviderPaymentDto paymentDto) {
    var additionalInputRequired = true;
    var additionalInputSchema = Map.of("name", CONFIRMATION_FIELD, "type", "boolean");

    return AwaitingInputPaymentDto.builder()
        .paymentId(paymentDto.getPaymentId())
        .additionalInputRequired(additionalInputRequired)
        .additionalInputSchema(additionalInputSchema)
        .build();
  }

  @Override
  public AwaitingInputPaymentDto confirmPayment(String paymentId, JsonNode input) {
    boolean confirmation = input.get(CONFIRMATION_FIELD).asBoolean();
    var builder = AwaitingInputPaymentDto.builder()
        .paymentId(paymentId);
    if (confirmation) {
      var amount = PaymentAmountDto.builder()
          .currency("USD")
          .amountMinor(PAYMENT_AMOUNT_MINOR)
          .feeMinor(0)
          .partialPaymentAllowed(true)
          .minAmountMinor(PAYMENT_MIN_AMOUNT_MINOR)
          .maxAmountMinor(PAYMENT_AMOUNT_MINOR)
          .build();

      builder.additionalInputRequired(false)
          .amount(amount);
    } else {
      builder.additionalInputRequired(true)
          .additionalInputSchema(Map.of("name", CONFIRMATION_FIELD, "type", "boolean"));
    }
    return builder.build();
  }

  @Override
  public PaymentAmountDto calculateFee(String paymentId, PaymentAmountDto amount,
                                       Map<String, Object> additionalProperties) {
    var newPaymentAmount = paymentMapper.copy(amount);

    newPaymentAmount.setFeeMinor(PAYMENT_FEE_MINOR);

    return newPaymentAmount;
  }

  @Override
  public InitiatePaymentDto initiatePayment(
      String paymentId, String redirectUrl, Map<String, Object> additionalProperties) {
    var providerData = new StubPaymentProviderData();
    providerData.put("redirectUrl", redirectUrl);

    String paymentUrl = "/stub/api/payments/" + paymentId;
    providerData.put("paymentUrl", paymentUrl);

    return InitiatePaymentDto.builder()
        .url(paymentUrl)
        .paymentProviderDataDto(providerData)
        .build();
  }

  @Override
  public PaymentProviderDataDto mapCallbackRequestToProviderDataDto(String paymentId, JsonNode request) {
    var newStatusString = request.get(STATUS_FIELD).asString();
    var newStatus = PaymentStatus.valueOf(newStatusString);
    var paymentProviderData = new StubPaymentProviderData();
    paymentProviderData.put(STATUS_FIELD, newStatus);
    return paymentProviderData;
  }

  @Override
  public PaymentStatus getPaymentStatusFromProviderData(PaymentProviderDataDto providerData) {
    var stubPaymentProviderData = (StubPaymentProviderData) providerData;
    var value = stubPaymentProviderData.get(STATUS_FIELD);
    if (value instanceof PaymentStatus paymentStatus) {
      return paymentStatus;
    }
    return PaymentStatus.valueOf(value.toString());
  }

  @Override
  public PaymentProviderDataDto getCurrentPaymentProviderData(String paymentId) {
    var providerData = new StubPaymentProviderData();
    var newStatus = paymentProviderStatusMap.get(paymentId);
    providerData.put(STATUS_FIELD, newStatus);
    return providerData;
  }

  @Override
  public ReceiptDto getReceiptFromProviderData(PaymentProviderDataDto providerData) throws PaymentProviderException {
    return ReceiptDto.builder()
        .receiptUrl("http://some-url")
        .build();
  }

  @Override
  public CardEntity getCardDetailsFromProviderData(PaymentProviderDataDto providerData) {
    var cardEntity = new CardEntity();
    cardEntity.setId(UUID.randomUUID().toString());
    cardEntity.setCardType("visa");
    cardEntity.setExpiryDate("12/2022");
    cardEntity.setMaskedPan("424242******4242");
    return cardEntity;
  }

  public void setPaymentStatus(String paymentId, PaymentStatus status) {
    paymentProviderStatusMap.put(paymentId, status);
  }

  @Override
  public String getProviderPaymentStatus(PaymentProviderDataDto paymentProviderDataDto) {
    var stubPaymentProviderData = (StubPaymentProviderData) paymentProviderDataDto;
    return stubPaymentProviderData.get(STATUS_FIELD).toString();
  }
}
