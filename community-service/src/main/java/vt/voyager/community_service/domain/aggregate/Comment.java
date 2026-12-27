package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import java.util.UUID;
import vt.voyager.community_service.domain.exception.CommentVersionConflictException;
import vt.voyager.community_service.domain.exception.NotCommentAuthorException;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.UserId;

/** Một bình luận. {@code rootId} trống là bình luận gốc; câu trả lời luôn trỏ thẳng tới gốc. */
public class Comment implements Aggregate<CommentId> {
  private final CommentId id;
  private final PostId postId;
  private final CommentId rootId;
  private final UserId authorId;
  private final UUID clientCommentId;
  private final Instant createdAt;
  private ReactionCounts reactions;
  private long revision;
  private String text;
  private long version;
  private Instant editedAt;
  private int replyCount;

  private Comment(
      CommentId id,
      PostId postId,
      CommentId rootId,
      UserId authorId,
      UUID clientCommentId,
      String text,
      long version,
      Instant createdAt,
      Instant editedAt,
      int replyCount,
      ReactionCounts reactions,
      long revision) {
    this.id = id;
    this.postId = postId;
    this.rootId = rootId;
    this.authorId = authorId;
    this.clientCommentId = clientCommentId;
    this.text = text;
    this.version = version;
    this.createdAt = createdAt;
    this.editedAt = editedAt;
    this.replyCount = replyCount;
    this.reactions = reactions;
    this.revision = revision;
  }

  /** Bình luận gốc. */
  public static Comment root(
      CommentId id, PostId postId, UserId author, UUID clientCommentId, String text, Instant at) {
    return new Comment(
        id, postId, null, author, clientCommentId, text, 1, at, null, 0, ReactionCounts.NONE, 0);
  }

  /** Câu trả lời; trả lời một câu trả lời thì vào cùng nhánh: chỉ có hai cấp. */
  public static Comment reply(
      CommentId id,
      Comment answered,
      UserId author,
      UUID clientCommentId,
      String text,
      Instant at) {
    return new Comment(
        id,
        answered.postId,
        answered.rootId == null ? answered.id : answered.rootId,
        author,
        clientCommentId,
        text,
        1,
        at,
        null,
        0,
        ReactionCounts.NONE,
        0);
  }

  /** Cho repository đọc lại từ kho. */
  public static Comment reconstitute(
      CommentId id,
      PostId postId,
      CommentId rootId,
      UserId authorId,
      UUID clientCommentId,
      String text,
      long version,
      Instant createdAt,
      Instant editedAt,
      int replyCount,
      ReactionCounts reactions,
      long revision) {
    return new Comment(
        id,
        postId,
        rootId,
        authorId,
        clientCommentId,
        text,
        version,
        createdAt,
        editedAt,
        replyCount,
        reactions,
        revision);
  }

  /** Chỉ người viết sửa được bình luận của mình. */
  public void requireAuthor(UserId user) {
    if (!authorId.equals(user)) {
      throw new NotCommentAuthorException();
    }
  }

  /** Người sửa đọc bản cũ thì từ chối, trước khi đụng tới bất cứ gì của bình luận. */
  public void requireVersion(long seenVersion) {
    if (version != seenVersion) {
      throw new CommentVersionConflictException();
    }
  }

  /** Lưu đè bản đã xem; chữ khác hay ảnh đổi thì đánh dấu đã sửa. */
  public void edit(long seenVersion, String text, boolean pictureChanged, Instant now) {
    requireVersion(seenVersion);
    if (pictureChanged || !this.text.equals(text)) {
      this.text = text;
      editedAt = now;
    }
    version++;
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

  public void countReplies(int change) {
    if (rootId != null || replyCount + change < 0) {
      throw new IllegalStateException("Số câu trả lời không hợp lệ");
    }
    replyCount += change;
  }

  @Override
  public CommentId id() {
    return id;
  }

  public PostId postId() {
    return postId;
  }

  public CommentId rootId() {
    return rootId;
  }

  public UserId authorId() {
    return authorId;
  }

  public UUID clientCommentId() {
    return clientCommentId;
  }

  public String text() {
    return text;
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

  public int replyCount() {
    return replyCount;
  }

  public ReactionCounts reactions() {
    return reactions;
  }

  public long revision() {
    return revision;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Comment it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
