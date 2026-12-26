package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.value.UserId;

/** Một lần gỡ hoặc cho hiện lại: ai, lúc nào, thẻ nào. Chỉ thêm, không đổi. */
public class HashtagDecision implements Entity<UUID> {
  private final UUID id;
  private final String tag;
  private final UserId moderator;
  private final boolean hidden;
  private final Instant decidedAt;

  private HashtagDecision(
      String tag, UserId moderator, boolean hidden, Instant decidedAt) {
    this.id = UUID.randomUUID();
    this.tag = tag;
    this.moderator = moderator;
    this.hidden = hidden;
    this.decidedAt = decidedAt;
  }

  static HashtagDecision of(String tag, UserId moderator, boolean hidden, Instant now) {
    return new HashtagDecision(tag, moderator, hidden, now);
  }

  @Override
  public UUID id() {
    return id;
  }

  public String tag() {
    return tag;
  }

  public UserId moderator() {
    return moderator;
  }

  public boolean hidden() {
    return hidden;
  }

  public Instant decidedAt() {
    return decidedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof HashtagDecision it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
