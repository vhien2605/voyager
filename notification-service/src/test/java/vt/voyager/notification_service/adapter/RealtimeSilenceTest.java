package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Chỉ ai có chuông đổi thật mới nhận tin. */
class RealtimeSilenceTest extends RealtimeTestSupport {

  @Test
  void aBlockOrARepeatedEventSignalsNobodyWhoseBellDidNotChange() {
    var an = member("An");
    var binh = member("Bình");
    var request = requested(UUID.randomUUID(), an, binh, Instant.now());
    deliver(request);
    var blocker = open(binh);
    var blocked = open(an);

    // Event lặp không đẩy gì; chặn thì chỉ chuông của người chặn đổi.
    send(request);
    deliver(blocked(binh, an, Instant.now()));

    await(() -> !blocker.unreadCounts().isEmpty());
    assertThat(blocker.of("notification.removed")).hasSize(1);
    assertThat(blocker.of("notification.created")).isEmpty();
    assertThat(blocker.unreadCounts()).containsExactly(0);
    // Mốc: tin tới sau của An cho thấy trước đó An không nhận gì.
    deliver(followed(member("Chi"), an, Instant.now()));
    await(() -> !blocked.unreadCounts().isEmpty());
    assertThat(blocked.messages).hasSize(2);
    // Chặn người lạ cũng không được lộ qua tin trạng thái.
    assertThat(blocked.changes()).isEmpty();
  }
}
