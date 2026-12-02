package com.epam.digital.data.platform.paymentcontext;

import com.epam.digital.data.platform.payment.PaymentServiceCoreAutoconfiguration;

import com.epam.digital.data.platform.encryption.crypto.Encryptor;
import com.epam.digital.data.platform.payment.config.PaymentAuditAutoConfiguration;
import com.epam.digital.data.platform.payment.service.PaymentService;
import com.epam.digital.data.platform.starter.audit.service.AuditService;
import com.epam.digital.data.platform.starter.kafka.KafkaAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.ApplicationContext;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.ProducerFactory;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(classes = PaymentServiceContextTest.Application.class,
    webEnvironment = SpringBootTest.WebEnvironment.NONE,
    properties = {
        "spring.application.name=payment-service-test",
        "payment.client-id=test-client",
        "payment.expiration-period=10m",
        "payment.reconciliation.cron=-",
        "payment.reconciliation.pending-poll-intervals[0].interval=5m",
        "payment.reconciliation.backoff.initial-interval=10s",
        "payment.reconciliation.backoff.multiplier=2",
        "payment.reconciliation.backoff.max-interval=2m",
        "payment.reconciliation.backoff.jitter=5s",
        "data-platform.kafka.producer.enabled=true",
        "data-platform.kafka.consumer.enabled=true",
        "data-platform.kafka.bootstrap=localhost:9092",
        "data-platform.kafka.consumer.group-id=payment-service-test",
        "data-platform.kafka.topic-properties.creation.enabled=false",
        "data-platform.kafka.topics.payment-provider-events-topic=payment-provider-events"
    })
class PaymentServiceContextTest {
  @MockitoBean MongoTemplate mongoTemplate;
  @MockitoBean Encryptor encryptor;
  @MockitoBean AuditService auditService;
  @MockitoBean KafkaListenerEndpointRegistry listenerRegistry;
  @Autowired ApplicationContext context;

  @Test
  void contextLoadsWithPaymentKafkaSerializers() {
    assertThat(context.getBean(PaymentService.class)).isNotNull();
    assertThat(context.getBeansOfType(ConsumerFactory.class)).containsOnlyKeys("consumerFactoryCustomDeserializers");
    assertThat(context.getBeansOfType(ProducerFactory.class)).hasSize(1);
    assertThat(context.containsBean("valueSerializer")).isTrue();
    assertThat(context.containsBean("valueDeserializer")).isTrue();
  }

  @Configuration(proxyBeanMethods = false)
  @ImportAutoConfiguration({PaymentServiceCoreAutoconfiguration.class, PaymentAuditAutoConfiguration.class,
      JacksonAutoConfiguration.class, KafkaAutoConfiguration.class})
  static class Application {}
}
