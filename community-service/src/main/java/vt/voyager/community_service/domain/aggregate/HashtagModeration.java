package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.util.Optional;
import vt.voyager.community_service.domain.value.UserId;

/** Một hashtag (đã bỏ hoa thường và dấu) đang hiện hay đang bị gỡ khỏi thịnh hành và gợi ý. */
public class HashtagModeration implements Aggregate<String> {
  private final String tag;
  private boolean hidden;

  private HashtagModeration(String tag, boolean hidden) {
    this.tag = tag;
    this.hidden = hidden;
  }

  /** Cho repository đọc lại từ kho. */
  public static HashtagModeration reconstitute(String tag, boolean hidden) {
    return new HashtagModeration(tag, hidden);
  }

  /** Trống khi thẻ đang bị gỡ sẵn: không có gì để ghi. */
  public Optional<HashtagDecision> hide(UserId moderator, Instant now) {
    return change(true, moderator, now);
  }

  public Optional<HashtagDecision> show(UserId moderator, Instant now) {
    return change(false, moderator, now);
  }

  private Optional<HashtagDecision> change(boolean hide, UserId moderator, Instant now) {
    if (hidden == hide) {
      return Optional.empty();
    }
    hidden = hide;
    return Optional.of(HashtagDecision.of(tag, moderator, hide, now));
  }

  @Override
  public String id() {
    return tag;
  }

  public boolean hidden() {
    return hidden;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof HashtagModeration it && tag.equals(it.tag);
  }

  @Override
  public int hashCode() {
    return tag.hashCode();
  }
}
