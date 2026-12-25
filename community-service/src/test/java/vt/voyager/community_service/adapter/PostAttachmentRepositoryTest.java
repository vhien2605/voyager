package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.domain.aggregate.PostAttachment;
import vt.voyager.community_service.domain.repository.PostAttachmentRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentId;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.FilePlace;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ProcessedFile;
import vt.voyager.community_service.domain.value.UserId;

/** Ghi rồi đọc lại đúng từng trường trên PostgreSQL thật; khoá và xoá chọn đúng dòng. */
class PostAttachmentRepositoryTest extends ApiTestSupport {
  @Autowired PostAttachmentRepository files;
  @Autowired PostQueryPort query;
  @Autowired PostRepository posts;
  @Autowired TransactionTemplate transactions;

  private final UserId owner = new UserId(UUID.randomUUID());
  private final Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);

  private PostAttachment requested(AttachmentKind kind) {
    return PostAttachment.request(new AttachmentId(UUID.randomUUID()), owner, kind, now);
  }

  /** Ba file đã xin, hai ảnh và một video. */
  private List<PostAttachment> stored() {
    var list =
        List.of(
            requested(AttachmentKind.IMAGE),
            requested(AttachmentKind.VIDEO),
            requested(AttachmentKind.IMAGE));
    files.add(list);
    return list;
  }

  private static List<AttachmentId> ids(List<PostAttachment> list) {
    return list.stream().map(PostAttachment::id).toList();
  }

  private void attach(List<PostAttachment> list, FilePlace place) {
    for (int i = 0; i < list.size(); i++) {
      list.get(i).attach(place, owner, i + 1, now);
    }
    files.save(list);
  }

  @Test
  void everyFieldComesBackAsSaved() {
    var added = stored();

    var found = files.find(added.get(1).id()).orElseThrow();

    assertThat(found).usingRecursiveComparison().isEqualTo(added.get(1));
    assertThat(files.find(owner, ids(added))).hasSize(3);
    assertThat(files.find(new UserId(UUID.randomUUID()), ids(added))).isEmpty();

    var post = new PostId(UUID.randomUUID());
    var place = new FilePlace(post, null);
    transactions.executeWithoutResult(
        status -> {
          var locked = files.lock(owner, ids(added));
          assertThat(locked).hasSize(3);
          attach(added, place);
        });
    transactions.executeWithoutResult(
        status -> {
          var inPlace = files.lock(place);
          assertThat(inPlace).extracting(PostAttachment::id).containsExactlyElementsOf(ids(added));
          assertThat(inPlace.getFirst()).usingRecursiveComparison().isEqualTo(added.getFirst());
          added.get(0).ready(new ProcessedFile(UUID.randomUUID(), 4, 3, null));
          added.get(1).fail(AttachmentError.TOO_LONG);
          added.get(0).moveTo(3);
          added.get(2).moveTo(1);
          files.save(added);
        });

    for (var file : added) {
      transactions.executeWithoutResult(
          status ->
              assertThat(files.lock(file.id()).orElseThrow())
                  .usingRecursiveComparison()
                  .isEqualTo(file));
    }
    var views = query.files(List.of(post.value(), UUID.randomUUID()));
    assertThat(views).containsOnlyKeys(post.value());
    assertThat(views.get(post.value()))
        .extracting(it -> it.id())
        .containsExactly(
            added.get(2).id().value(), added.get(1).id().value(), added.get(0).id().value());
    var ready = views.get(post.value()).get(2);
    assertThat(ready.status()).isEqualTo(AttachmentStatus.READY);
    assertThat(ready.assetId()).isEqualTo(added.get(0).result().assetId());
    assertThat(ready.width()).isEqualTo(4);
  }

  @Test
  void removingGivesBackOnlyTheAssetsThatExist() {
    var post = new PostId(UUID.randomUUID());
    var ofPost = stored();
    var ofComment = stored();
    var comment = new FilePlace(post, new CommentId(UUID.randomUUID()));
    attach(ofPost, new FilePlace(post, null));
    attach(ofComment, comment);
    var first = UUID.randomUUID();
    var second = UUID.randomUUID();
    ofPost.get(0).ready(new ProcessedFile(first, 1, 1, null));
    ofComment.get(0).ready(new ProcessedFile(second, 1, 1, null));
    files.save(List.of(ofPost.get(0), ofComment.get(0)));

    // File của bình luận không lẫn vào file của bài.
    assertThat(query.files(List.of(post.value())).get(post.value())).hasSize(3);
    transactions.executeWithoutResult(
        status -> assertThat(files.lock(comment)).hasSize(3));
    assertThat(files.remove(List.of(ofPost.get(0).id(), ofPost.get(1).id())))
        .containsExactly(first);
    assertThat(files.removeAllOfPost(post)).containsExactly(second);
    assertThat(files.find(owner, ids(ofPost))).isEmpty();
    assertThat(files.find(owner, ids(ofComment))).isEmpty();
  }

  @Test
  void theJobLocksOnlyWhatIsTooOldAndSkipsAPostInUse() {
    var author = member();
    var idle = post(author);
    var busy = post(author);
    var old = stored();
    var held = stored();
    attach(old, new FilePlace(idle, null));
    attach(held, new FilePlace(busy, null));
    var abandoned = stored();
    var later = now.plus(Duration.ofMinutes(1));

    transactions.executeWithoutResult(
        status -> {
          posts.lock(busy.value());
          // Giao dịch khác, như job chạy lúc người đăng đang sửa bài.
          var other = new TransactionTemplate(transactions.getTransactionManager());
          other.setPropagationBehavior(
              org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
          other.executeWithoutResult(
              inner -> {
                assertThat(files.lockStuckPosts(now, 500)).doesNotContain(idle, busy);
                var locked = files.lockStuckPosts(later, 500);
                assertThat(locked).contains(idle).doesNotContain(busy);
                assertThat(files.lockStuck(List.of(idle), later))
                    .extracting(PostAttachment::id)
                    .containsExactlyInAnyOrderElementsOf(ids(old));
                assertThat(files.lockStuck(List.of(idle), now)).isEmpty();
              });
        });

    files.removeAbandoned(now, 500);
    assertThat(files.find(owner, ids(abandoned))).hasSize(3);
    files.removeAbandoned(later, 500);
    assertThat(files.find(owner, ids(abandoned))).isEmpty();
    assertThat(files.find(owner, ids(old))).hasSize(3);
  }

  private PostId post(Member author) {
    var post =
        PostTestSupport.post(
            author.id(), vt.voyager.community_service.domain.value.PostVisibility.PUBLIC, false);
    posts.add(post);
    return new PostId(post.id());
  }
}
