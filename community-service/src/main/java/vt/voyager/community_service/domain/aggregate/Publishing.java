package vt.voyager.community_service.domain.aggregate;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.Draft;
import vt.voyager.community_service.domain.value.Mentions;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.PublishingKind;
import vt.voyager.community_service.domain.value.PublishingState;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Lượt đang chờ hoặc đã hỏng của một bài (ADR-001, ADR-002); xong thì mất. Chỉ được đổi khi đang giữ
 * khoá dòng bài.
 */
public class Publishing implements Aggregate<PostId> {
  public static final Duration DEADLINE = Duration.ofSeconds(20);
  /** Bài huỷ và Draft hỏng được giữ chừng này. */
  public static final Duration KEPT = Duration.ofDays(7);

  private final PostId post;
  private final PublishingKind kind;
  private final List<UserId> notified;
  private Draft draft;
  private PublishingState state;
  private long version;
  private Instant deadlineAt;
  private Instant failedAt;

  private Publishing(
      PostId post,
      PublishingKind kind,
      PublishingState state,
      long version,
      Instant deadlineAt,
      Draft draft,
      Collection<UserId> notified,
      Instant failedAt) {
    this.post = post;
    this.kind = kind;
    this.state = state;
    this.version = version;
    this.deadlineAt = deadlineAt;
    this.draft = draft;
    this.notified = new ArrayList<>(notified);
    this.failedAt = failedAt;
  }

  /**
   * @param post bài vừa lưu, đã mang Index version của lượt này
   * @param draft bản sửa; trống là bài mới
   * @param notified người sẽ được báo là vừa được nhắc, chốt từ bây giờ
   */
  public static Publishing waiting(
      Post post, Draft draft, Collection<UserId> notified, Instant now) {
    return new Publishing(
        post.id(),
        draft == null ? PublishingKind.NEW : PublishingKind.EDIT,
        PublishingState.WAITING,
        post.indexVersion(),
        deadline(now),
        draft,
        notified,
        null);
  }

  /** Cho repository đọc lại từ kho. */
  public static Publishing reconstitute(
      PostId post,
      PublishingKind kind,
      PublishingState state,
      long version,
      Instant deadlineAt,
      Draft draft,
      List<UserId> notified,
      Instant failedAt) {
    return new Publishing(post, kind, state, version, deadlineAt, draft, notified, failedAt);
  }

  public boolean waiting() {
    return state == PublishingState.WAITING;
  }

  /** Kết quả mang số này có phải của lượt đang chờ không; số khác là của lượt cũ. */
  public boolean awaits(long answered) {
    return waiting() && version == answered;
  }

  public boolean overdue(Instant now) {
    return !now.isBefore(deadlineAt);
  }

  /**
   * Nhận kết quả của lượt đang chờ. {@code true}: xong, người gọi cho hiện rồi xoá lượt này. Bị từ
   * chối hoặc quá hạn thì thành hỏng.
   */
  public boolean confirm(boolean indexed, Instant now) {
    if (indexed && !overdue(now)) {
      return true;
    }
    state = PublishingState.FAILED;
    failedAt = now.truncatedTo(ChronoUnit.MICROS);
    return false;
  }

  /**
   * Đăng lại, có thể vài ngày sau: người được báo đã chốt lúc bấm Đăng được xét lại theo {@link
   * Mentions#toNotify} với quan hệ bây giờ. Chỉ bớt, không thêm.
   *
   * @param post bài đã mang Index version của lượt mới
   */
  public void retry(Post post, Viewer author, Instant now) {
    var asLive = post.whenLive(draft == null ? post.visibility() : draft.visibility());
    notified.retainAll(Mentions.toNotify(asLive, author, new LinkedHashSet<>(notified)));
    state = PublishingState.WAITING;
    version = post.indexVersion();
    deadlineAt = deadline(now);
    failedAt = null;
  }

  /** Bài vừa thu hẹp: bản sửa và danh sách được báo hẹp theo, để không gì đưa mức rộng trở lại. */
  public void narrow(PostVisibility visibility, Circle author) {
    if (draft != null) {
      draft = draft.within(visibility);
    }
    notified.removeIf(
        it ->
            visibility == PostVisibility.ONLY_ME
                || (visibility == PostVisibility.FRIENDS && !author.friends().contains(it)));
  }

  private static Instant deadline(Instant now) {
    return now.plus(DEADLINE).truncatedTo(ChronoUnit.MICROS);
  }

  @Override
  public PostId id() {
    return post;
  }

  public PublishingKind kind() {
    return kind;
  }

  public PublishingState state() {
    return state;
  }

  public long version() {
    return version;
  }

  public Instant deadlineAt() {
    return deadlineAt;
  }

  public Draft draft() {
    return draft;
  }

  public List<UserId> notified() {
    return List.copyOf(notified);
  }

  public Instant failedAt() {
    return failedAt;
  }

  @Override
  public boolean equals(Object other) {
    return other instanceof Publishing it && post.equals(it.post);
  }

  @Override
  public int hashCode() {
    return post.hashCode();
  }
}
