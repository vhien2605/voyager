package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.ATTACHMENTS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.CONVERSATIONS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.MESSAGES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.READ_STATES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.instant;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.number;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.read;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.messaging_service.application.dto.ConversationSummary;
import vt.voyager.messaging_service.application.dto.MessageView;
import vt.voyager.messaging_service.application.port.outbound.ConversationQueryPort;
import vt.voyager.messaging_service.domain.value.AttachmentKind;
import vt.voyager.messaging_service.domain.value.ConversationKind;
import vt.voyager.messaging_service.domain.value.MessageKind;
import vt.voyager.messaging_service.domain.value.PageCursor;
import vt.voyager.messaging_service.domain.value.UserId;

/** Danh sách đọc trong một giao dịch đọc, nên tin cuối, con trỏ và file khớp nhau. */
@Repository
@RequiredArgsConstructor
public class ConversationQueryAdapter implements ConversationQueryPort {
  private static final int PREVIEW_CHARS = 200;
  static final Sort NEWEST_FIRST = Sort.by(Sort.Direction.DESC, "lastMessageAt", "_id");

  private final MongoTemplate mongo;
  private final TransactionTemplate transaction;

  @Override
  public List<ConversationSummary> summaries(UserId user, PageCursor after, int limit) {
    var mine = withMessages(user);
    if (after != null) {
      mine.and("lastMessageAt")
          .lte(after.lastMessageAt())
          .orOperator(
              where("lastMessageAt").lt(after.lastMessageAt()),
              where("_id").lt(after.conversationId()));
    }
    return summaries(user, query(mine).with(NEWEST_FIRST).limit(limit));
  }

  @Override
  public List<ConversationSummary> summaries(UserId user, Collection<UUID> ids) {
    return summaries(user, query(withMessages(user).and("_id").in(ids)));
  }

  /** Cuộc chưa có tin không hiện trong danh sách. */
  static Criteria withMessages(UserId user) {
    return where("members.userId").is(user.value()).and("lastSeq").gt(0);
  }

  private List<ConversationSummary> summaries(UserId user, Query query) {
    return read(
        transaction,
        () -> {
          var conversations = mongo.find(query, Document.class, CONVERSATIONS);
          if (conversations.isEmpty()) {
            return List.<ConversationSummary>of();
          }
          var ids = conversations.stream().map(it -> it.get("_id", UUID.class)).toList();
          var lastMessages =
              MongoCollections.any(
                  conversations.stream()
                      .map(
                          it ->
                              where("conversationId").is(it.get("_id", UUID.class))
                                  .and("seq").is(number(it, "lastSeq")))
                      .toList());
          var last = byConversation(mongo.find(query(lastMessages), Document.class, MESSAGES));
          var states =
              byConversation(
                  mongo.find(
                      query(where("userId").is(user.value()).and("conversationId").in(ids)),
                      Document.class,
                      READ_STATES));
          Map<UUID, List<Document>> files =
              mongo.find(query(lastMessages), Document.class, ATTACHMENTS).stream()
                  .sorted(Comparator.comparingLong(it -> number(it, "position")))
                  .collect(Collectors.groupingBy(it -> it.get("conversationId", UUID.class)));
          return conversations.stream()
              .map(
                  it -> {
                    var id = it.get("_id", UUID.class);
                    var message = last.get(id);
                    return message == null
                        ? null
                        : summary(
                            user,
                            it,
                            message,
                            states.getOrDefault(id, new Document()),
                            files.getOrDefault(id, List.of()));
                  })
              .filter(Objects::nonNull)
              .toList();
        });
  }

  private static Map<UUID, Document> byConversation(List<Document> documents) {
    return documents.stream()
        .collect(
            Collectors.toMap(it -> it.get("conversationId", UUID.class), Function.identity()));
  }

  private static ConversationSummary summary(
      UserId user, Document conversation, Document last, Document state, List<Document> files) {
    var kind = ConversationKind.valueOf(conversation.getString("kind"));
    var others =
        conversation.getList("members", Document.class).stream()
            .sorted(ConversationRepositoryImpl.JOIN_ORDER)
            .map(it -> it.get("userId", UUID.class))
            .filter(it -> !it.equals(user.value()))
            .map(UserId::new)
            .toList();
    boolean direct = kind == ConversationKind.DIRECT;
    return new ConversationSummary(
        conversation.get("_id", UUID.class),
        kind,
        conversation.getString("name"),
        direct && !others.isEmpty() ? others.getFirst() : null,
        new MessageView(
            number(last, "seq"),
            new UserId(last.get("senderId", UUID.class)),
            null,
            MessageKind.valueOf(last.getString("kind")),
            MessageQueryAdapter.cut(MessageRepositoryImpl.text(last), PREVIEW_CHARS),
            instant(last, "sentAt"),
            last.containsKey("recalledAt"),
            null,
            List.of(),
            MessageRepositoryImpl.systemLine(last),
            MessageRepositoryImpl.sharedPostId(last)),
        instant(conversation, "lastMessageAt"),
        number(state, "deliveredSeq"),
        number(state, "readSeq"),
        state.getBoolean("muted", false),
        files.isEmpty() ? null : AttachmentKind.valueOf(files.getFirst().getString("kind")),
        files.size(),
        direct ? List.of() : others.stream().limit(ConversationSummary.FACES).toList());
  }

  @Override
  public int unreadCount(UserId user) {
    return read(
        transaction,
        () -> {
          var mine = query(where("userId").is(user.value()).and("muted").is(false));
          Map<UUID, Long> read =
              mongo.find(mine, Document.class, READ_STATES).stream()
                  .collect(
                      Collectors.toMap(
                          it -> it.get("conversationId", UUID.class),
                          it -> number(it, "readSeq")));
          var conversations = query(where("members.userId").is(user.value()));
          conversations.fields().include("lastSeq");
          return (int)
              mongo.find(conversations, Document.class, CONVERSATIONS).stream()
                  .filter(
                      it ->
                          number(it, "lastSeq")
                              > read.getOrDefault(it.get("_id", UUID.class), Long.MAX_VALUE))
                  .count();
        });
  }
}
