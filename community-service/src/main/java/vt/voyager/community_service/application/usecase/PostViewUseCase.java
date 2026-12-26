package vt.voyager.community_service.application.usecase;

import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.AttachmentView;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.port.UserDirectoryPort;
import vt.voyager.community_service.domain.repository.PublishingRepository;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.application.port.outbound.ReactionQueryPort;
import vt.voyager.community_service.domain.value.Access;
import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.value.Viewer;
import java.util.HashMap;
import vt.voyager.community_service.domain.value.AttachmentStatus;

/**
 * Ghép bài thành thứ người xem thấy, mỗi loại dữ liệu một truy vấn cho cả trang. Chỉ đưa vào những
 * bài đã qua cửa quyền xem hoặc điều kiện của danh sách. Gọi ngoài giao dịch.
 */
@RequiredArgsConstructor
public class PostViewUseCase {
  private final UserDirectoryPort directory;
  private final PostQueryPort queries;
  private final MentionUseCase mentionRules;
  private final ReactionQueryPort reactionStore;
  private final PublishingRepository publishings;

  /** Giữ thứ tự; bỏ bài của người đăng đang bị khoá. */
  public List<PostView> of(Viewer viewer, List<Post> posts) {
    var people =
        directory.require(posts.stream().map(Post::authorId).collect(Collectors.toSet()));
    var shown =
        posts.stream()
            .filter(
                it -> it.authorId().equals(viewer.user()) || people.containsKey(it.authorId()))
            .toList();
    var files = files(viewer, shown);
    var reactions = myReactions(viewer, shown);
    var mentions = mentions(viewer, shown);
    var originals = originals(viewer, shown);
    var progress = progress(viewer, shown);
    var views = new ArrayList<PostView>();
    for (var post : shown) {
      var author = people.getOrDefault(post.authorId(), Person.unknown(post.authorId()));
      views.add(
          new PostView(
              post,
              author,
              viewer.access(post, true, true) == Access.READ_ONLY,
              reactions.get(post.id().value()),
              files.getOrDefault(post.id().value(), List.of()),
              mentions.getOrDefault(post.id().value(), List.of()),
              originals.get(post.id().value()),
              progress.get(post.id().value())));
    }
    return views;
  }

  /** File hỏng chỉ người đăng thấy. */
  private Map<UUID, List<AttachmentView>> files(Viewer viewer, List<Post> posts) {
    if (posts.isEmpty()) {
      return Map.of();
    }
    var found = new HashMap<>(queries.files(posts.stream().map(it -> it.id().value()).toList()));
    for (var post : posts) {
      if (!post.authorId().equals(viewer.user())) {
        found.computeIfPresent(
            post.id().value(),
            (id, list) ->
                list.stream().filter(it -> it.status() != AttachmentStatus.FAILED).toList());
      }
    }
    return found;
  }

  /** Lượt đang chờ hoặc đã hỏng, chỉ cho bài của chính người xem. */
  private Map<UUID, PostView.Progress> progress(Viewer viewer, List<Post> posts) {
    var mine =
        posts.stream()
            .filter(it -> it.authorId().equals(viewer.user()))
            .map(Post::id)
            .toList();
    if (mine.isEmpty()) {
      return Map.of();
    }
    var found = publishings.find(mine);
    var drafts = found.stream().filter(it -> it.draft() != null).toList();
    var ids =
        drafts.stream()
            .flatMap(it -> it.draft().attachmentIds().stream())
            .map(AttachmentId::value)
            .toList();
    Map<UUID, AttachmentView> draftFiles = ids.isEmpty() ? Map.of() : queries.filesById(ids);
    var draftMentions =
        drafts.isEmpty()
            ? Map.<UUID, List<PostView.Mention>>of()
            : mentionRules.views(
                viewer,
                drafts.stream()
                    .collect(
                        Collectors.toMap(it -> it.id().value(), it -> it.draft().mentions())));
    return found.stream()
        .collect(
            Collectors.toMap(
                it -> it.id().value(),
                it ->
                    new PostView.Progress(
                        it.kind(),
                        it.state(),
                        it.draft() == null
                            ? null
                            : new PostView.DraftView(
                                it.draft().text(),
                                it.draft().visibility(),
                                it.draft().attachmentIds().stream()
                                    .map(id -> draftFiles.get(id.value()))
                                    .filter(Objects::nonNull)
                                    .toList(),
                                draftMentions.getOrDefault(it.id().value(), List.of())))));
  }

  // Các phần dưới đây hỏi một lần cho cả trang; khoá của Map là mã bài.

  private Map<UUID, ReactionKind> myReactions(Viewer viewer, List<Post> posts) {
    return reactionStore.kindsOf(
        viewer.user(), posts.stream().map(it -> it.id().value()).toList());
  }

  private Map<UUID, List<PostView.Mention>> mentions(Viewer viewer, List<Post> posts) {
    return mentionRules.views(
        viewer, queries.mentions(posts.stream().map(it -> it.id().value()).toList()));
  }

  /**
   * Bài gốc của cả trang trong một truy vấn, theo đúng luật của danh sách; rồi ghép như mọi bài (bài
   * gốc không bao giờ là bài chia sẻ nên không đệ quy tiếp).
   */
  private Map<UUID, PostView.SharedPost> originals(Viewer viewer, List<Post> posts) {
    var ids =
        posts.stream().map(Post::sharedPostId).filter(Objects::nonNull).collect(Collectors.toSet());
    if (ids.isEmpty()) {
      return Map.of();
    }
    var found =
        of(viewer, queries.findVisible(viewer, ids)).stream()
            .collect(Collectors.toMap(it -> it.post().id().value(), Function.identity()));
    return posts.stream()
        .filter(it -> it.sharedPostId() != null)
        .collect(
            Collectors.toMap(
                it -> it.id().value(),
                it -> {
                  var original = found.get(it.sharedPostId());
                  return new PostView.SharedPost(original != null, original);
                }));
  }
}
