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

import com.epam.digital.data.platform.payment.model.CardDetailsDto;
import com.epam.digital.data.platform.payment.model.SaveCardRequest;
import com.epam.digital.data.platform.payment.model.SaveCardResponse;
import com.epam.digital.data.platform.payment.service.CardService;
import com.epam.digital.data.platform.payment.validation.ValidProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST controller for managing saved payment cards.
 *
 * <p>Provides operations to save, list, and delete user payment cards
 * across different payment providers.
 */
@Validated
@RestController
@RequestMapping("/api/cards")
@RequiredArgsConstructor
public class CardServiceController {

  private final CardService cardService;

  @PostMapping
  @Operation(
      summary = "Save a new payment card",
      description = """
          Saves a new payment card for the authenticated user with the specified payment provider.
          
          The structure of the request body depends on the payment provider. Additional fields
          beyond `provider` are passed directly to the provider adapter.
          
          On success, the response contains provider-specific data confirming the card was saved.
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(
      responseCode = "200",
      description = "Card saved successfully — returns provider-specific confirmation",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = SaveCardResponse.class)
      )
  )
  @ApiResponse(
      responseCode = "400",
      description = "Request validation failed — provider is missing, blank, or unknown",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  @ApiResponse(
      responseCode = "401",
      description = "Unauthorized — missing or invalid access token",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  @ApiResponse(
      responseCode = "4XX/5XX",
      description = "Error — see `errorCode` in the response body for details",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  public ResponseEntity<SaveCardResponse> saveCard(@Valid @RequestBody SaveCardRequest request) {
    return ResponseEntity.ok(cardService.saveCard(request));
  }

  @GetMapping("/list")
  @Operation(
      summary = "List saved payment cards",
      description = """
          Returns a list of all saved payment cards for the authenticated user
          with the specified payment provider.
          
          Each card includes its unique identifier, masked card number, expiry date, and card type.
          Sensitive data such as full card numbers or CVV codes are never returned.
          
          If the user has no saved cards, an empty array is returned.
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(
      responseCode = "200",
      description = "Cards retrieved successfully — returns array of saved cards (may be empty)",
      content = @Content(
          mediaType = "application/json",
          array = @ArraySchema(schema = @Schema(implementation = CardDetailsDto.class))
      )
  )
  @ApiResponse(
      responseCode = "400",
      description = "Request validation failed — provider parameter is missing, blank, or unknown",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  @ApiResponse(
      responseCode = "401",
      description = "Unauthorized — missing or invalid access token",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  @ApiResponse(
      responseCode = "4XX/5XX",
      description = "Error — see `errorCode` in the response body for details",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  public ResponseEntity<Iterable<CardDetailsDto>> getCards(
      @Valid @ValidProvider @RequestParam String provider) {
    return ResponseEntity.ok(cardService.getCards(provider));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  @Operation(
      summary = "Delete a saved payment card",
      description = """
          Deletes a saved payment card identified by its unique ID for the authenticated user
          with the specified payment provider.
          
          After successful deletion, the card can no longer be used for payments and will not
          appear in the list of saved cards.
          
          If the card does not exist or does not belong to the authenticated user, a 404 error
          is returned.
          """,
      security = @SecurityRequirement(name = "X-Access-Token")
  )
  @ApiResponse(
      responseCode = "204",
      description = "Card deleted successfully — no content returned"
  )
  @ApiResponse(
      responseCode = "400",
      description = "Request validation failed — provider parameter is missing, blank, or unknown",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  @ApiResponse(
      responseCode = "401",
      description = "Unauthorized — missing or invalid access token",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  @ApiResponse(
      responseCode = "404",
      description = "Card not found — the specified card ID does not exist or doesn't belong to the authenticated user",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  @ApiResponse(
      responseCode = "4XX/5XX",
      description = "Error — see `errorCode` in the response body for details",
      content = @Content(
          mediaType = "application/json",
          schema = @Schema(implementation = ProblemDetail.class)
      )
  )
  public void deleteCard(
      @PathVariable String id,
      @Valid @ValidProvider @RequestParam String provider) {
    cardService.deleteCard(id, provider);
  }
}
