package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vt.voyager.community_service.domain.value.PostVisibility.FRIENDS;
import static vt.voyager.community_service.domain.value.PostVisibility.PUBLIC;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.exception.VersionConflictException;
import vt.voyager.community_service.domain.value.PostLimit;
import vt.voyager.community_service.domain.value.UserId;

/** TC-002, TC-006: đăng, sửa và giới hạn 50 bài. */
class PostTest {
  private static final Instant NOW = Instant.parse("2026-12-25T10:00:00.123456789Z");

  private static Post published() {
    return Post.published(
        UUID.randomUUID(), new UserId(UUID.randomUUID()), "chữ", PUBLIC, NOW);
  }

  @Test
  void aNewPostStartsAtVersionOneWithNothingCounted() {
    var post = published();

    assertThat(post.version()).isEqualTo(1);
    assertThat(post.createdAt()).isEqualTo(Instant.parse("2026-12-25T10:00:00.123456Z"));
    assertThat(post.editedAt()).isNull();
    assertThat(post.commentsOpen()).isTrue();
    assertThat(post.broken()).isFalse();
    assertThat(post.reactions().total() + post.commentCount() + post.shareCount()).isZero();
  }

  @Test
  void onlyAChangedTextMarksThePostAsEdited() {
    var post = published();
    var later = NOW.plusSeconds(60);

    var narrowed = post.edited(1, "chữ", FRIENDS, later);
    var rewritten = narrowed.edited(2, "chữ khác", FRIENDS, later);
    var widened = rewritten.edited(3, "chữ khác", PUBLIC, later.plusSeconds(60));

    assertThat(narrowed.version()).isEqualTo(2);
    assertThat(narrowed.visibility()).isEqualTo(FRIENDS);
    assertThat(narrowed.editedAt()).isNull();
    assertThat(rewritten.text()).isEqualTo("chữ khác");
    assertThat(rewritten.editedAt()).isEqualTo(Instant.parse("2026-12-25T10:01:00.123456Z"));
    assertThat(widened.editedAt()).isEqualTo(rewritten.editedAt());
    assertThat(widened.createdAt()).isEqualTo(post.createdAt());
    assertThatThrownBy(() -> widened.edited(3, "x", PUBLIC, later))
        .isInstanceOf(VersionConflictException.class);
  }

  @Test
  void fiftySendsInTheLast24HoursFillTheQuota() {
    var sends =
        IntStream.range(0, 49).mapToObj(i -> NOW.minus(Duration.ofHours(1))).toList();
    var oldest = NOW.minus(Duration.ofHours(24));

    assertThat(PostLimit.retryAt(sends, NOW)).isEmpty();
    // Đúng 24 giờ trước thì không còn tính.
    assertThat(PostLimit.retryAt(with(sends, oldest), NOW)).isEmpty();
    assertThat(PostLimit.retryAt(with(sends, oldest.plusMillis(1)), NOW))
        .contains(NOW.plusMillis(1));
    assertThat(PostLimit.retryAt(with(with(sends, oldest.plusMillis(1)), NOW), NOW))
        .contains(NOW.minus(Duration.ofHours(1)).plus(Duration.ofHours(24)));
  }

  private static List<Instant> with(List<Instant> sends, Instant one) {
    var all = new java.util.ArrayList<>(sends);
    all.add(one);
    return all;
  }
}
