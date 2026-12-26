package vt.voyager.community_service.application.usecase;

import java.time.Clock;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.NewPost;
import vt.voyager.community_service.application.dto.PostChange;
import vt.voyager.community_service.application.dto.PostEdit;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.application.dto.PostWrite;
import vt.voyager.community_service.application.port.inbound.PostWritePort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.aggregate.PostQuota;
import vt.voyager.community_service.domain.aggregate.VideoQuota;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.Draft;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.exception.PostUnavailableException;
import vt.voyager.community_service.domain.repository.PostQuotaRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.PostText;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;
import vt.voyager.community_service.application.dto.FileChange;

/** Đăng, sửa, xoá bài. */
@RequiredArgsConstructor
public class PostWriteUseCase implements PostWritePort {
  private final PostRepository posts;
  private final PostQuotaRepository quotas;
  private final PostAccessUseCase access;
  private final PostViewUseCase views;
  private final PostRemovalUseCase removal;
  private final PostFilesUseCase files;
  private final PostTagsUseCase tags;
  private final PostShareUseCase shares;
  private final Clock clock;
  private final CommentersUseCase commenters;
  private final PublishingUseCase publishing;

  @Override
  public PostWrite prepareCreate(UUID me, boolean moderator, NewPost request) {
    if (request.clientPostId() == null) {
      throw new InvalidFieldException("clientPostId");
    }
    var author = new UserId(me);
    // Gửi lại: trả bài đã lưu trước khi kiểm bất cứ gì khác, kể cả lượt đăng (EC-001).
    var stored = posts.findByClient(author, request.clientPostId());
    if (stored.isPresent()) {
      return stored(access.viewer(author, moderator), stored.get());
    }
    shares.refuseFiles(request.sharedPostId(), request.attachmentIds());
    // Hỏi Circle trước khi ghi: user-service hỏng thì 503 mà chưa lưu gì.
    var viewer = access.viewer(author, moderator);
    var marked = tags.prepare(viewer, List.of(), request.text(), request.mentions(), Set.of());
    var change = files.prepare(author, request.attachmentIds());
    boolean mayBeEmpty = request.sharedPostId() != null || !change.ids().isEmpty();
    var text = marked.body(PostText.bodyOf(marked.counted(), mayBeEmpty));
    var visibility = PostVisibility.of(request.visibility());
    var draft =
        request.sharedPostId() == null
            ? Post.written(request.clientPostId(), author, text, visibility, clock.instant())
            : Post.sharing(
                request.clientPostId(),
                author,
                text,
                visibility,
                shares.originalOf(viewer, request.sharedPostId()),
                clock.instant());
    return new PostWrite(viewer, draft, false, marked, change);
  }

  @Override
  public PostWrite create(PostWrite write) {
    var draft = write.post();
    var author = draft.authorId();
    // Gửi song song: cùng mã thành hai bài, hay cùng thấy còn lượt thứ 50 (write skew). Khoá theo
    // người đăng rồi mới đọc; unique (author_id, client_post_id) là lớp chặn cuối.
    var quota = quotas.lock(author);
    var stored = posts.findByClient(author, draft.clientPostId());
    if (stored.isPresent()) {
      return stored(write.viewer(), stored.get());
    }
    var now = clock.instant();
    quota.take(now);
    var videos = files.lockVideo(author, write.files());
    shares.verify(write.viewer(), draft);
    posts.add(draft);
    posts.saveMarks(draft, write.marked().mentions());
    if (!write.files().ids().isEmpty()) {
      // Mọi file vừa gắn đều đang xử lý nên bài mới chưa thể hỏng.
      files.save(draft, write.files(), videos);
    }
    publishing.start(
        draft,
        null,
        tags.toNotify(
            write.viewer(), draft.whenLive(draft.visibility()), write.marked().added()));
    quotas.save(quota, draft.id());
    return write;
  }

  @Override
  public PostEdit prepareEdit(UUID me, boolean moderator, UUID postId, PostChange change) {
    var viewer = access.viewer(new UserId(me), moderator);
    var post = authored(viewer, postId);
    if (change.version() == null) {
      throw new InvalidFieldException("version");
    }
    shares.refuseFiles(post.sharedPostId(), change.attachmentIds());
    var marked =
        tags.prepare(
            viewer,
            posts.mentionsOf(post.id()),
            change.text(),
            change.mentions(),
            commenters.among(viewer, post, viewer.circle(), change.mentions()));
    var wanted = files.prepare(viewer.user(), change.attachmentIds());
    return new PostEdit(
        viewer,
        postId,
        marked.body(
            PostText.bodyOf(
                marked.counted(), post.sharedPostId() != null || !wanted.ids().isEmpty())),
        PostVisibility.of(change.visibility()),
        marked,
        wanted);
  }

  @Override
  public PostWrite edit(PostEdit edit, long seenVersion) {
    // Hai thiết bị cùng sửa (lost update): khoá dòng rồi mới so version client đã đọc.
    // Khoá người (video mới) trước, dòng bài sau, các dòng file cuối cùng.
    var videos = files.lockVideo(edit.viewer().user(), edit.files());
    var post = posts.lock(new PostId(edit.postId())).orElseThrow(PostUnavailableException::new);
    // Đang chờ thì chưa nhận bản sửa khác (N30); xét dưới khoá dòng bài nên hai bản không cùng chờ.
    publishing.requireNoneWaiting(post.id());
    post.requireVersion(seenVersion);
    boolean narrowed = edit.visibility().narrowerThan(post.visibility());
    if (needsIndex(post, edit)) {
      stage(post, edit, videos, narrowed);
    } else {
      applyNow(post, edit, videos, seenVersion, narrowed);
    }
    return new PostWrite(edit.viewer(), post, false, edit.marked(), edit.files());
  }

  /** Chữ, người được nhắc đổi hay mức xem rộng ra thì người khác chỉ thấy khi đã vào chỉ mục. */
  private boolean needsIndex(Post post, PostEdit edit) {
    return !edit.text().equals(post.text())
        || post.visibility().narrowerThan(edit.visibility())
        || !Set.copyOf(posts.mentionsOf(post.id()))
            .equals(Set.copyOf(edit.marked().mentions()));
  }

  /** Lưu thành Draft; bài đang hiện giữ nguyên, trừ mức xem hẹp lại ngay (N31). */
  private void stage(
      Post post, PostEdit edit, VideoQuota videos, boolean narrowed) {
    files.stage(post, edit.files(), videos);
    if (narrowed) {
      post.narrow(edit.visibility());
    }
    post.reindex();
    posts.save(post);
    var draft =
        new Draft(
            edit.text(),
            edit.visibility(),
            edit.files().ids().stream().map(AttachmentId::new).toList(),
            edit.marked().mentions());
    publishing.start(
        post,
        draft,
        tags.toNotify(edit.viewer(), post.whenLive(edit.visibility()), edit.marked().added()));
    if (narrowed) {
      publishing.changed(post);
    }
  }

  /** Chỉ file đổi hoặc mức xem hẹp lại: không chờ chỉ mục. */
  private void applyNow(
      Post post,
      PostEdit edit,
      VideoQuota videos,
      long seenVersion,
      boolean narrowed) {
    boolean broken = post.broken();
    // Không đổi file thì không đụng tới, để file của Draft hỏng còn nguyên.
    var saved =
        files.unchanged(post.id(), edit.files().ids())
            ? null
            : files.save(post, edit.files(), videos);
    post.edit(seenVersion, edit.text(), edit.visibility(), saved != null, clock.instant());
    if (saved != null) {
      post.refreshBroken(saved.statuses());
    }
    boolean changed = narrowed || broken != post.broken();
    if (changed) {
      post.reindex();
    }
    posts.save(post);
    if (saved != null) {
      // Sửa file thành công thì Draft hỏng mất, để Thử lại không đưa về nội dung cũ.
      publishing.forget(post.id());
    } else if (narrowed) {
      publishing.narrowed(post, edit.viewer().circle());
    }
    if (changed) {
      publishing.changed(post);
    }
  }

  @Override
  public void authorizeDelete(UUID me, boolean moderator, UUID postId) {
    // Bài chưa đăng xong vẫn xoá được.
    var viewer = access.viewer(new UserId(me), moderator);
    access.requireEvenUnpublished(viewer, postId).requireAuthor(viewer.user());
  }

  @Override
  public void delete(UUID postId) {
    // Hai lần xoá cùng lúc, hay xoá lúc đang sửa: ai tới sau không còn thấy dòng và nhận 404.
    removal.remove(posts.lock(new PostId(postId)).orElseThrow(PostUnavailableException::new));
  }

  @Override
  public PostView view(PostWrite write) {
    return views.of(write.viewer(), List.of(write.post())).stream()
        .findFirst()
        .orElseThrow(PostUnavailableException::new);
  }

  @Override
  public void removeOldSends() {
    quotas.removeOld(clock.instant().minus(PostQuota.WINDOW));
  }

  /** 404 trước 403: không tương tác được với bài thì như bài không tồn tại. */
  private Post authored(Viewer viewer, UUID postId) {
    var post = access.requireFull(viewer, postId);
    post.requireAuthor(viewer.user());
    return post;
  }

  private static PostWrite stored(Viewer viewer, Post post) {
    return new PostWrite(viewer, post, true, null, new FileChange(List.of(), false));
  }
}
