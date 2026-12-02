package com.epam.digital.data.platform.payment.kafka;

import com.epam.digital.data.platform.encryption.crypto.EncryptedPayload;
import com.epam.digital.data.platform.payment.model.KafkaPaymentUpdateEvent;
import com.epam.digital.data.platform.payment.service.ProviderDataEncryptionService;
import java.time.LocalDateTime;
import java.util.function.Supplier;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueDeserializer;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.module.SimpleModule;

/** Encrypts only payment events; provider DTO and HTTP mappings retain their normal behavior. */
public class PaymentEventEncryptionModule extends SimpleModule {
  public PaymentEventEncryptionModule(ProviderDataEncryptionService encryptionService) {
    this(() -> encryptionService);
  }

  public PaymentEventEncryptionModule(Supplier<ProviderDataEncryptionService> encryptionService) {
    super("payment-event-encryption");
    addSerializer(KafkaPaymentUpdateEvent.class, new ValueSerializer<>() {
      @Override
      public void serialize(KafkaPaymentUpdateEvent event, JsonGenerator generator, SerializationContext context) {
        var payload = encryptionService.get().encrypt(event.getProviderData());
        context.writeValue(generator, new WireEvent(event.getEventId(), event.getEventType(),
            event.getPaymentId(), event.getProvider(), payload.ciphertext(), payload.iv(),
            payload.dekVersion(), payload.wrappedDek(), event.getSource(), event.getReconciliationClaimId(),
            event.getObservedAt(), event.getCorrelationId()));
      }
    });
    addDeserializer(KafkaPaymentUpdateEvent.class, new ValueDeserializer<>() {
      @Override
      public KafkaPaymentUpdateEvent deserialize(JsonParser parser, DeserializationContext context) {
        var wire = context.readValue(parser, WireEvent.class);
        var providerData = encryptionService.get().decrypt(new EncryptedPayload(wire.encryptedPayload(),
            wire.iv(), wire.encryptionKeyId(), wire.dekVersion()));
        return KafkaPaymentUpdateEvent.builder().eventId(wire.eventId()).eventType(wire.eventType())
            .paymentId(wire.paymentId()).provider(wire.provider()).providerData(providerData)
            .source(wire.source())
            .reconciliationClaimId(wire.reconciliationClaimId()).observedAt(wire.observedAt())
            .correlationId(wire.correlationId()).build();
      }
    });
  }

  public record WireEvent(String eventId, String eventType, String paymentId, String provider,
      String encryptedPayload, String iv, int dekVersion, String encryptionKeyId,
      KafkaPaymentUpdateEvent.Source source, String reconciliationClaimId,
      LocalDateTime observedAt, String correlationId) {}
}
