package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.EnumMap;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.NotPostAuthorException;
import vt.voyager.community_service.domain.exception.VersionConflictException;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;
import java.util.Collection;
import vt.voyager.community_service.domain.value.AttachmentStatus;

/**
 * Một bài viết. {@code broken}: bài không có chữ mà mọi file đều hỏng, chỉ người đăng thấy. {@code
 * version} là bản của nội dung, người sửa phải đọc đúng bản; {@code revision} là bản của các số đếm.
 */
public class Post implements Aggregate<PostId> {
  private final PostId id;
  private final UserId authorId;
  private final UUID clientPostId;
  private final UUID sharedPostId;
  private final Instant createdAt;
  private String text;
  private PostVisibility visibility;
  private long version;
  private Instant editedAt;
  private boolean commentsOpen;
  private boolean broken;
  private ReactionCounts reactions;
  private int commentCount;
  private int shareCount;
  private long revision;

  private Post(
      PostId id,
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
      int shareCount,
      long revision) {
    this.id = id;
    this.authorId = authorId;
    this.clientPostId = clientPostId;
    this.text = text;
    this.visibility = visibility;
    this.sharedPostId = sharedPostId;
    this.commentsOpen = commentsOpen;
    this.broken = broken;
    this.version = version;
    this.createdAt = createdAt;
    this.editedAt = editedAt;
    this.reactions = reactions;
    this.commentCount = commentCount;
    this.shareCount = shareCount;
    this.revision = revision;
  }

  public static Post published(
      UUID clientPostId, UserId author, String text, PostVisibility visibility, Instant now) {
    return new Post(
        new PostId(UUID.randomUUID()),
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
        0,
        0);
  }

  /** Bài chia sẻ: một bài mới như mọi bài, trỏ tới {@code original} (luôn là bài không chia sẻ). */
  public static Post sharing(
      UUID clientPostId,
      UserId author,
      String text,
      PostVisibility visibility,
      UUID original,
      Instant now) {
    return new Post(
        new PostId(UUID.randomUUID()),
        author,
        clientPostId,
        text,
        visibility,
        original,
        true,
        false,
        1,
        now.truncatedTo(ChronoUnit.MICROS),
        null,
        ReactionCounts.NONE,
        0,
        0,
        0);
  }

  /** Cho repository đọc lại từ kho. */
  public static Post reconstitute(
      PostId id,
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
      int shareCount,
      long revision) {
    return new Post(
        id,
        authorId,
        clientPostId,
        text,
        visibility,
        sharedPostId,
        commentsOpen,
        broken,
        version,
        createdAt,
        editedAt,
        reactions,
        commentCount,
        shareCount,
        revision);
  }

  public void requireAuthor(UserId user) {
    if (!authorId.equals(user)) {
      throw new NotPostAuthorException();
    }
  }

  /** Người sửa đọc bản cũ thì từ chối, trước khi đụng tới bất cứ gì của bài. */
  public void requireVersion(long seenVersion) {
    if (seenVersion != version) {
      throw new VersionConflictException();
    }
  }

  /**
   * Sửa bài. Chữ đổi, hay bộ file hoặc thứ tự file đổi, thì tính là "đã chỉnh sửa" (P7, FR-004);
   * đổi mức xem thì không. Giờ đăng giữ nguyên.
   *
   * @param seenVersion bản mà người sửa đã đọc
   */
  public void edit(
      long seenVersion,
      String text,
      PostVisibility visibility,
      boolean filesChanged,
      Instant now) {
    requireVersion(seenVersion);
    if (filesChanged || !text.equals(this.text)) {
      editedAt = now.truncatedTo(ChronoUnit.MICROS);
    }
    this.text = text;
    this.visibility = visibility;
    version++;
  }

  /** Tắt hoặc bật bình luận; version của nội dung không đổi. */
  public void setCommenting(boolean open) {
    commentsOpen = open;
  }

  public void countComments(int change) {
    if (commentCount + change < 0) {
      throw new IllegalStateException("Số bình luận không hợp lệ");
    }
    commentCount += change;
  }

  /** Thêm hay bớt lượt chia sẻ, không xuống dưới không; nội dung và revision giữ nguyên. */
  public void countShares(int change) {
    shareCount = Math.max(0, shareCount + change);
  }

  /**
   * Một người bắt đầu, đổi hoặc thôi bày tỏ; {@code null} là không có. Chỉ gọi khi đang giữ khoá
   * dòng bài.
   *
   * @return revision mới, cho bên nhận event biết việc nào xảy ra sau
   */
  public long countReaction(ReactionKind before, ReactionKind after) {
    if (before == after) {
      return revision;
    }
    var counts = new EnumMap<ReactionKind, Integer>(reactions.counts());
    if (before != null) {
      // Số âm nghĩa là cột đếm đã lệch khỏi số dòng: dừng, không che đi.
      if (counts.merge(before, -1, Integer::sum) < 0) {
        throw new IllegalStateException("Số cảm xúc không được âm");
      }
    }
    if (after != null) {
      counts.merge(after, 1, Integer::sum);
    }
    reactions = new ReactionCounts(counts);
    return ++revision;
  }

  /**
   * Xét lại bài hỏng từ trạng thái các file của bài: không có chữ mà mọi file đều hỏng. Gọi sau mỗi
   * lần chữ hay file đổi; không phải một bản sửa nên version giữ nguyên.
   */
  public void refreshBroken(Collection<AttachmentStatus> files) {
    broken =
        text.isEmpty()
            && !files.isEmpty()
            && files.stream().allMatch(it -> it == AttachmentStatus.FAILED);
  }

  @Override
  public PostId id() {
    return id;
  }

  public UserId authorId() {
    return authorId;
  }

  public UUID clientPostId() {
    return clientPostId;
  }

  public String text() {
    return text;
  }

  public PostVisibility visibility() {
    return visibility;
  }

  public UUID sharedPostId() {
    return sharedPostId;
  }

  public boolean commentsOpen() {
    return commentsOpen;
  }

  public boolean broken() {
    return broken;
  }

  public long version() {
    return version;
  }

  public Instant createdAt() {
    return createdAt;
  }

  public Instant editedAt() {
    return editedAt;
  }

  public ReactionCounts reactions() {
    return reactions;
  }

  public int commentCount() {
    return commentCount;
  }

  public int shareCount() {
    return shareCount;
  }

  public long revision() {
    return revision;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Post it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
