package vt.voyager.community_service.application.dto;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.value.SearchCursor;
import vt.voyager.community_service.domain.value.UserId;

/** Một tin trùng từ khoá, chữ còn nguyên. */
public record SearchHit(
    UUID conversationId, long seq, UserId senderId, Instant sentAt, String text) {

  public SearchCursor cursor() {
    return new SearchCursor(sentAt, conversationId, seq);
  }
}
