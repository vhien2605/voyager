package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.CONVERSATIONS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.MESSAGES;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.instant;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.number;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.messaging_service.application.dto.ConversationTitle;
import vt.voyager.messaging_service.application.dto.SearchHit;
import vt.voyager.messaging_service.application.port.outbound.SearchQueryPort;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.ConversationKind;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.MessageKind;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class SearchQueryAdapter implements SearchQueryPort {
  private final MongoTemplate mongo;

  @Override
  public List<SearchHit> messages(List<SearchCursor> found) {
    if (found.isEmpty()) {
      return List.of();
    }
    var originals =
        MongoCollections.any(
            found.stream()
                .map(
                    it ->
                        MongoCollections.message(
                            new MessageId(new ConversationId(it.conversationId()), it.seq())))
                .toList());
    Map<MessageId, SearchHit> hits =
        mongo.find(query(originals), Document.class, MESSAGES).stream()
            .filter(
                it ->
                    MessageKind.TEXT.name().equals(it.getString("kind"))
                        && !it.containsKey("recalledAt"))
            .map(
                it ->
                    new SearchHit(
                        it.get("conversationId", UUID.class),
                        number(it, "seq"),
                        new UserId(it.get("senderId", UUID.class)),
                        instant(it, "sentAt"),
                        MessageRepositoryImpl.text(it)))
            .collect(
                Collectors.toMap(
                    it -> new MessageId(new ConversationId(it.conversationId()), it.seq()),
                    Function.identity()));
    // Giữ thứ tự của Search index.
    return found.stream()
        .map(it -> hits.get(new MessageId(new ConversationId(it.conversationId()), it.seq())))
        .filter(Objects::nonNull)
        .toList();
  }

  @Override
  public List<ConversationTitle> titles(UserId user) {
    var mine =
        query(ConversationQueryAdapter.withMessages(user))
            .with(ConversationQueryAdapter.NEWEST_FIRST);
    mine.fields().include("kind", "name", "members.userId");
    return mongo.find(mine, Document.class, CONVERSATIONS).stream()
        .map(
            it -> {
              var peer =
                  ConversationKind.DIRECT.name().equals(it.getString("kind"))
                      ? it.getList("members", Document.class).stream()
                          .map(member -> member.get("userId", UUID.class))
                          .filter(member -> !member.equals(user.value()))
                          .findFirst()
                          .map(UserId::new)
                          .orElse(null)
                      : null;
              return new ConversationTitle(it.get("_id", UUID.class), it.getString("name"), peer);
            })
        .toList();
  }
}
