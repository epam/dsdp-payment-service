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

package com.epam.digital.data.platform.payment.model;

import lombok.Data;

/**
 * Represents a card entity in the payment system.
 * <p>
 * This class contains attributes that encapsulate key details about a payment card, including
 * its unique identifier, associated user, masked card number, expiration date, and card type.
 * <p>
 * It is designed to be used as part of the payment processing infrastructure to securely manage
 * card data without exposing sensitive information such as the full card number.
 * The `maskedPan` field contains a partially obfuscated value of the card number, ensuring security
 * while retaining enough information for identification purposes.
 * <p>
 * Fields:
 * - `id`: A unique identifier for the card entity.
 * - `userId`: The identifier of the user who owns this card.
 * - `maskedPan`: The partially masked card number for secure storage and representation.
 * - `expiryDate`: The expiration date of the card in MM/YY format.
 * - `cardType`: The type of card (e.g., Debit, Credit).
 * <p>
 * Note:
 * This class should only be used in contexts where sensitive card information is handled
 * in compliance with security and regulatory requirements, such as PCI DSS.
 */
@Data
public class CardEntity {

  private String id;
  private String userId;
  private String maskedPan;
  private String expiryDate;
  private String cardType;
  private String bankName;
}
