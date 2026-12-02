package com.epam.digital.data.platform.payment.service;

import com.epam.digital.data.platform.encryption.crypto.AesGcmEncryption;
import com.epam.digital.data.platform.encryption.crypto.DefaultEncryptor;
import com.epam.digital.data.platform.encryption.exception.CryptoException;
import com.epam.digital.data.platform.encryption.keying.DataKey;
import com.epam.digital.data.platform.encryption.keying.KeyProvider;
import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.fasterxml.jackson.annotation.JsonTypeName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.NamedType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProviderDataEncryptionServiceTest {

  private JsonMapper mapper;
  private ProviderDataEncryptionService encryptionService;
  private JsonMapper kafkaMapper;

  @BeforeEach
  void setUp() {
    mapper = JsonMapper.builder().registerSubtypes(new NamedType(TestProviderData.class, "test"))
        .build();
    var keyProvider = mock(KeyProvider.class);
    var key = new byte[32];
    when(keyProvider.getDataKey()).thenReturn(new DataKey(key, "wrapped-key", 7));
    when(keyProvider.decryptDataKey("wrapped-key")).thenReturn(key);
    encryptionService = new ProviderDataEncryptionService(
        new DefaultEncryptor(keyProvider, new AesGcmEncryption()), mapper);
    kafkaMapper = mapper.rebuild().addModule(new com.epam.digital.data.platform.payment.kafka.PaymentEventEncryptionModule(encryptionService)).build();
  }

  @Test
  void kafkaRoundTripHidesPiiAndRestoresProviderSubtype() {
    var event = KafkaPaymentUpdateEvent.builder()
        .paymentId("payment-1").providerData(new TestProviderData("private receipt HTML")).build();
    var json = kafkaMapper.writeValueAsString(event);
    assertThat(json).doesNotContain("private receipt HTML", "providerData", "_type");
    assertThat(event.getProviderData()).isEqualTo(new TestProviderData("private receipt HTML"));

    var received = kafkaMapper.readValue(json, KafkaPaymentUpdateEvent.class);
    assertThat(received.getProviderData()).isEqualTo(new TestProviderData("private receipt HTML"));
  }

  @Test
  void rejectsTamperedAndUnencryptedEvents() {
    var json = "{\"encryptedPayload\":\"AAAA\",\"iv\":\"AAAA\",\"encryptionKeyId\":\"wrapped-key\",\"dekVersion\":7}";
    assertThatThrownBy(() -> kafkaMapper.readValue(json, KafkaPaymentUpdateEvent.class)).isInstanceOf(RuntimeException.class);
    assertThatThrownBy(() -> kafkaMapper.readValue("{}", KafkaPaymentUpdateEvent.class)).isInstanceOf(RuntimeException.class);
  }

  @Test
  void missingProviderDataFailsAtEncryptionBoundary() {
    assertThatThrownBy(() -> encryptionService.encrypt(null)).isInstanceOf(CryptoException.class);
  }

  @JsonTypeName("test")
  public record TestProviderData(String receiptHtml) implements PaymentProviderDataDto {}
}
