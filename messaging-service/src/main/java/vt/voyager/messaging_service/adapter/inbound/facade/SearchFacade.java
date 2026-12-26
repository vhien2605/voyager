package vt.voyager.messaging_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.messaging_service.adapter.inbound.restful.dto.response.SearchResponse;
import vt.voyager.messaging_service.application.dto.ConversationList;
import vt.voyager.messaging_service.application.port.inbound.SearchPort;
import vt.voyager.messaging_service.domain.exception.InvalidFieldException;
import vt.voyager.messaging_service.domain.value.SearchCursor;
import vt.voyager.messaging_service.domain.value.UserId;

/** Không mở giao dịch: chỉ đọc, và có hỏi user-service. */
@Component
@RequiredArgsConstructor
public class SearchFacade {
  /** Đầu năm 10000: không giờ gửi thật nào tới đây. */
  private static final long MAX_MICROS = 253_402_300_800_000_000L;

  private final SearchPort search;

  public SearchResponse search(UUID me, String q, UUID conversationId, String cursor) {
    var result = search.search(me, q, conversationId, cursor == null ? null : decode(cursor));
    return new SearchResponse(
        result.conversations().stream().map(SearchFacade::found).toList(),
        result.messages().stream()
            .map(
                it ->
                    new SearchResponse.HitResponse(
                        found(it.conversation()),
                        it.message().seq(),
                        it.message().senderId().value(),
                        it.message().sentAt(),
                        it.snippet()))
            .toList(),
        result.people().stream().map(MessageFacade::person).toList(),
        result.next() == null ? null : encode(result.next()),
        result.messagesUnavailable());
  }

  private static SearchResponse.FoundResponse found(ConversationList.Item item) {
    var it = item.summary();
    return new SearchResponse.FoundResponse(
        it.id(),
        it.kind().name(),
        it.name(),
        item.peer() == null ? null : MessageFacade.person(item.peer()),
        it.faces().stream().map(UserId::value).toList());
  }

  // Con trỏ trang: base64 của "micro giây:id cuộc:seq". Chỉ nhận đúng chuỗi mà encode sinh ra.
  private static String encode(SearchCursor cursor) {
    long micros = ChronoUnit.MICROS.between(Instant.EPOCH, cursor.sentAt());
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(
            (micros + ":" + cursor.conversationId() + ":" + cursor.seq())
                .getBytes(StandardCharsets.US_ASCII));
  }

  private static SearchCursor decode(String text) {
    try {
      var parts =
          new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII).split(":", 3);
      if (parts.length == 3) {
        long micros = Long.parseLong(parts[0]);
        long seq = Long.parseLong(parts[2]);
        if (micros >= 0 && micros < MAX_MICROS && seq > 0) {
          var cursor =
              new SearchCursor(
                  Instant.EPOCH.plus(micros, ChronoUnit.MICROS), UUID.fromString(parts[1]), seq);
          if (encode(cursor).equals(text)) {
            return cursor;
          }
        }
      }
    } catch (IllegalArgumentException e) {
      // Base64, số hoặc UUID sai dạng: rơi xuống lỗi chung.
    }
    throw new InvalidFieldException("cursor");
  }
}
