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
import com.epam.digital.data.platform.payment.mapper.CardMapper;
import com.epam.digital.data.platform.payment.model.CardDetailsDto;
import com.epam.digital.data.platform.payment.model.CardEntity;
import com.epam.digital.data.platform.payment.model.SaveCardRequest;
import com.epam.digital.data.platform.payment.model.SaveCardResponse;
import com.epam.digital.data.platform.payment.util.SecurityContextUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import com.epam.digital.data.platform.starter.audit.model.Status;

import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class CardService {

  private final CardMapper cardMapper;
  private final Map<String, PaymentProviderAdapter> paymentProviderAdapters;
  private final PaymentAuditFacade auditFacade;
  private final PaymentConfigurationProperties paymentConfigurationProperties;

  public SaveCardResponse saveCard(SaveCardRequest request) {
    var userId = SecurityContextUtils.getCurrentUserId();
    log.info("Saving card for userId: {}, provider: {}", userId, request.getProvider());

    try {
      var paymentProviderAdapter = getPaymentProviderAdapter(request.getProvider());
      var cardResponse = paymentProviderAdapter.saveCard(userId, request.getRequestData());
      log.info("Card saved successfully for userId: {}, provider: {}", userId, request.getProvider());
      auditFacade.auditCardSaved(Status.SUCCESS.name(), userId, request.getProvider(),
          null, null, paymentConfigurationProperties.clientId(), paymentConfigurationProperties.clientId());
      return SaveCardResponse.builder()
            .response(cardResponse)
            .build();
    } catch (Exception e) {
      auditFacade.auditCardSaved(Status.FAILURE.name(), userId, request.getProvider(),
          null, null, paymentConfigurationProperties.clientId(), paymentConfigurationProperties.clientId());
      throw e;
    }
  }

  public List<CardDetailsDto> getCards(String provider) {
    var userId = SecurityContextUtils.getCurrentUserId();
    log.info("Getting cards for userId: {}, provider: {}", userId, provider);
    var paymentProviderAdapter = getPaymentProviderAdapter(provider);
    var cardEntities = paymentProviderAdapter.getCards(userId);
    log.info("Retrieved {} card(s) for userId: {}, provider: {}", cardEntities.size(), userId, provider);
    return cardMapper.toCardDetailsDtoList(cardEntities);
  }

  public void deleteCard(String id, String provider) {
    var userId = SecurityContextUtils.getCurrentUserId();
    log.info("Deleting card id: {} for userId: {}, provider: {}", id, userId, provider);
    String maskedPan = null;
    try {
      var paymentProviderAdapter = getPaymentProviderAdapter(provider);
      maskedPan = paymentProviderAdapter.getCards(userId).stream()
          .filter(c -> id.equals(c.getId()))
          .map(CardEntity::getMaskedPan)
          .findFirst()
          .orElse(null);
      paymentProviderAdapter.deleteCard(id, userId);
      log.info("Card id: {} deleted successfully for userId: {}, provider: {}", id, userId, provider);
      auditFacade.auditCardDeleted(Status.SUCCESS.name(), userId, provider, maskedPan, null,
          paymentConfigurationProperties.clientId(), paymentConfigurationProperties.clientId());
    } catch (Exception e) {
      auditFacade.auditCardDeleted(Status.FAILURE.name(), userId, provider, maskedPan, null,
          paymentConfigurationProperties.clientId(), paymentConfigurationProperties.clientId());
      throw e;
    }
  }

  private PaymentProviderAdapter getPaymentProviderAdapter(String provider) {
    var result = paymentProviderAdapters.get(provider);
    if (result == null) {
      throw new IllegalArgumentException("Payment provider not found");
    }
    return result;
  }
}
