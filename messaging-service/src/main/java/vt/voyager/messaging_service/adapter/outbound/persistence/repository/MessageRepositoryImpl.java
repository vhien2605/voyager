package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.MESSAGES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.date;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.instant;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.number;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.putIfPresent;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;
import vt.voyager.messaging_service.domain.aggregate.Message;
import vt.voyager.messaging_service.domain.repository.MessageRepository;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageKind;
import vt.voyager.messaging_service.domain.value.SystemAction;
import vt.voyager.messaging_service.domain.value.SystemLine;
import vt.voyager.messaging_service.domain.value.UserId;

/** Phần riêng của từng dạng tin nằm trong {@code content}. */
@Repository
@RequiredArgsConstructor
public class MessageRepositoryImpl implements MessageRepository {
  private final MongoTemplate mongo;

  @Override
  public void add(Message message) {
    var content = new Document();
    var line = message.line();
    if (line == null) {
      content.append("text", message.text());
      putIfPresent(content, "sharedPostId", message.sharedPostId());
    } else {
      var system =
          new Document("action", line.action().name())
              .append("subjects", line.userIds().stream().map(UserId::value).toList());
      putIfPresent(system, "name", line.name());
      putIfPresent(
          system, "newAdmin", line.newAdminId() == null ? null : line.newAdminId().value());
      content.append("system", system);
    }
    var document =
        new Document("conversationId", message.id().conversation().value())
            .append("seq", message.id().seq())
            .append("senderId", message.sender().value())
            .append("clientMessageId", message.clientMessageId())
            .append("kind", message.kind().name())
            .append("content", content)
            .append("sentAt", date(message.sentAt()))
            .append("changedAt", date(message.sentAt()));
    putIfPresent(document, "replyToSeq", message.replyTo());
    mongo.insert(document, MESSAGES);
  }

  @Override
  public void save(Message message) {
    // Thu hồi chồng lên trả lời hoặc thu hồi lần hai: người gọi đã khoá cuộc trò chuyện.
    var update = new Update();
    if (message.recalled()) {
      update
          .unset("content.text")
          .unset("content.sharedPostId")
          .unset("replyToSeq")
          .set("recalledAt", date(message.recalledAt()))
          .set("changedAt", date(message.recalledAt()));
    } else {
      update.set("content.text", message.text());
    }
    mongo.updateFirst(query(MongoCollections.message(message.id())), update, MESSAGES);
  }

  @Override
  public Optional<Message> find(MessageId id) {
    return Optional.ofNullable(
            mongo.findOne(query(MongoCollections.message(id)), Document.class, MESSAGES))
        .map(
            it ->
                Message.reconstitute(
                    id,
                    new UserId(it.get("senderId", UUID.class)),
                    it.get("clientMessageId", UUID.class),
                    MessageKind.valueOf(it.getString("kind")),
                    text(it),
                    it.containsKey("replyToSeq") ? number(it, "replyToSeq") : null,
                    instant(it, "sentAt"),
                    instant(it, "recalledAt"),
                    systemLine(it),
                    sharedPostId(it)));
  }

  @Override
  public void removeAll(ConversationId conversation) {
    mongo.remove(query(where("conversationId").is(conversation.value())), MESSAGES);
  }

  /** Rỗng khi đã thu hồi hoặc là System line. */
  static String text(Document message) {
    var content = message.get("content", Document.class);
    var text = content == null ? null : content.getString("text");
    return text == null ? "" : text;
  }

  static UUID sharedPostId(Document message) {
    var content = message.get("content", Document.class);
    return content == null ? null : content.get("sharedPostId", UUID.class);
  }

  /** null cho tin của người dùng. */
  static SystemLine systemLine(Document message) {
    var content = message.get("content", Document.class);
    var system = content == null ? null : content.get("system", Document.class);
    if (system == null) {
      return null;
    }
    var newAdmin = system.get("newAdmin", UUID.class);
    List<UUID> subjects = system.getList("subjects", UUID.class);
    return new SystemLine(
        SystemAction.valueOf(system.getString("action")),
        subjects.stream().map(UserId::new).toList(),
        system.getString("name"),
        newAdmin == null ? null : new UserId(newAdmin));
  }
}
