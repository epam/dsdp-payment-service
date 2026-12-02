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

package com.epam.digital.data.platform.payment.controller;

import com.epam.digital.data.platform.payment.controller.advice.GlobalExceptionHandler;
import com.epam.digital.data.platform.payment.model.CardDetailsDto;
import com.epam.digital.data.platform.payment.model.SaveCardResponse;
import com.epam.digital.data.platform.payment.service.CardService;
import com.epam.digital.data.platform.payment.service.PaymentProviderAdapter;
import com.epam.digital.data.platform.payment.validation.ValidProviderValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
    controllers = CardServiceController.class,
    excludeAutoConfiguration = SecurityAutoConfiguration.class
)
@Import({GlobalExceptionHandler.class, ValidProviderValidator.class})
class CardServiceControllerTest {

  private static final String PROVIDER = "liqpay";
  private static final String CARD_ID = "card-42";

  @Autowired
  private MockMvc mockMvc;

  @MockitoBean
  private CardService cardService;

  /** Required by {@link ValidProviderValidator} injected via {@code @Import}. */
  @MockitoBean(name = "paymentProviderAdapters")
  private Map<String, PaymentProviderAdapter> paymentProviderAdapters;

  @BeforeEach
  void setUp() {
    when(paymentProviderAdapters.containsKey(PROVIDER)).thenReturn(true);
  }

  // ── POST /api/cards ──────────────────────────────────────────────────────────

  @Test
  void saveCard_shouldReturn200WithResponse_whenServiceSucceeds() throws Exception {
    var response = SaveCardResponse.builder()
        .response(Map.of("token", "tok-abc", "status", "ok"))
        .build();
    when(cardService.saveCard(any())).thenReturn(response);

    mockMvc.perform(post("/api/cards")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"provider": "%s", "cardNumber": "4111111111111111"}
                """.formatted(PROVIDER)))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.token").value("tok-abc"))
        .andExpect(jsonPath("$.status").value("ok"));

    verify(cardService).saveCard(any());
  }

  @Test
  void saveCard_shouldReturn400_whenProviderIsUnknown() throws Exception {
    mockMvc.perform(post("/api/cards")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"provider": "unknown"}
                """))
        .andExpect(status().isBadRequest());
  }

  @Test
  void saveCard_shouldReturn400_whenProviderIsBlank() throws Exception {
    mockMvc.perform(post("/api/cards")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""
                {"provider": ""}
                """))
        .andExpect(status().isBadRequest());
  }

  @Test
  void saveCard_shouldReturn400_whenBodyIsMissing() throws Exception {
    mockMvc.perform(post("/api/cards")
            .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }

  // ── GET /api/cards/list ──────────────────────────────────────────────────────

  @Test
  void getCards_shouldReturn200WithCardList_whenServiceSucceeds() throws Exception {
    var card = new CardDetailsDto();
    card.setId(CARD_ID);
    card.setMaskedPan("4111****1111");
    card.setExpiryDate("12/28");
    card.setCardType("VISA");
    when(cardService.getCards(PROVIDER)).thenReturn(List.of(card));

    mockMvc.perform(get("/api/cards/list")
            .param("provider", PROVIDER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$[0].id").value(CARD_ID))
        .andExpect(jsonPath("$[0].maskedPan").value("4111****1111"))
        .andExpect(jsonPath("$[0].expiryDate").value("12/28"))
        .andExpect(jsonPath("$[0].cardType").value("VISA"));

    verify(cardService).getCards(PROVIDER);
  }

  @Test
  void getCards_shouldReturn200WithEmptyList_whenNoCardsExist() throws Exception {
    when(cardService.getCards(PROVIDER)).thenReturn(List.of());

    mockMvc.perform(get("/api/cards/list")
            .param("provider", PROVIDER))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$").isArray())
        .andExpect(jsonPath("$").isEmpty());
  }

  @Test
  void getCards_shouldReturn400_whenProviderIsUnknown() throws Exception {
    mockMvc.perform(get("/api/cards/list")
            .param("provider", "unknown"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:bad-request"))
        .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
  }

  @Test
  void getCards_shouldReturn400_whenProviderParamIsMissing() throws Exception {
    mockMvc.perform(get("/api/cards/list"))
        .andExpect(status().isBadRequest());
  }

  // ── DELETE /api/cards/{id} ───────────────────────────────────────────────────

  @Test
  void deleteCard_shouldReturn204_whenServiceSucceeds() throws Exception {
    doNothing().when(cardService).deleteCard(CARD_ID, PROVIDER);

    mockMvc.perform(delete("/api/cards/{id}", CARD_ID)
            .param("provider", PROVIDER))
        .andExpect(status().isNoContent());

    verify(cardService).deleteCard(CARD_ID, PROVIDER);
  }

  @Test
  void deleteCard_shouldReturn400_whenProviderIsUnknown() throws Exception {
    mockMvc.perform(delete("/api/cards/{id}", CARD_ID)
            .param("provider", "unknown"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:bad-request"))
        .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
  }

  @Test
  void deleteCard_shouldReturn400_whenProviderParamIsMissing() throws Exception {
    mockMvc.perform(delete("/api/cards/{id}", CARD_ID))
        .andExpect(status().isBadRequest());
  }
}
