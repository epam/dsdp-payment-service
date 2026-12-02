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

package com.epam.digital.data.platform.payment.mapper;

import com.epam.digital.data.platform.payment.model.ReceiptEntity;
import com.epam.digital.data.platform.payment.model.ReceiptDto;
import com.epam.digital.data.platform.payment.model.ReceiptResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;

@Mapper(
    componentModel = MappingConstants.ComponentModel.SPRING,
    uses = {PaymentMapper.class}
)
public interface ReceiptMapper {

  @Mapping(target = "paymentId", source = "receiptEntity.paymentId")
  @Mapping(target = "provider", source = "receiptEntity.provider")
  @Mapping(target = "issuedAt", source = "receiptEntity.issuedAt")
  @Mapping(target = "description", source = "receiptEntity.description")
  @Mapping(target = "receiptUrl", source = "receiptDto.receiptUrl")
  @Mapping(target = "renderedHtmlContent", source = "receiptDto.renderedHtmlContent")
  @Mapping(target = "amount", source = "receiptEntity.amount", qualifiedByName = "toPaymentAmountModel")
  ReceiptResponse toReceiptResponse(ReceiptEntity receiptEntity, ReceiptDto receiptDto);
}
