package vt.voyager.community_service.domain.aggregate;

import java.time.Instant;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ReactionId;
import vt.voyager.community_service.domain.value.ReactionKind;

/**
 * Cảm xúc của một người ở một bài hoặc bình luận; mỗi người tối đa một ở mỗi chỗ. {@code postId} là
 * bài chứa chỗ đó.
 */
public class Reaction implements Aggregate<ReactionId> {
  private final ReactionId id;
  private final PostId postId;
  private final Instant at;
  private ReactionKind kind;

  private Reaction(ReactionId id, PostId postId, ReactionKind kind, Instant at) {
    this.id = id;
    this.postId = postId;
    this.kind = kind;
    this.at = at;
  }

  public static Reaction first(ReactionId id, PostId postId, ReactionKind kind, Instant at) {
    return new Reaction(id, postId, kind, at);
  }

  /** Cho repository đọc lại từ kho. */
  public static Reaction reconstitute(ReactionId id, PostId postId, ReactionKind kind, Instant at) {
    return new Reaction(id, postId, kind, at);
  }

  /** Đổi loại; giờ bày tỏ lần đầu giữ nguyên, để kéo danh sách không trùng, không sót. */
  public void change(ReactionKind other) {
    kind = other;
  }

  @Override
  public ReactionId id() {
    return id;
  }

  public PostId postId() {
    return postId;
  }

  public ReactionKind kind() {
    return kind;
  }

  public Instant at() {
    return at;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Reaction it && id.equals(it.id);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }
}
