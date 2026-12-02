package com.epam.digital.data.platform.payment.repository;

import com.epam.digital.data.platform.encryption.crypto.AesGcmEncryption;
import com.epam.digital.data.platform.encryption.crypto.DefaultEncryptor;
import com.epam.digital.data.platform.encryption.keying.DataKey;
import com.epam.digital.data.platform.encryption.keying.KeyProvider;
import com.epam.digital.data.platform.payment.config.PaymentMongoConfiguration;
import com.epam.digital.data.platform.payment.model.PaymentEntity;
import com.epam.digital.data.platform.payment.model.PaymentProviderDataDto;
import com.epam.digital.data.platform.payment.model.PaymentStatus;
import com.epam.digital.data.platform.payment.model.ReceiptEntity;
import com.epam.digital.data.platform.payment.service.ProviderDataEncryptionService;
import com.epam.digital.data.platform.payment.repository.converter.ProviderDataPropertyConverter;
import org.springframework.data.mongodb.core.convert.UpdateMapper;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import com.mongodb.client.MongoDatabase;
import com.mongodb.client.MongoCollection;
import com.mongodb.client.model.ReplaceOptions;
import org.bson.conversions.Bson;
import org.mockito.ArgumentCaptor;
import com.fasterxml.jackson.annotation.JsonTypeName;
import java.time.LocalDateTime;
import java.util.List;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.jsontype.NamedType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;

class PaymentMongoConvertersTest {
  private MappingMongoConverter converter;
  private MongoMappingContext context;
  private ProviderDataEncryptionService encryption;
  private JsonMapper jsonMapper;

  @BeforeEach
  void setUp() throws Exception {
    var keys = mock(KeyProvider.class);
    var key = new byte[32];
    when(keys.getDataKey()).thenReturn(new DataKey(key, "wrapped-key", 1));
    when(keys.decryptDataKey("wrapped-key")).thenReturn(key);
    var mapper = JsonMapper.builder().registerSubtypes(new NamedType(TestData.class, "test")).build();
    jsonMapper = mapper;
    encryption = spy(new ProviderDataEncryptionService(new DefaultEncryptor(keys, new AesGcmEncryption()), mapper));
    var conversions = new PaymentMongoConfiguration().mongoCustomConversions(List.of(),
        new ProviderDataPropertyConverter(encryption, mapper));
    context = new MongoMappingContext();
    context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
    context.afterPropertiesSet();
    converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
    converter.setCustomConversions(conversions);
    converter.afterPropertiesSet();
  }

  @Test
  void paymentRoundTripPreservesOrdinaryFieldsAndEncryptsProviderData() {
    var now = LocalDateTime.of(2026, 10, 6, 12, 0);
    var id = new ObjectId();
    var payment = PaymentEntity.builder().id(id.toHexString()).paymentId("payment-1").userId("user-1")
        .provider("provider-1").status(PaymentStatus.PENDING).version(3).createdAt(now)
        .expiresAt(now.plusHours(1)).updatedAt(now).additionalInputRequired(true)
        .reconciliation(PaymentEntity.Reconciliation.builder().attempts(2).claimId("claim-1").nextAt(now).build())
        .providerData(new TestData("private provider data")).build();
    var document = new Document();
    converter.write(payment, document);
    assertEncrypted(document);
    assertThat(document.toJson()).doesNotContain("private provider data");
    assertThat(document.get("_id")).isEqualTo(id);
    var result = converter.read(PaymentEntity.class, document);
    assertThat(result).isEqualTo(payment);
    assertThat(context.getRequiredPersistentEntity(PaymentEntity.class).getPersistentProperty("paymentId")).isNotNull();
  }

  @Test
  void receiptRoundTripPreservesMetadataAndEncryptsProviderData() {
    var receipt = ReceiptEntity.builder().id(new ObjectId().toHexString()).paymentId("payment-1")
        .provider("provider-1").issuedAt(LocalDateTime.of(2026, 10, 6, 12, 0)).description("receipt")
        .providerData(new TestData("private receipt HTML")).build();
    var document = new Document();
    converter.write(receipt, document);
    assertEncrypted(document);
    assertThat(document).doesNotContainKeys("receiptUrl", "renderedHtmlContent");
    assertThat(document.toJson()).doesNotContain("private receipt HTML");
    assertThat(converter.read(ReceiptEntity.class, document)).isEqualTo(receipt);
  }

  @Test
  void optionalProviderDataAndProviderOnlyProjectionNeedNoDecryption() {
    var payment = PaymentEntity.builder().paymentId("payment-1").build();
    var document = new Document();
    converter.write(payment, document);
    assertThat(document.get("providerData")).isNull();
    assertThat(document).doesNotContainKeys("encryptedPayload", "encryptionKeyId");
    assertThat(converter.read(PaymentEntity.class, document).getProviderData()).isNull();
    assertThat(converter.read(PaymentEntity.class, new Document("provider", "provider-1")).getProvider())
        .isEqualTo("provider-1");
  }

  @Test
  void legacyPlaintextJsonAndMongoDataReadWithoutDecryptingAndSaveAsCiphertext() {
    var dto = new TestData("legacy private data");
    var jsonData = Document.parse(jsonMapper.writerFor(PaymentProviderDataDto.class).writeValueAsString(dto));
    var mongoData = new com.epam.digital.data.platform.payment.repository.converter.PlainMongoMapping().write(dto);
    clearInvocations(encryption);
    var payment = converter.read(PaymentEntity.class, new Document("providerData", jsonData));
    var receipt = converter.read(ReceiptEntity.class, new Document("providerData", mongoData));
    assertThat(payment.getProviderData()).isEqualTo(dto);
    assertThat(receipt.getProviderData()).isEqualTo(dto);
    verifyNoInteractions(encryption);
    var saved = new Document();
    converter.write(payment, saved);
    assertEncrypted(saved);
    assertThat(saved.toJson()).doesNotContain("legacy private data");
  }

  @Test
  void incompleteEncryptedDataNeverFallsBackToPlaintext() {
    for (var field : List.of("encryptedPayload", "iv", "encryptionKeyId", "dekVersion")) {
      var data = new Document("_type", "test").append("receipt", "legacy private data").append(field, null);
      assertThatThrownBy(() -> converter.read(PaymentEntity.class, new Document("providerData", data)))
          .isInstanceOf(RuntimeException.class);
    }
  }

  @Test
  void incompleteEncryptionEnvelopeFails() {
    assertThatThrownBy(() -> converter.read(PaymentEntity.class, new Document("providerData", new Document("encryptedPayload", "bad"))))
        .isInstanceOf(RuntimeException.class);
  }

  @Test
  void updateMappingEncryptsProviderDataAndPreservesAtomicChanges() {
    var dto = new TestData("private updated data");
    var update = new Update().set("providerData", dto).set("status", "PENDING")
        .set("reconciliation.claimId", "claim-1").inc("version", 1);
    var mapped = new UpdateMapper(converter).getMappedObject(update.getUpdateObject(),
        context.getRequiredPersistentEntity(PaymentEntity.class));
    var set = mapped.get("$set", Document.class);
    assertEncrypted(set);
    assertThat(set.getString("status")).isEqualTo("PENDING");
    assertThat(set.getString("reconciliation.claimId")).isEqualTo("claim-1");
    assertThat(mapped.get("$inc", Document.class).get("version")).isEqualTo(1);
    assertThat(mapped.toJson()).doesNotContain("private updated data");
    assertThat(converter.read(PaymentEntity.class, new Document("providerData", set.get("providerData")))
        .getProviderData()).isEqualTo(dto);
  }

  @Test
  void templateSaveAndInsertWriteEncryptedDocuments() {
    var factory = mock(MongoDatabaseFactory.class);
    var database = mock(MongoDatabase.class);
    MongoCollection<Document> collection = mock(MongoCollection.class);
    when(factory.getMongoDatabase()).thenReturn(database);
    when(database.getCollection(any(String.class), eq(Document.class))).thenReturn(collection);
    var template = new MongoTemplate(factory, converter);
    var receipt = ReceiptEntity.builder().id(new ObjectId().toHexString()).paymentId("payment-1")
        .providerData(new TestData("private saved receipt")).build();
    template.save(receipt);
    var saved = ArgumentCaptor.forClass(Document.class);
    verify(collection).replaceOne(any(Bson.class), saved.capture(), any(ReplaceOptions.class));
    assertEncrypted(saved.getValue());
    assertThat(converter.read(ReceiptEntity.class, saved.getValue())).isEqualTo(receipt);
    var payment = PaymentEntity.builder().id(new ObjectId().toHexString()).paymentId("payment-1")
        .providerData(new TestData("private inserted payment")).build();
    template.insert(payment);
    var inserted = ArgumentCaptor.forClass(Document.class);
    verify(collection).insertOne(inserted.capture());
    assertEncrypted(inserted.getValue());
    assertThat(converter.read(PaymentEntity.class, inserted.getValue())).isEqualTo(payment);
  }

  @Test
  void insertionUpsertPreservesAlreadyEncryptedDocumentWithoutEncryptingAgain() {
    var payment = PaymentEntity.builder().paymentId("payment-1").idempotencyKey("request-1")
        .providerData(new TestData("private inserted data")).build();
    var document = new Document();
    converter.write(payment, document);
    clearInvocations(encryption);
    var mapped = new UpdateMapper(converter).getMappedObject(new Document("$setOnInsert", document),
        context.getRequiredPersistentEntity(PaymentEntity.class));
    var inserted = mapped.get("$setOnInsert", Document.class);
    assertEncrypted(inserted);
    assertThat(inserted.get("providerData")).isEqualTo(document.get("providerData"));
    verifyNoInteractions(encryption);
    assertThat(converter.read(PaymentEntity.class, inserted)).isEqualTo(payment);
  }

  @Test
  void unrelatedUpdatesAndNullValuesDoNotInvokeEncryption() {
    clearInvocations(encryption);
    var mapper = new UpdateMapper(converter);
    mapper.getMappedObject(new Update().set("status", "PENDING").getUpdateObject(),
        context.getRequiredPersistentEntity(PaymentEntity.class));
    var mapped = mapper.getMappedObject(new Update().set("providerData", null).getUpdateObject(),
        context.getRequiredPersistentEntity(PaymentEntity.class));
    assertThat(mapped.get("$set", Document.class).get("providerData")).isNull();
    var document = new Document();
    converter.write(ReceiptEntity.builder().paymentId("payment-1").build(), document);
    assertThat(converter.read(ReceiptEntity.class, document).getProviderData()).isNull();
    verifyNoInteractions(encryption);
  }

  private void assertEncrypted(Document document) {
    assertThat(document).doesNotContainKeys("encryptedPayload", "iv", "encryptionKeyId", "dekVersion");
    assertThat(document.get("providerData", Document.class))
        .containsOnlyKeys("encryptedPayload", "iv", "encryptionKeyId", "dekVersion");
  }

  @JsonTypeName("test")
  public record TestData(String receipt) implements PaymentProviderDataDto {}
}
