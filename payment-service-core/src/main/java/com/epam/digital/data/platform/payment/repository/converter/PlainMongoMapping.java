package com.epam.digital.data.platform.payment.repository.converter;

import org.bson.Document;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.stereotype.Component;

/** Uses standard Mongo mapping without encryption converters, avoiding recursive conversion. */
@Component
public class PlainMongoMapping {
  private final MappingMongoConverter delegate;

  public PlainMongoMapping() {
    var conversions = MongoCustomConversions.create(adapter -> {});
    var context = new MongoMappingContext();
    context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
    try {
      context.afterPropertiesSet();
      delegate = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
      delegate.setCustomConversions(conversions);
      delegate.afterPropertiesSet();
    } catch (Exception e) {
      throw new IllegalStateException("Cannot initialize ordinary Mongo mapping", e);
    }
  }

  public Document write(Object entity) {
    var document = new Document();
    delegate.write(entity, document);
    return document;
  }

  public <T> T read(Class<T> type, Document document) {
    return delegate.read(type, document);
  }
}
