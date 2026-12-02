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
import com.epam.digital.data.platform.payment.exception.SavingCardNotSupportedException;
import com.epam.digital.data.platform.payment.mapper.CardMapper;
import com.epam.digital.data.platform.payment.model.CardDetailsDto;
import com.epam.digital.data.platform.payment.model.CardEntity;
import com.epam.digital.data.platform.payment.model.SaveCardRequest;
import com.epam.digital.data.platform.starter.audit.model.Status;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CardServiceTest {

  private static final String USER_ID = "user-42";
  private static final String PROVIDER = "test-provider";
  private static final String CARD_ID = "card-001";
  private static final String CLIENT_ID = "client-1";
  private static final String MASKED_PAN = "****1234";

  @Mock
  private CardMapper cardMapper;
  @Mock
  private PaymentProviderAdapter adapter;
  @Mock
  private PaymentAuditFacade auditFacade;

  private PaymentConfigurationProperties paymentConfigurationProperties;
  private CardService cardService;

  @BeforeEach
  void setUp() {
    paymentConfigurationProperties = new PaymentConfigurationProperties(CLIENT_ID, null, null, null);
    cardService = new CardService(cardMapper, Map.of(PROVIDER, adapter), auditFacade, paymentConfigurationProperties);
    var principal = new User(USER_ID, "", Collections.emptyList());
    var auth = new UsernamePasswordAuthenticationToken(principal, null, Collections.emptyList());
    SecurityContextHolder.getContext().setAuthentication(auth);
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  // =========================================================================
  // saveCard
  // =========================================================================

  @Nested
  class SaveCard {

    @Test
    void shouldReturnResponse_withAdapterResult() {
      var requestData = Map.<String, Object>of("cardNumber", "4111111111111111");
      var request = saveCardRequest(requestData);
      var adapterResponse = Map.<String, Object>of("token", "tok-abc");
      when(adapter.saveCard(USER_ID, requestData)).thenReturn(adapterResponse);

      var result = cardService.saveCard(request);

      assertThat(result).isNotNull();
      assertThat(result.getResponse()).isEqualTo(adapterResponse);
    }

    @Test
    void shouldPassUserIdAndRequestDataToAdapter() {
      var requestData = Map.<String, Object>of("cardNumber", "4111111111111111");
      var request = saveCardRequest(requestData);
      when(adapter.saveCard(USER_ID, requestData)).thenReturn(Map.of());

      cardService.saveCard(request);

      verify(adapter).saveCard(USER_ID, requestData);
    }

    @Test
    void shouldThrowIllegalArgumentException_whenProviderNotFound() {
      var request = saveCardRequest(Map.of());
      request.setProvider("unknown");

      assertThatThrownBy(() -> cardService.saveCard(request))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Payment provider not found");
    }

    @Test
    void shouldPropagateSavingCardNotSupportedException_whenAdapterThrows() {
      var request = saveCardRequest(Map.of());
      when(adapter.saveCard(USER_ID, Map.of()))
          .thenThrow(new SavingCardNotSupportedException("Not supported"));

      assertThatThrownBy(() -> cardService.saveCard(request))
          .isInstanceOf(SavingCardNotSupportedException.class);
    }

    @Test
    void shouldAuditSuccess_withClientIdAndNullMaskedPan() {
      when(adapter.saveCard(USER_ID, Map.of())).thenReturn(Map.of());

      cardService.saveCard(saveCardRequest(Map.of()));

      verify(auditFacade).auditCardSaved(
          Status.SUCCESS.name(), USER_ID, PROVIDER, null, null, CLIENT_ID, CLIENT_ID);
    }

    @Test
    void shouldAuditFailure_withClientId() {
      when(adapter.saveCard(USER_ID, Map.of()))
          .thenThrow(new SavingCardNotSupportedException("Not supported"));

      Map<String, Object> map = Map.of();
      var request = saveCardRequest(map);
      assertThatThrownBy(() -> cardService.saveCard(request))
          .isInstanceOf(SavingCardNotSupportedException.class);

      verify(auditFacade).auditCardSaved(
          Status.FAILURE.name(), USER_ID, PROVIDER, null, null, CLIENT_ID, CLIENT_ID);
    }
  }

  // =========================================================================
  // getCards
  // =========================================================================

  @Nested
  class GetCards {

    @Test
    void shouldReturnMappedCardList() {
      var cardEntity = new CardEntity();
      cardEntity.setMaskedPan("****1234");
      var cardDto = new CardDetailsDto();
      cardDto.setMaskedPan("****1234");
      when(adapter.getCards(USER_ID)).thenReturn(List.of(cardEntity));
      when(cardMapper.toCardDetailsDtoList(List.of(cardEntity))).thenReturn(List.of(cardDto));

      var result = cardService.getCards(PROVIDER);

      assertThat(result).containsExactly(cardDto);
    }

    @Test
    void shouldReturnEmptyList_whenAdapterReturnsNoCards() {
      when(adapter.getCards(USER_ID)).thenReturn(List.of());
      when(cardMapper.toCardDetailsDtoList(List.of())).thenReturn(List.of());

      var result = cardService.getCards(PROVIDER);

      assertThat(result).isEmpty();
    }

    @Test
    void shouldPassUserIdToAdapter() {
      when(adapter.getCards(USER_ID)).thenReturn(List.of());
      when(cardMapper.toCardDetailsDtoList(List.of())).thenReturn(List.of());

      cardService.getCards(PROVIDER);

      verify(adapter).getCards(USER_ID);
    }

    @Test
    void shouldThrowIllegalArgumentException_whenProviderNotFound() {
      assertThatThrownBy(() -> cardService.getCards("unknown"))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Payment provider not found");
    }

    @Test
    void shouldPropagateSavingCardNotSupportedException_fromAdapter() {
      when(adapter.getCards(USER_ID))
          .thenThrow(new SavingCardNotSupportedException("Not supported"));

      assertThatThrownBy(() -> cardService.getCards(PROVIDER))
          .isInstanceOf(SavingCardNotSupportedException.class);
    }
  }

  // =========================================================================
  // deleteCard
  // =========================================================================

  @Nested
  class DeleteCard {

    @Test
    void shouldCallAdapterWithUserIdAndCardId() {
      doNothing().when(adapter).deleteCard(CARD_ID, USER_ID);

      cardService.deleteCard(CARD_ID, PROVIDER);

      verify(adapter).deleteCard(CARD_ID, USER_ID);
    }

    @Test
    void shouldThrowIllegalArgumentException_whenProviderNotFound() {
      assertThatThrownBy(() -> cardService.deleteCard(CARD_ID, "unknown"))
          .isInstanceOf(IllegalArgumentException.class)
          .hasMessage("Payment provider not found");
    }

    @Test
    void shouldPropagateSavingCardNotSupportedException_whenAdapterThrows() {
      doThrow(new SavingCardNotSupportedException("Not supported"))
          .when(adapter).deleteCard(CARD_ID, USER_ID);

      assertThatThrownBy(() -> cardService.deleteCard(CARD_ID, PROVIDER))
          .isInstanceOf(SavingCardNotSupportedException.class);
    }

    @Test
    void shouldAuditSuccess_withMaskedPanAndClientId() {
      var card = new CardEntity();
      card.setId(CARD_ID);
      card.setMaskedPan(MASKED_PAN);
      when(adapter.getCards(USER_ID)).thenReturn(List.of(card));
      doNothing().when(adapter).deleteCard(CARD_ID, USER_ID);

      cardService.deleteCard(CARD_ID, PROVIDER);

      verify(auditFacade).auditCardDeleted(
          Status.SUCCESS.name(), USER_ID, PROVIDER, MASKED_PAN, null, CLIENT_ID, CLIENT_ID);
    }

    @Test
    void shouldAuditSuccess_withNullMaskedPan_whenCardNotFound() {
      when(adapter.getCards(USER_ID)).thenReturn(List.of());
      doNothing().when(adapter).deleteCard(CARD_ID, USER_ID);

      cardService.deleteCard(CARD_ID, PROVIDER);

      verify(auditFacade).auditCardDeleted(
          Status.SUCCESS.name(), USER_ID, PROVIDER, null, null, CLIENT_ID, CLIENT_ID);
    }

    @Test
    void shouldAuditFailure_withMaskedPanAndClientId() {
      var card = new CardEntity();
      card.setId(CARD_ID);
      card.setMaskedPan(MASKED_PAN);
      when(adapter.getCards(USER_ID)).thenReturn(List.of(card));
      doThrow(new SavingCardNotSupportedException("Not supported"))
          .when(adapter).deleteCard(CARD_ID, USER_ID);

      assertThatThrownBy(() -> cardService.deleteCard(CARD_ID, PROVIDER))
          .isInstanceOf(SavingCardNotSupportedException.class);

      verify(auditFacade).auditCardDeleted(
          Status.FAILURE.name(), USER_ID, PROVIDER, MASKED_PAN, null, CLIENT_ID, CLIENT_ID);
    }
  }

  // -------------------------------------------------------------------------
  // Helpers
  // -------------------------------------------------------------------------

  private SaveCardRequest saveCardRequest(Map<String, Object> requestData) {
    var request = new SaveCardRequest();
    request.setProvider(PROVIDER);
    requestData.forEach(request.getRequestData()::put);
    return request;
  }
}
