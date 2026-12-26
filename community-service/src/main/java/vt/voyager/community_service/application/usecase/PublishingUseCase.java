package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.FileChange;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.dto.PublishingTurn;
import vt.voyager.community_service.application.port.inbound.PublishingPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.aggregate.PostQuota;
import vt.voyager.community_service.domain.aggregate.Publishing;
import vt.voyager.community_service.domain.event.PostFilesChanged;
import vt.voyager.community_service.domain.event.PostIndexChanged;
import vt.voyager.community_service.domain.event.PostIndexRequested;
import vt.voyager.community_service.domain.exception.NothingToRetryException;
import vt.voyager.community_service.domain.exception.PostPublishingException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.repository.PostQuotaRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.repository.PublishingRepository;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.Draft;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.PublishingKind;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Saga đăng và sửa bài. Mọi thay đổi của một lượt chạy khi đang giữ khoá dòng bài, rồi mới đọc lại
 * lượt đó. Thứ tự khoá: người đăng (khi đổi sổ lượt), bài chia sẻ, bài gốc, rồi các dòng còn lại.
 */
@RequiredArgsConstructor
public class PublishingUseCase implements PublishingPort {
  private static final int BATCH = 500;

  private final PostRepository posts;
  private final PublishingRepository publishings;
  private final PostQuotaRepository quotas;
  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final PostFilesUseCase files;
  private final PostTagsUseCase tags;
  private final PostShareUseCase shares;
  private final PostRemovalUseCase removal;
  private final EventPublisherPort events;
  private final Clock clock;

  // Phần cho việc đăng, sửa; chạy trong giao dịch của người gọi, đã khoá người đăng hoặc dòng bài.

  /** Ghi lượt chờ mới (thay Draft hỏng nếu có) và gửi lệnh lập chỉ mục. */
  public void start(Post post, Draft draft, Collection<UserId> notified) {
    request(Publishing.waiting(post, draft, notified, clock.instant()));
  }

  public void requireNoneWaiting(PostId post) {
    if (publishings.find(post).filter(Publishing::waiting).isPresent()) {
      throw new PostPublishingException();
    }
  }

  public void forget(PostId post) {
    publishings.remove(post);
  }

  public void narrowed(Post post, Circle author) {
    publishings
        .find(post.id())
        .ifPresent(
            it -> {
              it.narrow(post.visibility(), author);
              publishings.save(it);
            });
  }

  public void changed(Post post) {
    events.publish(new PostIndexChanged(post.id().value(), post.indexVersion()));
  }

  // Kết quả và vòng quét.

  @Override
  public void answer(UUID postId, long version, boolean indexed) {
    var id = new PostId(postId);
    var now = clock.instant();
    var seen = publishings.find(id).filter(it -> it.awaits(version)).orElse(null);
    if (seen == null) {
      return;
    }
    // Trả lượt đăng thì khoá người trước dòng bài, cùng thứ tự với lúc đăng.
    PostQuota quota =
        seen.kind() == PublishingKind.NEW && (!indexed || seen.overdue(now))
            ? posts.find(id).map(it -> quotas.lock(it.authorId())).orElse(null)
            : null;
    // Kết quả tới cùng lúc vòng quét hết hạn, hay lúc bài bị xoá: khoá dòng bài rồi đọc lại lượt,
    // chỉ lượt còn chờ đúng version mới được đổi.
    var post = posts.lock(id).orElse(null);
    var publishing = publishings.find(id).filter(it -> it.awaits(version)).orElse(null);
    if (post == null || publishing == null) {
      return;
    }
    if (publishing.confirm(indexed, now)) {
      succeed(post, publishing, now);
    } else {
      fail(post, publishing, quota);
    }
    events.publish(new PostFilesChanged(postId, null, List.of(post.authorId().value())));
  }

  private void succeed(Post post, Publishing publishing, Instant now) {
    var draft = publishing.draft();
    if (draft == null) {
      post.publish();
      shares.count(post);
    } else {
      apply(post, draft, now);
    }
    posts.save(post);
    publishings.remove(post.id());
    changed(post);
    tags.announce(post, publishing.notified());
  }

  /** Chỉ đổi phần nội dung, nên cảm xúc và bình luận tới trong lúc chờ giữ nguyên số đếm. */
  private void apply(Post post, Draft draft, Instant now) {
    var ids = draft.attachmentIds().stream().map(AttachmentId::value).toList();
    var saved = files.save(post, new FileChange(ids, false), null);
    post.apply(draft.text(), draft.visibility(), saved.changed(), now);
    post.refreshBroken(saved.statuses());
    post.reindex();
    posts.saveMarks(post, draft.mentions());
  }

  private void fail(Post post, Publishing publishing, PostQuota quota) {
    post.reindex();
    posts.save(post);
    publishings.save(publishing);
    if (quota != null) {
      quota.giveBack();
      quotas.save(quota, post.id());
    }
    changed(post);
  }

  @Override
  public List<PublishingTurn> overdue() {
    return publishings.overdue(clock.instant(), BATCH).stream()
        .map(it -> new PublishingTurn(it.id().value(), it.version()))
        .toList();
  }

  // Việc của người đăng.

  @Override
  public Viewer authorizeOwn(UUID me, boolean moderator, UUID postId) {
    var viewer = access.viewer(new UserId(me), moderator);
    if (!access.requireEvenUnpublished(viewer, postId).authorId().equals(viewer.user())) {
      throw new PostUnavailableException();
    }
    return viewer;
  }

  @Override
  public Post retry(Viewer author, UUID postId) {
    var id = new PostId(postId);
    var seen = publishings.find(id).orElse(null);
    if (seen == null) {
      // Bài vừa bị xoá thì lượt mất theo: trả lời như không có bài.
      posts.find(id).orElseThrow(PostUnavailableException::new);
      throw new NothingToRetryException();
    }
    // Bài mới lấy một lượt đăng: khoá người trước dòng bài.
    var quota = seen.kind() == PublishingKind.NEW ? quotas.lock(author.user()) : null;
    // Bấm hai lần, hay đăng lại lúc đang xoá: khoá dòng bài rồi mới đọc lại lượt.
    var post = posts.lock(id).orElseThrow(PostUnavailableException::new);
    var publishing = publishings.find(id).orElseThrow(NothingToRetryException::new);
    if (publishing.waiting()) {
      return post;
    }
    var now = clock.instant();
    if (publishing.kind() == PublishingKind.NEW) {
      quota.take(now);
      post.republish(now);
      posts.save(post);
      // Trang hashtag xếp theo giờ đăng ghi ở bảng thẻ.
      posts.saveMarks(post, posts.mentionsOf(id));
      quotas.save(quota, id);
    } else {
      post.reindex();
      posts.save(post);
    }
    publishing.retry(post, author, now);
    request(publishing);
    return post;
  }

  @Override
  public void discard(UUID postId) {
    // Bỏ cùng lúc với đăng lại hay kết quả: khoá dòng bài rồi mới đọc lượt.
    var post = posts.lock(new PostId(postId)).orElseThrow(PostUnavailableException::new);
    var publishing = publishings.find(post.id()).orElse(null);
    if (publishing == null) {
      return;
    }
    if (publishing.waiting()) {
      throw new PostPublishingException();
    }
    remove(post, publishing);
  }

  @Override
  public Viewer authorizeNarrowing(UUID me, boolean moderator, UUID postId) {
    var viewer = access.viewer(new UserId(me), moderator);
    access.requireFull(viewer, postId).requireAuthor(viewer.user());
    return viewer;
  }

  @Override
  public Post narrow(Viewer author, UUID postId, PostVisibility visibility) {
    // Thu hẹp cùng lúc áp Draft hay sửa: khoá dòng bài, hạ mức của cả bài và Draft.
    var post = posts.lock(new PostId(postId)).orElseThrow(PostUnavailableException::new);
    post.narrow(visibility);
    post.reindex();
    posts.save(post);
    narrowed(post, author.circle());
    changed(post);
    return post;
  }

  @Override
  public PostView view(Viewer author, Post post) {
    return views.of(author, List.of(post)).stream()
        .findFirst()
        .orElseThrow(PostUnavailableException::new);
  }

  @Override
  public List<UUID> expired() {
    return publishings.failedBefore(clock.instant().minus(Publishing.KEPT), BATCH).stream()
        .map(it -> it.id().value())
        .toList();
  }

  @Override
  public void drop(UUID postId) {
    // Dọn cùng lúc người đăng bấm Đăng lại: khoá dòng bài rồi xét lại.
    var post = posts.lock(new PostId(postId)).orElse(null);
    if (post == null) {
      return;
    }
    var before = clock.instant().minus(Publishing.KEPT);
    publishings
        .find(post.id())
        .filter(it -> !it.waiting() && it.failedAt().isBefore(before))
        .ifPresent(it -> remove(post, it));
  }

  private void remove(Post post, Publishing publishing) {
    if (publishing.kind() == PublishingKind.NEW) {
      removal.remove(post);
    } else {
      files.dropStaged(post.id());
      publishings.remove(post.id());
    }
  }

  private void request(Publishing publishing) {
    publishings.save(publishing);
    events.publish(
        new PostIndexRequested(
            publishing.id().value(), publishing.version(), publishing.deadlineAt()));
  }
}
