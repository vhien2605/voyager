package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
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
 * {@code published}: bài mới chỉ hiện với người khác khi đã vào chỉ mục; {@code indexVersion} tăng
 * mỗi lần nội dung cần tìm đổi.
 */
public class Post implements Aggregate<PostId> {
  private final PostId id;
  private final UserId authorId;
  private final UUID clientPostId;
  private final UUID sharedPostId;
  private Instant createdAt;
  private boolean published;
  private long indexVersion;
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
      long revision,
      boolean published,
      long indexVersion) {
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
    this.published = published;
    this.indexVersion = indexVersion;
  }

  /** Bài vừa viết: chưa hiện với ai khác. */
  public static Post written(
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
        0,
        false,
        1);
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
        0,
        false,
        1);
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
      long revision,
      boolean published,
      long indexVersion) {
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
        revision,
        published,
        indexVersion);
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
    apply(text, visibility, filesChanged, now);
  }

  /** Ghi nội dung mới vào bài; số đếm và bình luận đóng mở giữ nguyên. */
  public void apply(String text, PostVisibility visibility, boolean filesChanged, Instant now) {
    if (filesChanged || !text.equals(this.text)) {
      editedAt = now.truncatedTo(ChronoUnit.MICROS);
    }
    this.text = text;
    this.visibility = visibility;
    version++;
  }

  /**
   * Thu hẹp mức xem, không đụng tới gì khác; không hẹp hơn thì từ chối. Mở version mới để form sửa
   * mở trước đó không ghi lại được mức rộng (lost update).
   */
  public void narrow(PostVisibility narrower) {
    if (!narrower.narrowerThan(visibility)) {
      throw new InvalidFieldException("visibility");
    }
    visibility = narrower;
    version++;
  }

  /** Bài đã vào chỉ mục. */
  public void publish() {
    published = true;
    reindex();
  }

  /** Đăng lại bài đã huỷ: giờ đăng mới. */
  public void republish(Instant now) {
    createdAt = now.truncatedTo(ChronoUnit.MICROS);
    reindex();
  }

  public void reindex() {
    indexVersion++;
  }

  /** Bản của bài như khi đã hiện với mức xem này, để xét trước ai sẽ xem được. */
  public Post whenLive(PostVisibility visible) {
    return new Post(
        id,
        authorId,
        clientPostId,
        text,
        visible,
        sharedPostId,
        commentsOpen,
        broken,
        version,
        createdAt,
        editedAt,
        reactions,
        commentCount,
        shareCount,
        revision,
        true,
        indexVersion);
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
    reactions = reactions.moved(before, after);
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

  public boolean published() {
    return published;
  }

  public long indexVersion() {
    return indexVersion;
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
