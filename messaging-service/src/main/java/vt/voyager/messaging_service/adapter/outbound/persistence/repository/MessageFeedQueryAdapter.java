package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.MESSAGES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.REMOVED_CONVERSATIONS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.instant;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.number;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.messaging_service.application.dto.FeedCursor;
import vt.voyager.messaging_service.application.dto.FeedMessage;
import vt.voyager.messaging_service.application.port.outbound.MessageFeedQueryPort;
import vt.voyager.messaging_service.domain.exception.InvalidFieldException;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageKind;

@Repository
@RequiredArgsConstructor
public class MessageFeedQueryAdapter implements MessageFeedQueryPort {
  private final MongoTemplate mongo;

  @Override
  public List<FeedMessage> find(List<MessageId> ids) {
    if (ids.isEmpty()) {
      return List.of();
    }
    var wanted = MongoCollections.any(ids.stream().map(MongoCollections::message).toList());
    return feed(mongo.find(query(wanted), Document.class, MESSAGES));
  }

  @Override
  public List<FeedMessage> changedAfter(FeedCursor after, int limit) {
    var changed = where("changedAt").gte(after.changedAt());
    if (after.id() != null) {
      if (!ObjectId.isValid(after.id())) {
        throw new InvalidFieldException("afterId");
      }
      changed.orOperator(
          where("changedAt").gt(after.changedAt()), where("_id").gt(new ObjectId(after.id())));
    }
    var oldestFirst = Sort.by("changedAt", "_id");
    return feed(
        mongo.find(query(changed).with(oldestFirst).limit(limit), Document.class, MESSAGES));
  }

  @Override
  public List<UUID> removedSince(Instant since) {
    return mongo
        .find(query(where("removedAt").gte(since)), Document.class, REMOVED_CONVERSATIONS)
        .stream()
        .map(it -> it.get("_id", UUID.class))
        .toList();
  }

  private static List<FeedMessage> feed(List<Document> messages) {
    return messages.stream()
        .map(
            it ->
                new FeedMessage(
                    it.get("conversationId", UUID.class),
                    number(it, "seq"),
                    instant(it, "sentAt"),
                    MessageKind.TEXT.name().equals(it.getString("kind"))
                            && !it.containsKey("recalledAt")
                        ? MessageRepositoryImpl.text(it)
                        : null,
                    new FeedCursor(
                        instant(it, "changedAt"), it.getObjectId("_id").toHexString())))
        .toList();
  }
}
