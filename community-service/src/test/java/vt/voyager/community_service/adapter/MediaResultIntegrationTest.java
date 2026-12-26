package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.beans.factory.annotation.Autowired;

/** TC-024: kết quả xử lý file và job hằng giờ. FR-018, EC-007. */
class MediaResultIntegrationTest extends PostFileTestSupport {
  @Autowired DataSource dataSource;

  @Test
  void aPictureNobodyCanUseIsAskedToBeDeleted() {
    var a = author();
    var ids = pictures(a, 1);
    var post = published(a, "một", ids);
    var unknown = UUID.randomUUID();
    var afterFailure = UUID.randomUUID();
    var one = UUID.randomUUID();
    var two = UUID.randomUUID();
    var three = UUID.randomUUID();
    var four = UUID.randomUUID();

    ready(one, UUID.randomUUID().toString(), unknown);
    failed(two, UUID.randomUUID().toString(), "INVALID_FILE");
    failed(three, ids.getFirst(), "TOO_MANY_PIXELS");
    // Consumer chạy nhiều luồng: chờ kết quả lỗi ghi xong thì kết quả sau mới chắc là tới sau.
    awaitHandled(three);
    ready(four, ids.getFirst(), afterFailure);
    awaitHandled(one, two, three, four);
    awaitOutbox();

    assertThat(deletions(unknown)).isEqualTo(1);
    assertThat(deletions(afterFailure)).isEqualTo(1);
    assertThat(media("media.delete.requested")).hasSize(2);
    assertThat(fileRow(ids.getFirst()).get("error_code")).isEqualTo("TOO_MANY_PIXELS");
    await(() -> signals(post).size() == 2);
    // Một tín hiệu lúc bài hiện ra (N28), một cho kết quả file.
    assertThat(signals(post)).hasSize(2);

    // Event lặp của kết quả lạ cũng không xin xoá lần hai.
    ready(one, UUID.randomUUID().toString(), unknown);
    var marker = UUID.randomUUID();
    failed(marker, UUID.randomUUID().toString(), "INVALID_FILE");
    awaitHandled(marker);
    awaitOutbox();
    assertThat(deletions(unknown)).isEqualTo(1);
  }

  @Test
  void theJobWorksThroughMoreThanOneBatch() {
    var a = author();
    jdbc.update(
        "insert into post_attachments (id, owner_id, kind, status, object_key, created_at)"
            + " select gen_random_uuid(), ?, 'IMAGE', 'UPLOADING', 'post/x',"
            + " now() - interval '25 hours' from generate_series(1, 1100)",
        a.id());

    cleanUp();

    assertThat(
            jdbc.queryForObject(
                "select count(*) from post_attachments where owner_id = ?", Long.class, a.id()))
        .isZero();
  }

  @Test
  void aResultThatCannotBeWrittenIsTriedAgain() throws Exception {
    var a = author();
    var id = onePicture(a);
    published(a, "một", List.of(id));
    var event = UUID.randomUUID();
    try (Connection holder = dataSource.getConnection()) {
      holder.setAutoCommit(false);
      try (var lock =
          holder.prepareStatement(
              "select 1 from post_attachments where id = ?::uuid for update")) {
        lock.setString(1, id);
        lock.executeQuery();
      }
      ready(event, id, UUID.randomUUID());
      // Quá lock_timeout 2 giây: lần đầu lỗi, message đi qua hàng chờ.
      pause(3000);
      holder.commit();
    }
    awaitHandled(event);
    assertThat(fileRow(id).get("status")).isEqualTo("READY");
  }

  @Test
  void aBrokenEventGoesToTheDeadLetterQueue() {
    long before = ready("community.media-result.q.dlq");
    for (var body :
        List.of(
            "không phải json",
            "{\"eventId\":\"x\"}",
            ("{\"eventId\":\"%s\",\"type\":\"media.attachment.failed\",\"payload\":"
                    + "{\"attachmentId\":\"%s\",\"code\":\"LA_LUNG\"}}")
                .formatted(UUID.randomUUID(), UUID.randomUUID()))) {
      rabbit.send(
          "voyager.media",
          "media.attachment.failed",
          MessageBuilder.withBody(body.getBytes()).build());
    }
    await(() -> ready("community.media-result.q.dlq") == before + 3);
  }
}
