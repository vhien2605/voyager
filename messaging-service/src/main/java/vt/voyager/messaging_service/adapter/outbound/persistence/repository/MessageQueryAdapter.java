package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.ATTACHMENTS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.MESSAGES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.instant;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.number;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.read;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.messaging_service.application.dto.MessageView;
import vt.voyager.messaging_service.application.dto.Quote;
import vt.voyager.messaging_service.application.port.outbound.MessageQueryPort;
import vt.voyager.messaging_service.domain.value.AttachmentKind;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageKind;
import vt.voyager.messaging_service.domain.value.MessageWindow;
import vt.voyager.messaging_service.domain.value.UserId;

/**
 * Tin, trích dẫn và file đọc trong một giao dịch đọc (hoặc giao dịch đang có): đọc đúng lúc thu hồi
 * không thấy chữ mà thiếu ảnh hay ngược lại. Trích dẫn đọc từ tin gốc, không lưu bản sao.
 */
@Repository
@RequiredArgsConstructor
public class MessageQueryAdapter implements MessageQueryPort {
  private final MongoTemplate mongo;
  private final TransactionTemplate transaction;

  @Override
  public Optional<MessageView> find(MessageId id) {
    return views(id.conversation(), query(MongoCollections.message(id))).stream().findFirst();
  }

  @Override
  public Optional<MessageView> findSent(
      ConversationId conversation, UserId sender, UUID clientMessageId) {
    return views(
            conversation,
            query(
                where("conversationId").is(conversation.value())
                    .and("senderId").is(sender.value())
                    .and("clientMessageId").is(clientMessageId)))
        .stream()
        .findFirst();
  }

  @Override
  public List<MessageView> find(ConversationId conversation, MessageWindow window) {
    var page =
        query(
                where("conversationId").is(conversation.value())
                    .and("seq").gt(window.above()).lt(window.below()))
            .with(Sort.by(window.newest() ? Sort.Direction.DESC : Sort.Direction.ASC, "seq"))
            .limit(window.size());
    return views(conversation, page);
  }

  /** Các tin của {@code page} thành màn hình, số tăng dần. */
  private List<MessageView> views(ConversationId conversation, Query page) {
    return read(
        transaction,
        () -> {
          var found = mongo.find(page, Document.class, MESSAGES);
          if (found.isEmpty()) {
            return List.<MessageView>of();
          }
          var quotedSeqs =
              found.stream()
                  .filter(it -> it.containsKey("replyToSeq"))
                  .map(it -> number(it, "replyToSeq"))
                  .distinct()
                  .toList();
          Map<Long, Document> quoted =
              quotedSeqs.isEmpty()
                  ? Map.of()
                  : of(conversation, quotedSeqs, MESSAGES).stream()
                      .collect(Collectors.toMap(it -> number(it, "seq"), Function.identity()));
          var seqs =
              Stream.concat(found.stream().map(it -> number(it, "seq")), quoted.keySet().stream())
                  .distinct()
                  .toList();
          Map<Long, List<Document>> files =
              of(conversation, seqs, ATTACHMENTS).stream()
                  .sorted(Comparator.comparingLong(it -> number(it, "position")))
                  .collect(Collectors.groupingBy(it -> number(it, "seq")));
          return found.stream()
              .sorted(Comparator.comparingLong(it -> number(it, "seq")))
              .map(it -> view(it, quoted, files))
              .toList();
        });
  }

  private List<Document> of(ConversationId conversation, List<Long> seqs, String collection) {
    return mongo.find(
        query(where("conversationId").is(conversation.value()).and("seq").in(seqs)),
        Document.class,
        collection);
  }

  private static MessageView view(
      Document it, Map<Long, Document> quoted, Map<Long, List<Document>> files) {
    long seq = number(it, "seq");
    var origin = it.containsKey("replyToSeq") ? quoted.get(number(it, "replyToSeq")) : null;
    return new MessageView(
        seq,
        new UserId(it.get("senderId", UUID.class)),
        it.get("clientMessageId", UUID.class),
        MessageKind.valueOf(it.getString("kind")),
        MessageRepositoryImpl.text(it),
        instant(it, "sentAt"),
        it.containsKey("recalledAt"),
        origin == null ? null : quote(origin, files.get(number(origin, "seq"))),
        files.getOrDefault(seq, List.of()).stream()
            .map(AttachmentQueryAdapter::attachment)
            .toList(),
        MessageRepositoryImpl.systemLine(it),
        MessageRepositoryImpl.sharedPostId(it));
  }

  private static Quote quote(Document origin, List<Document> files) {
    return new Quote(
        number(origin, "seq"),
        new UserId(origin.get("senderId", UUID.class)),
        // Chỗ duy nhất cắt chữ trích dẫn.
        cut(MessageRepositoryImpl.text(origin), Quote.MAX_CHARS),
        origin.containsKey("recalledAt"),
        files == null ? null : AttachmentKind.valueOf(files.getFirst().getString("kind")),
        MessageRepositoryImpl.sharedPostId(origin) != null);
  }

  /** {@code max} điểm mã đầu, không cắt đôi một ký tự. */
  static String cut(String text, int max) {
    return text.codePointCount(0, text.length()) <= max
        ? text
        : text.substring(0, text.offsetByCodePoints(0, max));
  }
}
