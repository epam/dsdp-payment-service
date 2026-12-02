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

import com.epam.digital.data.platform.payment.model.CardDetailsDto;
import com.epam.digital.data.platform.payment.model.CardEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingConstants;

import java.util.List;

@Mapper(
    componentModel = MappingConstants.ComponentModel.SPRING
)
public interface CardMapper {

  @Mapping(target = "id", source = "id")
  @Mapping(target = "maskedPan", source = "maskedPan")
  @Mapping(target = "expiryDate", source = "expiryDate")
  @Mapping(target = "cardType", source = "cardType")
  @Mapping(target = "bankName", source = "bankName")
  CardDetailsDto toCardDetailsDto(CardEntity cardEntity);

  List<CardDetailsDto> toCardDetailsDtoList(List<CardEntity> cardEntities);
}
