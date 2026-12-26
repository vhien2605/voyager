package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Tín hiệu file của bài đã xong (TASK-003): chỉ đi qua, không lưu. */
class PostSignalIntegrationTest extends PostEventTestSupport {

  @Test
  void theAuthorHearsThatHisFilesChangedAndNothingIsStored() {
    var an = member("An");
    var tab = open(an);
    var stranger = open(member("Chi"));
    var post = UUID.randomUUID();
    var comment = UUID.randomUUID();

    publish(signal(post, null, an));
    publish(signal(post, comment, an));

    await(() -> tab.of("post.changed").size() == 2);
    var data = tab.of("post.changed").stream().map(it -> it.get("data")).toList();
    assertThat(data)
        .containsExactlyInAnyOrder(
            json.readTree("{\"postId\":%s,\"commentId\":null}".formatted(q(post))),
            json.readTree("{\"postId\":%s,\"commentId\":%s}".formatted(q(post), q(comment))));
    assertThat(stranger.messages).isEmpty();
    assertThat(processed()).isZero();
    assertThat(jdbc.queryForObject("select count(*) from notifications", Integer.class)).isZero();
  }

  private static Event signal(UUID post, UUID comment, Member to) {
    return post(
        "signal.post.changed",
        Instant.now(),
        "\"postId\":%s,\"commentId\":%s,\"recipientIds\":[%s]".formatted(q(post), q(comment), q(to.id())));
  }
}
