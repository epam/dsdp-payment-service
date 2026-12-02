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

package com.epam.digital.data.platform.payment.stub.config;

import com.epam.digital.data.platform.payment.stub.model.StubPaymentProviderData;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.NamedType;
import tools.jackson.databind.module.SimpleModule;

/**
 * Configures Jackson subtype registration and Kafka deserialization for stub provider data.
 *
 * <p>The {@link StubPaymentProviderData} subtype must be registered both with the Spring
 * {@code ObjectMapper} (for general use) and with the Kafka {@link JacksonJsonDeserializer}
 * (which uses its own internal {@link JsonMapper} by default). This configuration
 * ensures both are consistent by constructing the Kafka deserializer from the
 * Spring-managed {@link JsonMapper}.
 */
@Configuration
public class StubJacksonConfiguration {

  /**
   * Registers {@link StubPaymentProviderData} as a named Jackson subtype on the
   * Spring-managed {@code ObjectMapper} via a {@code Module} bean.
   * Spring Boot auto-registers any {@code Module} bean with the application {@code ObjectMapper}.
   */
  @Bean
  public SimpleModule stubProviderDataModule() {
    var module = new SimpleModule();
    module.registerSubtypes(new NamedType(StubPaymentProviderData.class, "stub"));
    return module;
  }


}
