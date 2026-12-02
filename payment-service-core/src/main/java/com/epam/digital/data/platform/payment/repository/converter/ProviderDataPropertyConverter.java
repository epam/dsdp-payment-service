package com.epam.digital.data.platform.payment.repository.converter;

import com.epam.digital.data.platform.encryption.crypto.EncryptedPayload;
import com.epam.digital.data.platform.encryption.exception.CryptoException;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.service.ProviderDataEncryptionService;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.convert.PropertyValueConverter;
import org.springframework.data.convert.ValueConversionContext;
import org.springframework.data.mongodb.core.mapping.MongoPersistentProperty;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
@RequiredArgsConstructor
public class ProviderDataPropertyConverter implements
    PropertyValueConverter<PaymentProviderDataDto, Document, ValueConversionContext<MongoPersistentProperty>> {
  private final ProviderDataEncryptionService encryptionService;
  private final JsonMapper jsonMapper;

  @Override
  public Document write(PaymentProviderDataDto providerData, ValueConversionContext<MongoPersistentProperty> context) {
    var payload = encryptionService.encrypt(providerData);
    return new Document("encryptedPayload", payload.ciphertext())
        .append("iv", payload.iv()).append("encryptionKeyId", payload.wrappedDek())
        .append("dekVersion", payload.dekVersion());
  }

  @Override
  public PaymentProviderDataDto read(Document document, ValueConversionContext<MongoPersistentProperty> context) {
    if (!document.containsKey("encryptedPayload") && !document.containsKey("iv")
        && !document.containsKey("encryptionKeyId") && !document.containsKey("dekVersion")) {
      return document.containsKey("_type")
          ? jsonMapper.convertValue(document, PaymentProviderDataDto.class)
          : context.read(document, PaymentProviderDataDto.class);
    }
    if (!(document.get("dekVersion") instanceof Number version)) {
      throw new CryptoException("Provider data encryption key version is missing");
    }
    return encryptionService.decrypt(new EncryptedPayload(document.getString("encryptedPayload"),
        document.getString("iv"), document.getString("encryptionKeyId"), version.intValue()));
  }
}
