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
import com.epam.digital.data.platform.payment.exception.PaymentNotFoundException;
import com.epam.digital.data.platform.payment.service.CallbackHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(
    controllers = CallbackController.class,
    excludeAutoConfiguration = SecurityAutoConfiguration.class
)
@Import(GlobalExceptionHandler.class)
class CallbackControllerTest {

  private static final String PAYMENT_ID = "pay-123";
  private static final String CALLBACK_URL = "/api/callback/" + PAYMENT_ID;
  private static final String SAMPLE_PAYLOAD = "{\"status\":\"SUCCESS\",\"amount\":1000}";

  @Autowired
  private MockMvc mockMvc;

  @MockitoBean
  private CallbackHandler callbackHandler;

  @Test
  void callback_shouldReturn204_whenHandlerSucceeds() throws Exception {
    doNothing().when(callbackHandler).handleCallback(eq(PAYMENT_ID), any());

    mockMvc.perform(post(CALLBACK_URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(SAMPLE_PAYLOAD))
        .andExpect(status().isNoContent());

    verify(callbackHandler).handleCallback(eq(PAYMENT_ID), any());
  }

  @Test
  void callback_shouldReturn404_whenPaymentNotFound() throws Exception {
    doThrow(new PaymentNotFoundException(PAYMENT_ID, "Payment not found:"))
        .when(callbackHandler).handleCallback(eq(PAYMENT_ID), any());

    mockMvc.perform(post(CALLBACK_URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(SAMPLE_PAYLOAD))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:payment-not-found"))
        .andExpect(jsonPath("$.title").value("Payment not found"))
        .andExpect(jsonPath("$.errorCode").value("PAYMENT_NOT_FOUND"));
  }

  @Test
  void callback_shouldReturn400_whenIllegalArgumentThrown() throws Exception {
    doThrow(new IllegalArgumentException("unknown provider"))
        .when(callbackHandler).handleCallback(eq(PAYMENT_ID), any());

    mockMvc.perform(post(CALLBACK_URL)
            .contentType(MediaType.APPLICATION_JSON)
            .content(SAMPLE_PAYLOAD))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.type").value("urn:myapp:error:bad-request"))
        .andExpect(jsonPath("$.title").value("Bad Request"))
        .andExpect(jsonPath("$.detail").value("unknown provider"))
        .andExpect(jsonPath("$.errorCode").value("BAD_REQUEST"));
  }

  @Test
  void callback_shouldReturn400_whenRequestBodyIsMissing() throws Exception {
    mockMvc.perform(post(CALLBACK_URL)
            .contentType(MediaType.APPLICATION_JSON))
        .andExpect(status().isBadRequest());
  }
}
