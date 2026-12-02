package com.epam.digital.data.platform.payment.config;

import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import org.apache.kafka.common.serialization.Deserializer;
import org.apache.kafka.common.serialization.Serializer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.support.serializer.ErrorHandlingDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonDeserializer;
import org.springframework.kafka.support.serializer.JacksonJsonSerializer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Kafka key/value serializer and deserializer beans used by the ddm-starter-kafka
 * {@code KafkaConsumerConfig}/{@code KafkaProducerConfig}.
 *
 */
@Configuration
public class PaymentKafkaConfiguration {

  @Bean("keySerializer")
  @ConditionalOnProperty(prefix = "data-platform.kafka.producer", name = "enabled", havingValue = "true")
  public Serializer<String> keySerializer() {
    return new StringSerializer();
  }

  @Bean("valueSerializer")
  @ConditionalOnProperty(prefix = "data-platform.kafka.producer", name = "enabled", havingValue = "true")
  public Serializer<Object> valueSerializer(JsonMapper jsonMapper) {
    return new JacksonJsonSerializer<>(jsonMapper);
  }

  @Bean("keyDeserializer")
  @ConditionalOnProperty(prefix = "data-platform.kafka.consumer", name = "enabled", havingValue = "true")
  public Deserializer<String> keyDeserializer() {
    return new ErrorHandlingDeserializer<>(new StringDeserializer());
  }

  @Bean("valueDeserializer")
  @ConditionalOnProperty(prefix = "data-platform.kafka.consumer", name = "enabled", havingValue = "true")
  public Deserializer<KafkaPaymentUpdateEvent> valueDeserializer(JsonMapper jsonMapper) {
    return new ErrorHandlingDeserializer<>(new JacksonJsonDeserializer<>(KafkaPaymentUpdateEvent.class, jsonMapper));
  }
}
