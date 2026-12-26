package vt.voyager.community_service.domain.event;

import java.util.List;
import java.util.UUID;

/** Bình luận đã xoá, để chuông bỏ các việc đó; tối đa {@link #MAX_IDS} mã mỗi event. */
public record CommentsDeleted(UUID postId, List<UUID> commentIds) implements DomainEvent {
  public static final int MAX_IDS = 500;
}
