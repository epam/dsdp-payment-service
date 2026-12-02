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

import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * Marker interface for provider-specific payment data.
 *
 * <p>Implementations carry the raw status and metadata returned by a payment provider.
 * Instances are persisted in MongoDB as part of the payment document and transferred
 * in Kafka {@code PROVIDER_STATUS_OBSERVED} events.
 *
 * <p>Jackson uses the {@code "_type"} field as a discriminator to resolve the correct
 * concrete implementation during deserialization.
 *
 * <h2>Implementation requirements</h2>
 * <ol>
 *   <li>Annotate the implementation with {@code @JsonTypeName("your-provider-name")} so that
 *       Jackson can resolve the {@code "_type"} discriminator field during deserialization.</li>
 *   <li>Register the implementation as a named subtype in a Spring {@code @Bean} of type
 *       {@code com.fasterxml.jackson.databind.Module}, typically inside a dedicated
 *       {@code @Configuration} class in the adapter module:
 *       <pre>{@code
 * @Bean
 * public Module myProviderDataModule() {
 *     var module = new SimpleModule();
 *     module.registerSubtypes(new NamedType(MyProviderData.class, "my-provider-name"));
 *     return module;
 * }
 *       }</pre>
 *       Spring Boot auto-registers any {@code Module} bean with the application
 *       {@code ObjectMapper}, so no additional wiring is needed.
 *   </li>
 * </ol>
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "_type")
public interface PaymentProviderDataDto {
}
