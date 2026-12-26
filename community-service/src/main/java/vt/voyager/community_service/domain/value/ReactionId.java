package vt.voyager.community_service.domain.value;

import java.util.Objects;
import java.util.UUID;

/** Cảm xúc của ai ở chỗ nào; {@code target} là bài hoặc bình luận. */
public record ReactionId(UUID target, UserId user) {
  public ReactionId {
    Objects.requireNonNull(target);
    Objects.requireNonNull(user);
  }
}
