package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.NotPostAuthorException;
import vt.voyager.community_service.domain.exception.VersionConflictException;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;

/**
 * Một bài viết. {@code broken}: bài không có chữ mà mọi file đều hỏng, chỉ người đăng thấy.
 */
public record Post(
    UUID id,
    UserId authorId,
    UUID clientPostId,
    String text,
    PostVisibility visibility,
    UUID sharedPostId,
    boolean commentsOpen,
    boolean broken,
    long version,
    Instant createdAt,
    Instant editedAt,
    ReactionCounts reactions,
    int commentCount,
    int shareCount) {

  public static Post published(
      UUID clientPostId, UserId author, String text, PostVisibility visibility, Instant now) {
    return new Post(
        UUID.randomUUID(),
        author,
        clientPostId,
        text,
        visibility,
        null,
        true,
        false,
        1,
        // PostgreSQL giữ tới micro giây.
        now.truncatedTo(ChronoUnit.MICROS),
        null,
        ReactionCounts.NONE,
        0,
        0);
  }

  /** Bản nháp này thành bài chia sẻ trỏ tới {@code original}. */
  public Post sharing(UUID original) {
    return new Post(
        id,
        authorId,
        clientPostId,
        text,
        visibility,
        original,
        commentsOpen,
        broken,
        version,
        createdAt,
        editedAt,
        reactions,
        commentCount,
        shareCount);
  }

  public void requireAuthor(UserId user) {
    if (!authorId.equals(user)) {
      throw new NotPostAuthorException();
    }
  }

  /**
   * Bản sửa. Chỉ chữ đổi mới tính là "đã chỉnh sửa" (P7), đổi mức xem thì không; giờ đăng giữ
   * nguyên.
   *
   * @param seenVersion bản mà người sửa đã đọc
   */
  public Post edited(long seenVersion, String text, PostVisibility visibility, Instant now) {
    if (seenVersion != version) {
      throw new VersionConflictException();
    }
    return new Post(
        id,
        authorId,
        clientPostId,
        text,
        visibility,
        sharedPostId,
        commentsOpen,
        broken,
        version + 1,
        createdAt,
        text.equals(this.text) ? editedAt : now.truncatedTo(ChronoUnit.MICROS),
        reactions,
        commentCount,
        shareCount);
  }
}
