package vt.voyager.notification_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import vt.voyager.notification_service.domain.port.PushPort;
import vt.voyager.notification_service.domain.value.PushMessage;
import vt.voyager.notification_service.domain.value.UserId;

/** TC-021 trên socket thật: một tab ngừng đọc không làm chậm tab khác rồi bị đóng 1013. */
class SlowClientIntegrationTest extends RealtimeTestSupport {
  @Autowired PushPort push;

  @Test
  void aTabThatStopsReadingIsClosedWhileAnotherKeepsReceiving() throws Exception {
    var an = member("An");
    var binh = member("Bình");
    var slow = openWithoutReading(an);
    var fast = open(binh);
    await(() -> !fast.snapshots().isEmpty());
    var big = new PushMessage("1", "notification.test", Instant.now(), "x".repeat(8192));
    var longest = Duration.ZERO;

    // Đủ nhiều để đầy bộ đệm TCP rồi tới hàng đợi 64 KB của server.
    for (int i = 0; i < 2000; i++) {
      long started = System.nanoTime();
      push.send(new UserId(an.id()), big);
      var took = Duration.ofNanos(System.nanoTime() - started);
      longest = took.compareTo(longest) > 0 ? took : longest;
      Thread.sleep(0, 500_000);
    }
    push.send(new UserId(binh.id()), new PushMessage("1", "notification.marker", Instant.now(), 1));

    await(() -> !fast.of("notification.marker").isEmpty());
    assertThat(longest).isLessThan(Duration.ofSeconds(1));
    slow.socket.request(1);
    assertThat(slow.closeCode(15)).isEqualTo(1013);
    assertThat(slow.messages).hasSizeLessThan(2000);
    assertThat(fast.closed).isNotDone();
  }
}
