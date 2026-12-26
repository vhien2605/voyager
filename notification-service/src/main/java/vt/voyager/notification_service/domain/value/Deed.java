package vt.voyager.notification_service.domain.value;

import java.time.Duration;
import java.util.UUID;

/**
 * Một việc cần báo: thuộc loại dòng nào, gom theo chỗ nào ({@code group} trống là mỗi việc một
 * dòng) và do bình luận nào ({@code cause}).
 */
public record Deed(NotificationKind kind, String group, UUID postId, UUID commentId, UUID cause) {

  /** Việc của bài xảy ra trong khoảng này sau lúc chặn vẫn bị bỏ: nơi phát còn nhớ quan hệ cũ. */
  public static final Duration BLOCK_GRACE = Duration.ofSeconds(60);

  private static final UUID NO_COMMENT = new UUID(0, 0);

  public static Deed follower() {
    var kind = NotificationKind.NEW_FOLLOWERS;
    return new Deed(kind, kind.name(), null, null, NO_COMMENT);
  }

  /** Cảm xúc gom theo bài, hoặc theo bình luận được bày tỏ. */
  public static Deed reaction(UUID postId, UUID commentId) {
    return commentId == null
        ? grouped(NotificationKind.POST_REACTION, postId, postId, null)
        : grouped(NotificationKind.COMMENT_REACTION, commentId, postId, commentId);
  }

  /** Bình luận gom theo bài, câu trả lời theo bình luận gốc, nhắc tên mỗi lần một dòng. */
  public static Deed comment(NoticeReason reason, UUID postId, UUID commentId, UUID rootId) {
    return switch (reason) {
      case COMMENT -> grouped(NotificationKind.POST_COMMENT, postId, postId, commentId);
      case REPLY -> grouped(NotificationKind.COMMENT_REPLY, rootId, postId, commentId);
      case MENTION -> mention(postId, commentId);
    };
  }

  public static Deed mention(UUID postId, UUID commentId) {
    return new Deed(
        NotificationKind.MENTION,
        null,
        postId,
        commentId,
        commentId == null ? NO_COMMENT : commentId);
  }

  private static Deed grouped(NotificationKind kind, UUID place, UUID postId, UUID commentId) {
    return new Deed(
        kind,
        kind.name() + ":" + place,
        postId,
        commentId,
        commentId == null ? NO_COMMENT : commentId);
  }
}
