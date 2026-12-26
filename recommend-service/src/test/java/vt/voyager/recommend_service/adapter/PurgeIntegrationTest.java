package vt.voyager.recommend_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** TC-013: chữ đã thu hồi không còn trong file của Elasticsearch sau lượt dọn. */
class PurgeIntegrationTest extends SearchTestSupport {
  // Chuỗi dài, không lặp: nằm nguyên văn trong file khi còn được giữ.
  private static final String SECRET = "qzxjvkw9137fhbmplt4286";

  private int filesContaining(String text) throws IOException, InterruptedException {
    var found =
        ELASTICSEARCH.execInContainer(
            "sh", "-c", "grep -rl " + text + " /usr/share/elasticsearch/data | wc -l");
    return Integer.parseInt(found.getStdout().strip());
  }

  private long deletedInFiles() throws IOException {
    return elasticsearch
        .indices()
        .stats(s -> s.index("messages-v1"))
        .indices()
        .get("messages-v1")
        .primaries()
        .docs()
        .deleted();
  }

  @Test
  void theRecalledStringIsGoneFromTheFilesAfterThePurge() throws Exception {
    var chat = UUID.randomUUID();
    var secret = MESSAGING.send(chat, 1, "mật khẩu " + SECRET);
    for (int i = 2; i <= 50; i++) {
      MESSAGING.send(chat, i, "tin thường " + i);
    }
    sync.reconcile();
    elasticsearch.indices().flush(f -> f.index("messages-v1"));
    assertThat(filesContaining(SECRET)).as("trước khi thu hồi").isPositive();

    MESSAGING.recall(secret);
    sync.reconcile();
    elasticsearch.indices().refresh(r -> r.index("messages-v1"));

    sync.purgeDeleted();

    assertThat(deletedInFiles()).isZero();
    assertThat(filesContaining(SECRET)).as("sau lượt dọn").isZero();
    assertThat(indexed()).hasSize(49);
  }
}
