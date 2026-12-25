package vt.voyager.community_service.domain.value;

import java.time.Instant;
import java.util.UUID;

/** Một tin trùng từ khoá, chữ còn nguyên. */
public record SearchHit(
    UUID conversationId, long seq, UserId senderId, Instant sentAt, String text) {

  public SearchCursor cursor() {
    return new SearchCursor(sentAt, conversationId, seq);
  }
}
