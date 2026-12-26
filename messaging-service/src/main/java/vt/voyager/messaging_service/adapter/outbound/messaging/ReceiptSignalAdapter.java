package vt.voyager.messaging_service.adapter.outbound.messaging;

import java.time.Clock;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.bson.Document;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections;
import vt.voyager.messaging_service.domain.port.ReceiptSignalPort;
import vt.voyager.messaging_service.domain.value.UserId;

/**
 * Gộp thay đổi con trỏ, mỗi giây phát một tín hiệu cho mỗi cuộc trò chuyện. Cố ý không qua outbox:
 * mất một tín hiệu thì tín hiệu sau hoặc lần tải lại vẫn đúng (ADR-005).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReceiptSignalAdapter implements ReceiptSignalPort {
  private static final String TYPE = "chat.receipts.changed";

  private record Pointer(UUID conversation, UUID user) {}

  private record Row(UUID conversationId, UUID userId, long deliveredSeq, long readSeq) {}

  private record Receipt(UUID userId, long deliveredSeq, long readSeq) {}

  private record Payload(UUID conversationId, List<Receipt> receipts, List<UUID> recipientIds) {}

  private final MongoTemplate mongo;
  private final RabbitTemplate rabbit;
  private final JsonMapper json;
  private final Clock clock;

  private final Set<Pointer> changed = ConcurrentHashMap.newKeySet();

  @Override
  public void changed(UUID conversation, UserId member) {
    changed.add(new Pointer(conversation, member.value()));
  }

  @Scheduled(fixedDelay = 1000)
  public void publish() {
    var round = Set.copyOf(changed);
    if (round.isEmpty()) {
      return;
    }
    // Bỏ khỏi tập trước khi đọc database: thay đổi tới sau lúc này nằm lại cho vòng sau.
    changed.removeAll(round);
    try {
      send(round);
    } catch (RuntimeException e) {
      log.warn("Bỏ một vòng tín hiệu Receipt: {}", e.getClass().getSimpleName());
    }
  }

  private void send(Set<Pointer> round) {
    var ids = round.stream().map(Pointer::conversation).distinct().toList();
    var conversations =
        mongo
            .find(
                new Query(Criteria.where("conversationId").in(ids))
                    .with(Sort.by("conversationId", "userId")),
                Document.class,
                MongoCollections.READ_STATES)
            .stream()
            .map(
                it ->
                    new Row(
                        it.get("conversationId", UUID.class),
                        it.get("userId", UUID.class),
                        ((Number) it.get("deliveredSeq")).longValue(),
                        ((Number) it.get("readSeq")).longValue()))
            .collect(
                Collectors.groupingBy(
                    Row::conversationId, LinkedHashMap::new, Collectors.toList()));
    conversations.forEach(
        (id, members) -> {
          var receipts = new ArrayList<Receipt>();
          for (var it : members) {
            if (round.contains(new Pointer(id, it.userId()))) {
              receipts.add(new Receipt(it.userId(), it.deliveredSeq(), it.readSeq()));
            }
          }
          if (!receipts.isEmpty()) {
            var recipients = members.stream().map(Row::userId).toList();
            rabbit.send(
                ChatExchange.NAME,
                TYPE,
                ChatExchange.envelope(
                    UUID.randomUUID(),
                    TYPE,
                    clock.instant(),
                    json.writeValueAsString(new Payload(id, receipts, recipients))));
          }
        });
  }
}
