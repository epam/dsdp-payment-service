package com.epam.digital.data.platform.payment.service;

import com.epam.digital.data.platform.encryption.crypto.EncryptedPayload;
import com.epam.digital.data.platform.encryption.crypto.Encryptor;
import com.epam.digital.data.platform.encryption.exception.CryptoException;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
@RequiredArgsConstructor
public class ProviderDataEncryptionService {

  private final Encryptor encryptor;
  private final JsonMapper jsonMapper;

  public EncryptedPayload encrypt(PaymentProviderDataDto providerData) {
    if (providerData == null) {
      throw new CryptoException("Provider data is required for encryption");
    }
    return encryptor.encrypt(jsonMapper.writerFor(PaymentProviderDataDto.class)
        .writeValueAsBytes(providerData));
  }

  public PaymentProviderDataDto decrypt(EncryptedPayload payload) {
    if (payload == null || isMissing(payload.ciphertext()) || isMissing(payload.iv())
        || isMissing(payload.wrappedDek())) {
      throw new CryptoException("Incomplete provider data encryption payload");
    }
    var providerData = jsonMapper.readValue(encryptor.decrypt(payload), PaymentProviderDataDto.class);
    if (providerData == null) {
      throw new CryptoException("Decrypted provider data is missing");
    }
    return providerData;
  }

  private static boolean isMissing(String value) {
    return value == null || value.isBlank();
  }
}
