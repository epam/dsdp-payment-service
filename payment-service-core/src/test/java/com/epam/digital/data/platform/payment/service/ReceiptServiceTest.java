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
import com.epam.digital.data.platform.payment.model.ReceiptResponse;
import com.epam.digital.data.platform.payment.repository.ReceiptEntityRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;

import java.util.Collections;

import org.mockito.ArgumentCaptor;
import com.epam.digital.data.platform.starter.audit.model.Status;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ReceiptServiceTest {

  private static final String PAYMENT_ID = "pay-001";
  private static final String USER_ID = "user-42";
  private static final String HTML_CONTENT = "<html><body><h1>Receipt</h1></body></html>";

  @Mock
  private ReceiptEntityRepository receiptEntityRepository;
  @Mock
  private ReceiptMapper receiptMapper;
  @Mock
  private PaymentAuditFacade auditFacade;

  @Mock
  private PaymentProviderAdapter adapter;
  @Mock
  private com.epam.digital.data.platform.payment.model.PaymentProviderDataDto providerData;
  private ReceiptService receiptService;

  @BeforeEach
  void setUp() {
    receiptService = new ReceiptService(receiptEntityRepository, receiptMapper, auditFacade,
        java.util.Map.of("test-provider", adapter));
    org.mockito.Mockito.lenient().when(adapter.getReceiptFromProviderData(org.mockito.ArgumentMatchers.any()))
        .thenReturn(com.epam.digital.data.platform.payment.model.ReceiptDto.builder().build());
    var principal = new User(USER_ID, "", Collections.emptyList());
    var auth = new UsernamePasswordAuthenticationToken(principal, null, Collections.emptyList());
    SecurityContextHolder.getContext().setAuthentication(auth);
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void shouldReturnMappedReceiptResponse_whenReceiptExists() {
    var receiptEntity = ReceiptEntity.builder().providerData(providerData)
        .provider("test-provider").paymentId(PAYMENT_ID)
        .build();
    var expectedResponse = new ReceiptResponse();

    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);
    when(receiptMapper.toReceiptResponse(eq(receiptEntity), org.mockito.ArgumentMatchers.any())).thenReturn(expectedResponse);

    var result = receiptService.findReceipt(USER_ID, PAYMENT_ID);

    assertThat(result).isSameAs(expectedResponse);
  }

  @Test
  void shouldDelegateToRepositoryWithPaymentId() {
    var receiptEntity = ReceiptEntity.builder().providerData(providerData).provider("test-provider").paymentId(PAYMENT_ID).build();

    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);
    when(receiptMapper.toReceiptResponse(eq(receiptEntity), org.mockito.ArgumentMatchers.any())).thenReturn(new ReceiptResponse());

    receiptService.findReceipt(USER_ID, PAYMENT_ID);

    verify(receiptEntityRepository).findByPaymentId(USER_ID, PAYMENT_ID);
  }

  @Test
  void shouldPropagateReceiptNotFoundException_whenReceiptNotFound() {
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID))
        .thenThrow(new ReceiptNotFoundException(PAYMENT_ID, "Receipt not found for paymentId: " + PAYMENT_ID));

    assertThatThrownBy(() -> receiptService.findReceipt(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class)
        .hasMessageContaining(PAYMENT_ID);
  }

  @Test
  void shouldAuditFailure_withPaymentId_whenRepoThrows() {
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID))
        .thenThrow(new ReceiptNotFoundException(PAYMENT_ID, "not found"));

    assertThatThrownBy(() -> receiptService.findReceipt(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class);

    var captor = ArgumentCaptor.forClass(ReceiptEntity.class);
    verify(auditFacade).auditReceiptAccessed(captor.capture(), eq(USER_ID), eq(Status.FAILURE.name()));
    assertThat(captor.getValue().getPaymentId()).isEqualTo(PAYMENT_ID);
  }

  @Test
  void shouldAuditFailure_withReceiptEntity_whenMappingThrows() {
    var receiptEntity = ReceiptEntity.builder().providerData(providerData)
        .id("receipt-001")
        .provider("test-provider").paymentId(PAYMENT_ID)
        .build();
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);
    when(receiptMapper.toReceiptResponse(eq(receiptEntity), org.mockito.ArgumentMatchers.any())).thenThrow(new RuntimeException("mapping failed"));

    assertThatThrownBy(() -> receiptService.findReceipt(USER_ID, PAYMENT_ID))
        .isInstanceOf(RuntimeException.class);

    var captor = ArgumentCaptor.forClass(ReceiptEntity.class);
    verify(auditFacade).auditReceiptAccessed(captor.capture(), eq(USER_ID), eq(Status.FAILURE.name()));
    assertThat(captor.getValue().getPaymentId()).isEqualTo(PAYMENT_ID);
    assertThat(captor.getValue().getId()).isEqualTo("receipt-001");
  }

  // ── findReceiptHtml tests ────────────────────────────────────────────────────

  @Test
  void shouldReturnHtmlContent_whenHtmlExists() {
    when(adapter.getReceiptFromProviderData(org.mockito.ArgumentMatchers.any()))
        .thenReturn(com.epam.digital.data.platform.payment.model.ReceiptDto.builder()
            .renderedHtmlContent(HTML_CONTENT).build());
    var receiptEntity = ReceiptEntity.builder().providerData(providerData)
        .provider("test-provider").paymentId(PAYMENT_ID)
        .build();

    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);

    var result = receiptService.findReceiptHtml(USER_ID, PAYMENT_ID);

    assertThat(result).isEqualTo(HTML_CONTENT);
  }

  @Test
  void shouldDelegateToRepositoryWithPaymentId_whenFetchingHtml() {
    when(adapter.getReceiptFromProviderData(org.mockito.ArgumentMatchers.any()))
        .thenReturn(com.epam.digital.data.platform.payment.model.ReceiptDto.builder()
            .renderedHtmlContent(HTML_CONTENT).build());
    var receiptEntity = ReceiptEntity.builder().providerData(providerData)
        .provider("test-provider").paymentId(PAYMENT_ID)
        .build();

    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);

    receiptService.findReceiptHtml(USER_ID, PAYMENT_ID);

    verify(receiptEntityRepository).findByPaymentId(USER_ID, PAYMENT_ID);
  }

  @Test
  void shouldThrowReceiptNotFoundException_whenHtmlContentIsNull() {
    when(adapter.getReceiptFromProviderData(org.mockito.ArgumentMatchers.any()))
        .thenReturn(com.epam.digital.data.platform.payment.model.ReceiptDto.builder()
            .renderedHtmlContent(null).build());
    var receiptEntity = ReceiptEntity.builder().providerData(providerData)
        .provider("test-provider").paymentId(PAYMENT_ID)
        .build();

    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);

    assertThatThrownBy(() -> receiptService.findReceiptHtml(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class)
        .hasMessageContaining("Receipt HTML content not available for paymentId: " + PAYMENT_ID);
  }

  @Test
  void shouldThrowReceiptNotFoundException_whenHtmlContentIsBlank() {
    when(adapter.getReceiptFromProviderData(org.mockito.ArgumentMatchers.any()))
        .thenReturn(com.epam.digital.data.platform.payment.model.ReceiptDto.builder()
            .renderedHtmlContent("   ").build());
    var receiptEntity = ReceiptEntity.builder().providerData(providerData)
        .provider("test-provider").paymentId(PAYMENT_ID)
        .build();

    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);

    assertThatThrownBy(() -> receiptService.findReceiptHtml(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class)
        .hasMessageContaining("Receipt HTML content not available for paymentId: " + PAYMENT_ID);
  }

  @Test
  void shouldPropagateReceiptNotFoundException_whenReceiptNotFound_forHtml() {
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID))
        .thenThrow(new ReceiptNotFoundException(PAYMENT_ID, "Receipt not found for paymentId: " + PAYMENT_ID));

    assertThatThrownBy(() -> receiptService.findReceiptHtml(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class)
        .hasMessageContaining(PAYMENT_ID);
  }

  @Test
  void shouldAuditSuccess_whenHtmlReceiptAccessed() {
    when(adapter.getReceiptFromProviderData(org.mockito.ArgumentMatchers.any()))
        .thenReturn(com.epam.digital.data.platform.payment.model.ReceiptDto.builder()
            .renderedHtmlContent(HTML_CONTENT).build());
    var receiptEntity = ReceiptEntity.builder().providerData(providerData)
        .id("receipt-001")
        .provider("test-provider").paymentId(PAYMENT_ID)
        .build();
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);

    receiptService.findReceiptHtml(USER_ID, PAYMENT_ID);

    var captor = ArgumentCaptor.forClass(ReceiptEntity.class);
    verify(auditFacade).auditReceiptAccessed(captor.capture(), eq(USER_ID), eq(Status.SUCCESS.name()));
    assertThat(captor.getValue().getPaymentId()).isEqualTo(PAYMENT_ID);
    assertThat(captor.getValue().getId()).isEqualTo("receipt-001");
  }

  @Test
  void shouldAuditFailure_withPaymentId_whenHtmlRepoThrows() {
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID))
        .thenThrow(new ReceiptNotFoundException(PAYMENT_ID, "not found"));

    assertThatThrownBy(() -> receiptService.findReceiptHtml(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class);

    var captor = ArgumentCaptor.forClass(ReceiptEntity.class);
    verify(auditFacade).auditReceiptAccessed(captor.capture(), eq(USER_ID), eq(Status.FAILURE.name()));
    assertThat(captor.getValue().getPaymentId()).isEqualTo(PAYMENT_ID);
  }

  @Test
  void shouldAuditFailure_withReceiptEntity_whenHtmlContentIsBlank() {
    when(adapter.getReceiptFromProviderData(org.mockito.ArgumentMatchers.any()))
        .thenReturn(com.epam.digital.data.platform.payment.model.ReceiptDto.builder()
            .renderedHtmlContent("   ").build());
    var receiptEntity = ReceiptEntity.builder().providerData(providerData)
        .id("receipt-001")
        .provider("test-provider").paymentId(PAYMENT_ID)
        .build();
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receiptEntity);

    assertThatThrownBy(() -> receiptService.findReceiptHtml(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class);

    var captor = ArgumentCaptor.forClass(ReceiptEntity.class);
    verify(auditFacade).auditReceiptAccessed(captor.capture(), eq(USER_ID), eq(Status.FAILURE.name()));
    assertThat(captor.getValue().getPaymentId()).isEqualTo(PAYMENT_ID);
    assertThat(captor.getValue().getId()).isEqualTo("receipt-001");
  }
  @Test
  void shouldReturnNotFoundWhenProviderDataIsMissing() {
    var receipt = ReceiptEntity.builder().paymentId(PAYMENT_ID).build();
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receipt);
    assertThatThrownBy(() -> receiptService.findReceiptHtml(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class);
    org.mockito.Mockito.verify(adapter, org.mockito.Mockito.never())
        .getReceiptFromProviderData(org.mockito.ArgumentMatchers.any());
  }

  @Test
  void shouldReturnNotFoundWhenAdapterReturnsNoReceipt() {
    var receipt = ReceiptEntity.builder().paymentId(PAYMENT_ID).provider("test-provider")
        .providerData(providerData).build();
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receipt);
    when(adapter.getReceiptFromProviderData(providerData)).thenReturn(null);
    assertThatThrownBy(() -> receiptService.findReceiptHtml(USER_ID, PAYMENT_ID))
        .isInstanceOf(ReceiptNotFoundException.class);
  }

  @Test
  void shouldReportMissingProviderAdapterWithoutNullPointerException() {
    var receipt = ReceiptEntity.builder().paymentId(PAYMENT_ID).provider("unknown-provider")
        .providerData(providerData).build();
    when(receiptEntityRepository.findByPaymentId(USER_ID, PAYMENT_ID)).thenReturn(receipt);
    assertThatThrownBy(() -> receiptService.findReceiptHtml(USER_ID, PAYMENT_ID))
        .isInstanceOf(IllegalStateException.class).hasMessageContaining("adapter is not configured");
  }

}