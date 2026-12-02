package com.epam.digital.data.platform.payment.config;

import com.epam.digital.data.platform.payment.repository.converter.EncryptedMongoConverter;
import com.epam.digital.data.platform.payment.repository.converter.ProviderDataPropertyConverter;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.ReceiptEntity;
import java.util.List;
import org.springframework.core.convert.converter.Converter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;

@Configuration
public class PaymentMongoConfiguration {
  @Bean
  public MongoCustomConversions mongoCustomConversions(List<EncryptedMongoConverter> converters,
      ProviderDataPropertyConverter providerDataConverter) {
    return MongoCustomConversions.create(adapter -> {
      converters.forEach(converter -> adapter.registerConverter((Converter<?, ?>) converter));
      adapter.configurePropertyConversions(registrar -> registrar
          .registerConverter(PaymentEntity.class, "providerData", providerDataConverter)
          .registerConverter(ReceiptEntity.class, "providerData", providerDataConverter));
    });
  }
}
