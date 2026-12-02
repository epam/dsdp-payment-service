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

import com.epam.digital.data.platform.payment.exception.PaymentProviderException;
import com.epam.digital.data.platform.payment.exception.SavingCardNotSupportedException;
import com.epam.digital.data.platform.payment.model.AwaitingInputPaymentDto;
import com.epam.digital.data.platform.payment.model.CardEntity;
import com.epam.digital.data.platform.payment.model.InitiatePaymentDto;
import com.epam.digital.data.platform.payment.model.PaymentAmountDto;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.model.PaymentProviderPaymentDto;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.ReceiptDto;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

/**
 * SPI for integrating a concrete payment provider into the payment service.
 *
 * <p>Each provider implements this abstract class and is registered
 * as a Spring bean. The payment service resolves the correct adapter at runtime by matching
 * {@link #getProvider()} against the {@code provider} field of the payment entity.
 *
 * <h2>Payment preparation flow</h2>
 * <ol>
 *   <li>{@link #preparePayment} — contacts the provider to start the payment and returns
 *       either a ready amount or a schema of additional input required from the user.</li>
 *   <li>{@link #confirmPayment} — submits provider-specific additional input (if required)
 *       and returns the updated state; may loop if {@code additionalInputRequired} remains
 *       {@code true}.</li>
 *   <li>{@link #calculateFee} — computes the provider fee for the confirmed amount.</li>
 *   <li>{@link #initiatePayment} — starts the payment flow on the provider side and returns
 *       a redirect URL to the provider payment page.</li>
 * </ol>
 *
 * <h2>Status observation</h2>
 * <ul>
 *   <li>{@link #mapCallbackRequestToProviderDataDto} — maps an inbound callback payload to a
 *       {@link PaymentProviderDataDto}.</li>
 *   <li>{@link #getCurrentPaymentProviderData} — polls the provider for the current payment
 *       state during reconciliation.</li>
 *   <li>{@link #getPaymentStatusFromProviderData} — extracts the canonical {@link PaymentStatus}
 *       from provider-specific data.</li>
 *   <li>{@link #getCardDetailsFromProviderData} — extracts card details when the payment
 *       has reached {@link PaymentStatus#SUCCEEDED}.</li>
 * </ul>
 *
 * <h2>Card management (optional)</h2>
 * {@link #saveCard}, {@link #getCards}, and {@link #deleteCard} default to throwing
 * {@link SavingCardNotSupportedException}. Override them only if the provider supports
 * saved cards.
 */
@RequiredArgsConstructor
public abstract class PaymentProviderAdapter {

  /**
   * Returns the unique provider identifier for this adapter.
   *
   * <p>The value must match the {@code provider} field stored on the payment entity so that
   * the correct adapter can be looked up at runtime.
   *
   * @return provider name; never {@code null}
   */
  public abstract String getProvider();

  /**
   * Starts the payment preparation flow with the provider.
   *
   * <p>The provider is contacted to determine the next step:
   * <ul>
   *   <li>If the provider can supply the payment amount immediately, the returned DTO contains
   *       the amount and {@code additionalInputRequired = false}.</li>
   *   <li>If the provider needs more information from the user first (e.g., card selection,
   *       installment plan), the returned DTO contains an {@code additionalInputSchema} and
   *       {@code additionalInputRequired = true}. The caller must then invoke
   *       {@link #confirmPayment} with the user-supplied input.</li>
   * </ul>
   *
   * @param paymentDto payment context passed to the provider; never {@code null}
   * @return preparation result describing the next step; never {@code null}
   * @throws PaymentProviderException if the provider rejects the request or is unavailable
   */
  public abstract AwaitingInputPaymentDto preparePayment(PaymentProviderPaymentDto paymentDto)
      throws PaymentProviderException;

  /**
   * Submits provider-specific additional input collected from the user.
   *
   * <p>Called when {@link #preparePayment} (or a previous {@code confirmPayment} call) returned
   * {@code additionalInputRequired = true}. The structure of {@code input} must conform to the
   * {@code additionalInputSchema} from the previous response.
   *
   * <p>The returned DTO may again have {@code additionalInputRequired = true} if the provider
   * requires another round of input, or {@code additionalInputRequired = false} with the
   * resolved amount when the preparation flow is complete.
   *
   * @param paymentId unique identifier of the payment; never {@code null}
   * @param input     provider-specific input collected from the user; never {@code null}
   * @return updated preparation result describing the next step; never {@code null}
   * @throws PaymentProviderException if the provider rejects the input or is unavailable
   */
  public abstract AwaitingInputPaymentDto confirmPayment(String paymentId, JsonNode input)
      throws PaymentProviderException;

  /**
   * Calculates the provider fee for the given payment amount.
   *
   * <p>Called after the user has confirmed the amount. The returned DTO contains the
   * original amount fields plus the computed {@code feeMinor}, which is then persisted on
   * the payment entity.
   *
   * @param paymentId unique identifier of the payment; never {@code null}
   * @param amount    confirmed payment amount; never {@code null}
   * @param additionalProperties provider-specific properties required to initiate the payment
   * @return amount with the provider fee populated; never {@code null}
   * @throws PaymentProviderException if the provider rejects the request or is unavailable
   */
  public abstract PaymentAmountDto calculateFee(String paymentId, PaymentAmountDto amount,
                                                Map<String, Object> additionalProperties)
      throws PaymentProviderException;

  /**
   * Starts the payment flow on the provider side and returns a redirect URL.
   *
   * <p>Called after the amount has been confirmed and the fee calculated. On success the user
   * should be redirected to the returned URL to complete the payment on the provider's page.
   *
   * @param paymentId            unique identifier of the payment; never {@code null}
   * @param redirectUrl          URL the provider should redirect the user to after payment
   * @param additionalProperties provider-specific properties required to initiate the payment
   * @return initiation result containing the provider payment page URL; never {@code null}
   * @throws PaymentProviderException if the provider rejects the request or is unavailable
   */
  public abstract InitiatePaymentDto initiatePayment(
      String paymentId,
      String redirectUrl,
      Map<String, Object> additionalProperties)
      throws PaymentProviderException;

  /**
   * Maps an inbound callback request body to a {@link PaymentProviderDataDto}.
   *
   * <p>Called by the callback endpoint when the provider pushes a status update notification.
   * The resulting DTO is published on the {@code payment-provider-events-topic} Kafka topic
   * for downstream processing.
   *
   * @param paymentId unique identifier of the payment; never {@code null}
   * @param request   raw callback payload from the provider; never {@code null}
   * @return provider data DTO extracted from the callback; never {@code null}
   * @throws PaymentProviderException if the payload is malformed or cannot be mapped
   */
  public abstract PaymentProviderDataDto mapCallbackRequestToProviderDataDto(
      String paymentId, JsonNode request) throws PaymentProviderException;

  /**
   * Extracts the canonical {@link PaymentStatus} from provider-specific data.
   *
   * <p>Translates provider-specific status information into the system's payment lifecycle state.
   *
   * @param providerData provider-specific payment data; never {@code null}
   * @return canonical payment status; never {@code null}
   */
  public abstract PaymentStatus getPaymentStatusFromProviderData(PaymentProviderDataDto providerData);

  /**
   * Polls the provider for the current state of a payment.
   *
   * <p>Called by the reconciliation worker to check whether the payment status has changed
   * since the last observation. The returned DTO is published on the
   * {@code payment-provider-events-topic} Kafka topic for downstream processing.
   *
   * @param paymentId unique identifier of the payment; never {@code null}
   * @return current provider data for the payment; never {@code null}
   * @throws PaymentProviderException if the provider is unavailable or returns an error
   */
  public abstract PaymentProviderDataDto getCurrentPaymentProviderData(String paymentId)
      throws PaymentProviderException;

  /**
   * Retrieves a receipt based on the provided payment provider data.
   *
   * @param providerData the input data from the payment provider which contains details needed to generate the receipt
   * @return a ReceiptDto object containing the details of the generated receipt
   * @throws PaymentProviderException if an error occurs while processing the payment provider data
   */
  public abstract ReceiptDto getReceiptFromProviderData(PaymentProviderDataDto providerData)
      throws PaymentProviderException;

  /**
   * Extracts card details from provider data after a successful payment.
   *
   * <p>Called when the payment transitions to {@link PaymentStatus#SUCCEEDED}, to persist
   * the card details used for the transaction.
   *
   * @param providerData provider-specific payment data; never {@code null}
   * @return card details extracted from the provider data, or {@code null} if unavailable
   */
  @Nullable
  public abstract CardEntity getCardDetailsFromProviderData(PaymentProviderDataDto providerData);

  /**
   * Saves a card for the given user with the provider.
   *
   * <p>Defaults to throwing {@link SavingCardNotSupportedException}. Override if the provider
   * supports card storage.
   *
   * @param userId      identifier of the user saving the card; never {@code null}
   * @param requestData provider-specific card data
   * @return provider response as a key-value map
   * @throws SavingCardNotSupportedException if this provider does not support saving cards
   */
  public Map<String, Object> saveCard(String userId, Map<String, Object> requestData)
      throws SavingCardNotSupportedException {
    throw new SavingCardNotSupportedException("Saving card is not supported by " + getProvider());
  }

  /**
   * Returns the saved cards for the given user from the provider.
   *
   * <p>Defaults to throwing {@link SavingCardNotSupportedException}. Override if the provider
   * supports card storage.
   *
   * @param userId identifier of the user; never {@code null}
   * @return list of saved card entities; never {@code null}
   * @throws SavingCardNotSupportedException if this provider does not support saved cards
   */
  public <T extends CardEntity> List<T> getCards(String userId) throws SavingCardNotSupportedException {
    throw new SavingCardNotSupportedException("Saving card is not supported by " + getProvider());
  }

  /**
   * Deletes a saved card by its identifier for the given user.
   *
   * <p>Defaults to throwing {@link SavingCardNotSupportedException}. Override if the provider
   * supports card storage.
   *
   * @param id     identifier of the card to delete; never {@code null}
   * @param userId identifier of the user who owns the card; never {@code null}
   * @throws SavingCardNotSupportedException if this provider does not support saved cards
   */
  public void deleteCard(String id, String userId) throws SavingCardNotSupportedException {
    throw new SavingCardNotSupportedException("Saving card is not supported by " + getProvider());
  }

  /**
   * Retrieves the payment status from the input payment provider data.
   *
   * @param paymentProviderDataDto the data transfer object containing information required
   *                                to query the payment provider's status
   * @return a string representing the payment status provided by the payment provider
   */
  public abstract String getProviderPaymentStatus(PaymentProviderDataDto paymentProviderDataDto);
}
