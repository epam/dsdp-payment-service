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

package com.epam.digital.data.platform.payment.config;

import com.epam.digital.data.platform.payment.kafka.PaymentEventEncryptionModule;
import com.epam.digital.data.platform.payment.service.PaymentProviderAdapter;
import com.epam.digital.data.platform.payment.service.ProviderDataEncryptionService;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class PaymentConfiguration {

  @Bean("paymentProviderAdapters")
  public Map<String, PaymentProviderAdapter> paymentProviderAdaptersMap(List<PaymentProviderAdapter> adapters) {
    return adapters.stream().collect(Collectors.toMap(PaymentProviderAdapter::getProvider, Function.identity()));
  }

  @Bean
  public PaymentEventEncryptionModule paymentEventEncryptionModule(
      ObjectProvider<ProviderDataEncryptionService> encryptionService) {
    return new PaymentEventEncryptionModule(encryptionService::getObject);
  }
}
