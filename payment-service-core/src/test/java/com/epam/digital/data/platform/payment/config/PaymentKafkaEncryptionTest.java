package com.epam.digital.data.platform.payment.config;

import com.epam.digital.data.platform.encryption.crypto.AesGcmEncryption;
import com.epam.digital.data.platform.encryption.crypto.DefaultEncryptor;
import com.epam.digital.data.platform.encryption.crypto.Encryptor;
import com.epam.digital.data.platform.encryption.keying.DataKey;
import com.epam.digital.data.platform.encryption.keying.KeyProvider;
import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.service.ProviderDataEncryptionService;
import com.epam.digital.data.platform.starter.kafka.config.KafkaConsumerConfig;
import com.epam.digital.data.platform.starter.kafka.config.KafkaProducerConfig;
import com.epam.digital.data.platform.starter.kafka.config.properties.KafkaProperties;
import com.fasterxml.jackson.annotation.JsonTypeName;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.apache.kafka.common.header.internals.RecordHeaders;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.kafka.support.KafkaUtils;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.NamedType;
import tools.jackson.databind.module.SimpleModule;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PaymentKafkaEncryptionTest {
  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withUserConfiguration(PaymentConfiguration.class, PaymentKafkaConfiguration.class,
          PaymentMongoConfiguration.class,
          com.epam.digital.data.platform.payment.repository.converter.ProviderDataPropertyConverter.class, Fixtures.class)
      .withConfiguration(AutoConfigurations.of(JacksonAutoConfiguration.class, KafkaProducerConfig.class, KafkaConsumerConfig.class))
      .withPropertyValues("data-platform.kafka.producer.enabled=true", "data-platform.kafka.consumer.enabled=true",
          "data-platform.kafka.bootstrap=localhost:9092", "data-platform.kafka.consumer.group-id=payment-tests",
          "data-platform.kafka.consumer.trusted-packages[0]=com.epam.digital.data.platform.payment.config",
          "data-platform.kafka.consumer.trusted-packages[1]=com.epam.digital.data.platform.payment.model",
          "data-platform.kafka.producer.custom-config[enable.idempotence]=true");

  @Test
  void starterFactoriesUseSharedMapperWithoutCircularDependencies() {
    runner.run(context -> {
      assertThat(context).hasNotFailed().hasSingleBean(JsonMapper.class)
          .hasSingleBean(ConsumerFactory.class).hasSingleBean(ProducerFactory.class);
      // Checks serializer behavior; PaymentServiceContextTest covers production configuration ordering.
      assertThat(context.getBeanNamesForType(ConsumerFactory.class))
          .containsExactly("consumerFactoryCustomDeserializers");
      var mapper = context.getBean(JsonMapper.class);
      var producer = (DefaultKafkaProducerFactory<String, Object>) context.getBean(ProducerFactory.class);
      var consumer = (DefaultKafkaConsumerFactory<String, KafkaPaymentUpdateEvent>) context.getBean(ConsumerFactory.class);
      var serializer = producer.getValueSerializer();
      var deserializer = consumer.getValueDeserializer();
      serializer.configure(producer.getConfigurationProperties(), false);
      deserializer.configure(consumer.getConfigurationProperties(), false);
      var data = new TestData("private receipt");
      var event = KafkaPaymentUpdateEvent.builder().paymentId("payment-1").provider("test-provider")
          .providerData(data).source(KafkaPaymentUpdateEvent.Source.CALLBACK).correlationId("trace-1").build();
      var headers = new RecordHeaders();
      var bytes = serializer.serialize("payment-provider-events", headers, event);
      assertThat(new String(bytes, StandardCharsets.UTF_8)).doesNotContain("private receipt", "providerData");
      assertThat(event.getProviderData()).isSameAs(data);
      var received = deserializer.deserialize("payment-provider-events", headers, bytes);
      assertThat(received).isNotNull();
      assertThat(received.getProviderData()).isEqualTo(data);
      assertThat(received.getPaymentId()).isEqualTo("payment-1");
      assertThat(received.getCorrelationId()).isEqualTo("trace-1");
      assertThat(producer.getConfigurationProperties()).containsEntry("enable.idempotence", "true");
      assertThat(consumer.getConfigurationProperties()).containsEntry("group.id", "payment-tests");
      assertThat(mapper.readValue(mapper.writeValueAsBytes(data), PaymentProviderDataDto.class)).isEqualTo(data);
      assertThat(mapper.writeValueAsString(Map.of("message", "hello"))).contains("hello");
      assertThat(new String(serializer.serialize("other-topic", Map.of("message", "hello")), StandardCharsets.UTF_8))
          .contains("hello");
      var failedHeaders = new RecordHeaders();
      assertThat(deserializer.deserialize("payment-provider-events", failedHeaders, "{}".getBytes(StandardCharsets.UTF_8)))
          .isNull();
      assertThat(failedHeaders.lastHeader(KafkaUtils.VALUE_DESERIALIZER_EXCEPTION_HEADER)).isNotNull();
    });
  }

  @EnableConfigurationProperties(KafkaProperties.class)
  static class Fixtures {
    @Bean
    SimpleModule providerSubtypes() {
      var module = new SimpleModule();
      module.registerSubtypes(new NamedType(TestData.class, "test-provider"));
      return module;
    }

    @Bean
    Encryptor encryptor() {
      var keys = mock(KeyProvider.class);
      var key = new byte[32];
      when(keys.getDataKey()).thenReturn(new DataKey(key, "wrapped-key", 1));
      when(keys.decryptDataKey("wrapped-key")).thenReturn(key);
      return new DefaultEncryptor(keys, new AesGcmEncryption());
    }

    @Bean
    ProviderDataEncryptionService encryptionService(Encryptor encryptor, JsonMapper mapper) {
      return new ProviderDataEncryptionService(encryptor, mapper);
    }

    @Bean
    KafkaAdmin kafkaAdmin() {
      return mock(KafkaAdmin.class);
    }
  }

  @JsonTypeName("test-provider")
  public record TestData(String receipt) implements PaymentProviderDataDto {}
}
