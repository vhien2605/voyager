package vt.voyager.recommend_service.adapter.outbound.client;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import vt.voyager.recommend_service.application.dto.ChangesCursor;
import vt.voyager.recommend_service.application.dto.ChangesPage;
import vt.voyager.recommend_service.application.dto.SourceMessage;
import vt.voyager.recommend_service.application.port.outbound.MessageSourcePort;
import vt.voyager.recommend_service.domain.value.MessageRef;

/** API nội bộ của messaging-service. Câu trả lời thiếu trường là lỗi: coi là rỗng sẽ xoá nhầm. */
@Component
@RequiredArgsConstructor
public class MessagingServiceClient implements MessageSourcePort {
  private static final String BASE = "http://messaging-service/internal/";

  private record Item(UUID conversationId, Long seq, Instant sentAt, String text) {}

  private record Items(List<Item> items, ChangesCursor next) {}

  private record Removed(List<UUID> conversationIds) {}

  private final RestClient messagingService;

  @Override
  public List<SourceMessage> lookup(List<MessageRef> messages) {
    var answer =
        messagingService
            .post()
            .uri(BASE + "messages/lookup")
            .body(Map.of("ids", messages))
            .retrieve()
            .body(Items.class);
    return messages(answer);
  }

  @Override
  public ChangesPage changes(ChangesCursor cursor, int size) {
    String uri = BASE + "messages/changes?since={since}&size={size}";
    var request =
        cursor.afterId() == null
            ? messagingService.get().uri(uri, cursor.since(), size)
            : messagingService
                .get()
                .uri(uri + "&afterId={afterId}", cursor.since(), size, cursor.afterId());
    var answer = request.retrieve().body(Items.class);
    return new ChangesPage(messages(answer), answer.next());
  }

  @Override
  public List<UUID> removedConversations(Instant since) {
    var answer =
        messagingService
            .get()
            .uri(BASE + "conversations/removed?since={since}", since)
            .retrieve()
            .body(Removed.class);
    return Objects.requireNonNull(Objects.requireNonNull(answer).conversationIds());
  }

  private static List<SourceMessage> messages(Items answer) {
    return Objects.requireNonNull(Objects.requireNonNull(answer).items()).stream()
        .map(
            it ->
                new SourceMessage(
                    new MessageRef(Objects.requireNonNull(it.conversationId()), it.seq()),
                    Objects.requireNonNull(it.sentAt()),
                    it.text()))
        .toList();
  }
}
