package vt.voyager.community_service.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import vt.voyager.community_service.domain.value.ReactionKind;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.exception.CommentVersionConflictException;
import vt.voyager.community_service.domain.exception.NotCommentAuthorException;
import vt.voyager.community_service.domain.value.CommentId;
import vt.voyager.community_service.domain.value.PostId;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.UserId;

class CommentTest {
  private static final Instant AT = Instant.parse("2026-12-26T08:00:00Z");
  private final PostId post = new PostId(UUID.randomUUID());
  private final UserId writer = new UserId(UUID.randomUUID());

  private static CommentId id() {
    return new CommentId(UUID.randomUUID());
  }

  private Comment root(String text) {
    return Comment.root(id(), post, writer, UUID.randomUUID(), text, AT);
  }

  @Test
  void twoCommentsWithTheSameContentAreTwoAndTheIdDecides() {
    var one = root("chào");
    var other = root("chào");

    assertThat(one).isNotEqualTo(other);
    var same =
        Comment.reconstitute(
            one.id(), post, null, writer, one.clientCommentId(), "khác", 5, AT, AT, 3,
            ReactionCounts.NONE, 7);
    assertThat(same).isEqualTo(one).hasSameHashCodeAs(one);
    assertThat(same.version()).isEqualTo(5);
    assertThat(same.editedAt()).isEqualTo(AT);
    assertThat(same.replyCount()).isEqualTo(3);
    assertThat(same.revision()).isEqualTo(7);
  }

  @Test
  void aNewRootHasNoBranchAndNothingCounted() {
    var client = UUID.randomUUID();
    var id = id();

    var comment = Comment.root(id, post, writer, client, "gốc", AT);

    assertThat(comment.id()).isEqualTo(id);
    assertThat(comment.postId()).isEqualTo(post);
    assertThat(comment.rootId()).isNull();
    assertThat(comment.authorId()).isEqualTo(writer);
    assertThat(comment.clientCommentId()).isEqualTo(client);
    assertThat(comment.text()).isEqualTo("gốc");
    assertThat(comment.createdAt()).isEqualTo(AT);
    assertThat(comment.version()).isEqualTo(1);
    assertThat(comment.editedAt()).isNull();
    assertThat(comment.replyCount()).isZero();
    assertThat(comment.reactions()).isEqualTo(ReactionCounts.NONE);
    assertThat(comment.revision()).isZero();
  }

  @Test
  void onlyTheWriterPassesTheAuthorCheck() {
    var comment = root("chào");

    comment.requireAuthor(new UserId(writer.value()));
    assertThatThrownBy(() -> comment.requireAuthor(new UserId(UUID.randomUUID())))
        .isInstanceOf(NotCommentAuthorException.class);
  }

  @Test
  void aReplyToAReplyStaysInTheBranchOfTheRoot() {
    var root = root("gốc");

    var reply = Comment.reply(id(), root, writer, UUID.randomUUID(), "một", AT);
    var deeper = Comment.reply(id(), reply, writer, UUID.randomUUID(), "hai", AT);

    assertThat(reply.rootId()).isEqualTo(root.id());
    assertThat(deeper.rootId()).isEqualTo(root.id());
    assertThat(deeper.postId()).isEqualTo(post);
  }

  @Test
  void savingTheSeenVersionChangesTheTextAndMarksIt() {
    var comment = root("cũ");
    var later = AT.plusSeconds(60);

    comment.edit(1, "mới", false, later);

    assertThat(comment.text()).isEqualTo("mới");
    assertThat(comment.version()).isEqualTo(2);
    assertThat(comment.editedAt()).isEqualTo(later);
  }

  @Test
  void savingTheSameTextRaisesTheVersionWithoutTheMark() {
    var comment = root("cũ");

    comment.edit(1, "cũ", false, AT.plusSeconds(60));

    assertThat(comment.version()).isEqualTo(2);
    assertThat(comment.editedAt()).isNull();
  }

  @Test
  void anOldVersionIsRefusedAndNothingChanges() {
    var comment = root("cũ");

    assertThatThrownBy(() -> comment.edit(2, "mới", false, AT))
        .isInstanceOf(CommentVersionConflictException.class);
    assertThat(comment.text()).isEqualTo("cũ");
    assertThat(comment.version()).isEqualTo(1);
  }

  @Test
  void onlyARootCountsRepliesAndNeverBelowZero() {
    var root = root("gốc");
    var reply = Comment.reply(id(), root, writer, UUID.randomUUID(), "một", AT);

    root.countReplies(2);
    root.countReplies(-1);

    assertThat(root.replyCount()).isEqualTo(1);
    assertThatThrownBy(() -> root.countReplies(-2)).isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> reply.countReplies(1)).isInstanceOf(IllegalStateException.class);
    assertThat(root.replyCount()).isEqualTo(1);
  }

  @Test
  void aReactionMovesTheCountersOfTheCommentAndRaisesItsRevision() {
    var comment =
        Comment.root(
            new CommentId(UUID.randomUUID()),
            new PostId(UUID.randomUUID()),
            new UserId(UUID.randomUUID()),
            UUID.randomUUID(),
            "chữ",
            Instant.EPOCH);

    assertThat(comment.countReaction(null, ReactionKind.LIKE)).isEqualTo(1);
    assertThat(comment.countReaction(ReactionKind.LIKE, ReactionKind.SAD)).isEqualTo(2);
    assertThat(comment.countReaction(ReactionKind.SAD, ReactionKind.SAD)).isEqualTo(2);
    assertThat(comment.reactions().of(ReactionKind.SAD)).isEqualTo(1);
    assertThat(comment.reactions().total()).isEqualTo(1);
    assertThat(comment.version()).isEqualTo(1);
    assertThatThrownBy(() -> comment.countReaction(ReactionKind.WOW, null))
        .isInstanceOf(IllegalStateException.class);
  }
}
