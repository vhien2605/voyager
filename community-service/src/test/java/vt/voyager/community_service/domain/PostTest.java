package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vt.voyager.community_service.domain.value.PostVisibility.FRIENDS;
import static vt.voyager.community_service.domain.value.PostVisibility.PUBLIC;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.NotPostAuthorException;
import vt.voyager.community_service.domain.exception.VersionConflictException;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;

/** TC-002, TC-006: đăng và sửa bài. */
class PostTest {
  private static final Instant NOW = Instant.parse("2026-12-25T10:00:00.123456789Z");

  private final UserId author = new UserId(UUID.randomUUID());

  private Post published() {
    return Post.published(UUID.randomUUID(), author, "chữ", PUBLIC, NOW);
  }

  @Test
  void aNewPostStartsAtVersionOneWithNothingCounted() {
    var post = published();

    assertThat(post.version()).isEqualTo(1);
    assertThat(post.revision()).isZero();
    assertThat(post.createdAt()).isEqualTo(Instant.parse("2026-12-25T10:00:00.123456Z"));
    assertThat(post.editedAt()).isNull();
    assertThat(post.commentsOpen()).isTrue();
    assertThat(post.broken()).isFalse();
    assertThat(post.reactions().total() + post.commentCount() + post.shareCount()).isZero();
  }

  @Test
  void twoPostsWithTheSameContentAreTwoAndTheIdentityKeepsThroughChanges() {
    var post = published();
    var client = post.clientPostId();
    var twin = Post.published(client, author, "chữ", PUBLIC, NOW);
    var stored =
        Post.reconstitute(
            post.id(),
            author,
            client,
            "khác",
            FRIENDS,
            null,
            false,
            false,
            7,
            NOW,
            NOW,
            ReactionCounts.NONE,
            3,
            2,
            9);

    assertThat(post).isNotEqualTo(twin);
    assertThat(stored).isEqualTo(post).hasSameHashCodeAs(post);
    assertThat(stored.id()).isInstanceOf(PostId.class);
    assertThat(stored.version()).isEqualTo(7);
    assertThat(stored.revision()).isEqualTo(9);
    assertThat(stored.commentCount()).isEqualTo(3);
    assertThat(stored.shareCount()).isEqualTo(2);
    assertThat(stored.commentsOpen()).isFalse();
  }

  @Test
  void onlyTheAuthorPasses() {
    var post = published();

    post.requireAuthor(author);
    assertThatThrownBy(() -> post.requireAuthor(new UserId(UUID.randomUUID())))
        .isInstanceOf(NotPostAuthorException.class);
  }

  @Test
  void onlyAChangedTextMarksThePostAsEdited() {
    var post = published();
    var created = post.createdAt();
    var later = NOW.plusSeconds(60);

    post.edit(1, "chữ", FRIENDS, false, later);
    assertThat(post.version()).isEqualTo(2);
    assertThat(post.visibility()).isEqualTo(FRIENDS);
    assertThat(post.editedAt()).isNull();

    post.edit(2, "chữ khác", FRIENDS, false, later);
    var editedAt = Instant.parse("2026-12-25T10:01:00.123456Z");
    assertThat(post.text()).isEqualTo("chữ khác");
    assertThat(post.editedAt()).isEqualTo(editedAt);

    post.edit(3, "chữ khác", PUBLIC, false, later.plusSeconds(60));
    assertThat(post.editedAt()).isEqualTo(editedAt);
    assertThat(post.createdAt()).isEqualTo(created);

    assertThatThrownBy(() -> post.edit(3, "x", PUBLIC, false, later))
        .isInstanceOf(VersionConflictException.class);
    assertThat(post.text()).isEqualTo("chữ khác");
    assertThat(post.version()).isEqualTo(4);
  }

  @Test
  void aChangedSetOrOrderOfFilesMarksThePostAsEditedLikeAChangedText() {
    var post = published();

    post.edit(1, "chữ", PUBLIC, true, NOW.plusSeconds(60));

    assertThat(post.editedAt()).isEqualTo(Instant.parse("2026-12-25T10:01:00.123456Z"));
    assertThat(post.version()).isEqualTo(2);
  }

  @Test
  void aPostIsBrokenOnlyWithoutTextAndWithEveryFileFailed() {
    var post = published();

    post.refreshBroken(List.of(AttachmentStatus.FAILED));
    assertThat(post.broken()).as("còn chữ").isFalse();

    post.edit(1, "", PUBLIC, false, NOW);
    post.refreshBroken(List.of(AttachmentStatus.FAILED, AttachmentStatus.PROCESSING));
    assertThat(post.broken()).as("còn file đang xử lý").isFalse();
    post.refreshBroken(List.of(AttachmentStatus.FAILED, AttachmentStatus.READY));
    assertThat(post.broken()).as("còn file xem được").isFalse();
    post.refreshBroken(List.of(AttachmentStatus.FAILED, AttachmentStatus.FAILED));
    assertThat(post.broken()).isTrue();
    post.refreshBroken(List.of());
    assertThat(post.broken()).as("không có file").isFalse();

    post.refreshBroken(List.of(AttachmentStatus.FAILED));
    post.edit(2, "thêm chữ", PUBLIC, false, NOW);
    post.refreshBroken(List.of(AttachmentStatus.FAILED));
    assertThat(post.broken()).isFalse();
    assertThat(post.version()).as("đổi trạng thái hỏng không phải bản sửa").isEqualTo(3);
  }
}
