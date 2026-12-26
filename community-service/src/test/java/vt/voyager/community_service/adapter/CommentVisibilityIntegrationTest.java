package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.application.port.outbound.CommentQueryPort;
import vt.voyager.community_service.domain.value.Circle;
import vt.voyager.community_service.domain.value.CommentVisibility;
import vt.voyager.community_service.domain.value.PostVisibility;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Như TC-003: mọi tổ hợp chặn, so luật ở domain với điều kiện SQL trên PostgreSQL thật. */
class CommentVisibilityIntegrationTest extends CommentTestSupport {

  @Autowired CommentQueryPort comments;

  private record Row(UUID id, UserId writer, UserId rootWriter) {}

  private UUID insert(UUID post, UUID root, UserId writer) {
    var id = UUID.randomUUID();
    jdbc.update(
        "insert into post_comments (id, post_id, root_id, author_id, client_comment_id, body,"
            + " created_at) values (?, ?, ?, ?, gen_random_uuid(), 'x', now())",
        id,
        post,
        root,
        writer.value());
    return id;
  }

  @Test
  void theSqlConditionAndTheDomainRuleAgree() {
    var writers = new ArrayList<UserId>();
    for (int i = 0; i < 4; i++) {
      writers.add(new UserId(UUID.randomUUID()));
    }
    var postId = UUID.randomUUID();
    var rows = new ArrayList<Row>();
    for (var rootWriter : writers) {
      var root = insert(postId, null, rootWriter);
      rows.add(new Row(root, rootWriter, null));
      for (var writer : writers) {
        rows.add(new Row(insert(postId, root, writer), writer, rootWriter));
      }
    }
    var ids = rows.stream().map(Row::id).toList();

    // Mỗi người viết: chặn nhau với người xem, với chủ bài, cả hai, hay không.
    for (int mask = 0; mask < 1 << 6; mask++) {
      var mine = blockedSet(writers, mask & 7);
      var authors = blockedSet(writers, mask >> 3);
      for (var visibility : PostVisibility.values()) {
        for (boolean moderator : new boolean[] {false, true}) {
          for (boolean reading : new boolean[] {false, true}) {
            var viewer =
                new Viewer(
                    new UserId(UUID.randomUUID()),
                    new Circle(Set.of(), Set.of(), mine),
                    moderator);
            Post post = post(UUID.randomUUID(), visibility, false);
            var rule =
                CommentVisibility.of(
                    viewer, post, new Circle(Set.of(), Set.of(), authors), reading);
            var bypass = moderator && reading && visibility == PostVisibility.PUBLIC;
            // Đáp án viết riêng theo tài liệu, không dùng lại lớp đang thử.
            var expected =
                rows.stream()
                    .filter(it -> open(it.writer(), mine, authors, bypass))
                    .filter(
                        it ->
                            it.rootWriter() == null
                                || open(it.rootWriter(), mine, authors, bypass))
                    .map(Row::id)
                    .toList();

            var domain =
                rows.stream()
                    .filter(it -> rule.shows(it.writer(), it.rootWriter()))
                    .map(Row::id)
                    .toList();
            var sql = comments.findVisible(rule, ids).stream().map(it -> it.id().value()).toList();

            var where = mask + " " + visibility + " " + moderator + " " + reading;
            assertThat(domain).as(where).containsExactlyInAnyOrderElementsOf(expected);
            assertThat(sql).as(where).containsExactlyInAnyOrderElementsOf(expected);
          }
        }
      }
    }
  }

  private static boolean open(
      UserId writer, Set<UserId> mine, Set<UserId> authors, boolean bypass) {
    return !authors.contains(writer) && (bypass || !mine.contains(writer));
  }

  private static Set<UserId> blockedSet(List<UserId> writers, int bits) {
    var blocked = new java.util.HashSet<UserId>();
    for (int i = 0; i < 3; i++) {
      if ((bits & 1 << i) != 0) {
        blocked.add(writers.get(i));
      }
    }
    return blocked;
  }
}
