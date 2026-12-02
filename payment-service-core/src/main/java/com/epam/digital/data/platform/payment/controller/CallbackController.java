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

import com.epam.digital.data.platform.payment.service.CallbackHandler;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/callback")
@ConditionalOnProperty(name = "payment.callback.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class CallbackController {

  private final CallbackHandler callbackHandler;

  @PostMapping("/{paymentId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Callback for payment status update",
      description = """
          Receives a payment status update notification from the payment provider.

          This endpoint is called by the payment provider when the status of a payment changes
          (e.g. completed, failed, reversed). The structure of the request body is
          provider-specific and must conform to the provider's callback contract.
          """,
      requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
          required = true,
          description = "Provider-specific callback payload. The exact fields depend on the payment provider.",
          content = @Content(
              mediaType = "application/json",
              schema = @Schema(type = "object"),
              examples = @ExampleObject(
                  value = "// Schema is fully defined by payment provider"
              )
          )
      )
  )
  @ApiResponse(responseCode = "204", description = "Callback processed successfully")
  @ApiResponse(responseCode = "404", description = "Payment not found",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  @ApiResponse(responseCode = "4XX/5XX", description = "Error — see `errorCode` in the response body for details",
      content = @Content(mediaType = "application/json", schema = @Schema(implementation = ProblemDetail.class)))
  public void callback(@PathVariable String paymentId, @RequestBody JsonNode request) {
    callbackHandler.handleCallback(paymentId, request);
  }
}
