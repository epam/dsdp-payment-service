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
import com.epam.digital.data.platform.payment.exception.ReceiptNotFoundException;
import com.epam.digital.data.platform.payment.mapper.ReceiptMapper;
import com.epam.digital.data.platform.payment.model.ReceiptEntity;
import com.epam.digital.data.platform.payment.model.ReceiptDto;
import com.epam.digital.data.platform.payment.model.ReceiptResponse;
import com.epam.digital.data.platform.payment.repository.ReceiptEntityRepository;
import com.epam.digital.data.platform.starter.audit.model.Status;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReceiptService {

  private final ReceiptEntityRepository receiptEntityRepository;
  private final ReceiptMapper receiptMapper;
  private final PaymentAuditFacade auditFacade;
  private final Map<String, PaymentProviderAdapter> paymentProviderAdapters;

  public ReceiptResponse findReceipt(String userId, String paymentId) {
    log.info("Fetching receipt for paymentId: {}", paymentId);
    ReceiptEntity receiptEntity = null;
    try {
      receiptEntity = receiptEntityRepository.findByPaymentId(userId, paymentId);
      var response = receiptMapper.toReceiptResponse(receiptEntity, receiptFromProviderData(receiptEntity));
      auditFacade.auditReceiptAccessed(receiptEntity, userId, Status.SUCCESS.name());
      return response;
    } catch (Exception e) {
      var fallback = receiptEntity != null ? receiptEntity : ReceiptEntity.builder().paymentId(paymentId).build();
      auditFacade.auditReceiptAccessed(fallback, userId, Status.FAILURE.name());
      throw e;
    }
  }

  private ReceiptDto receiptFromProviderData(ReceiptEntity receipt) {
    if (receipt.getProviderData() == null) {
      return ReceiptDto.builder().build();
    }
    var provider = receipt.getProvider();
    var adapter = provider == null ? null : paymentProviderAdapters.get(provider);
    if (adapter == null) {
      throw new IllegalStateException("Payment provider adapter is not configured: " + provider);
    }
    var receiptDto = adapter.getReceiptFromProviderData(receipt.getProviderData());
    return receiptDto == null ? ReceiptDto.builder().build() : receiptDto;
  }

  public String findReceiptHtml(String userId, String paymentId) {
    log.info("Fetching receipt HTML content for paymentId: {}", paymentId);
    ReceiptEntity receiptEntity = null;
    try {
      receiptEntity = receiptEntityRepository.findByPaymentId(userId, paymentId);
      var htmlContent = receiptFromProviderData(receiptEntity).getRenderedHtmlContent();
      if (htmlContent == null || htmlContent.isBlank()) {
        throw new ReceiptNotFoundException(paymentId, "Receipt HTML content not available for paymentId: " + paymentId);
      }
      auditFacade.auditReceiptAccessed(receiptEntity, userId, Status.SUCCESS.name());
      return htmlContent;
    } catch (Exception e) {
      var fallback = receiptEntity != null ? receiptEntity : ReceiptEntity.builder().paymentId(paymentId).build();
      auditFacade.auditReceiptAccessed(fallback, userId, Status.FAILURE.name());
      throw e;
    }
  }
}
