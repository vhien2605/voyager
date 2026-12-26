package vt.voyager.community_service.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import vt.voyager.community_service.adapter.outbound.client.BackgroundRankingExecutor;
import vt.voyager.community_service.domain.value.UserId;

/** TC-027: trần của việc nền (ADR-011). */
class BackgroundRankingExecutorTest {
  private final BackgroundRankingExecutor background = new BackgroundRankingExecutor();

  private static UserId someone() {
    return new UserId(UUID.randomUUID());
  }

  private static void hold(CountDownLatch latch) {
    try {
      latch.await();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }

  @Test
  void fourRunTwoThousandWaitAndTheRestIsDroppedSilently() {
    var gate = new CountDownLatch(1);
    var ran = new AtomicInteger();
    var running = new CountDownLatch(4);
    for (int i = 0; i < 4; i++) {
      background.run(
          someone(),
          () -> {
            running.countDown();
            hold(gate);
            ran.incrementAndGet();
          });
    }
    HttpTestSupport.await(() -> running.getCount() == 0);
    for (int i = 0; i < 2_000; i++) {
      background.run(someone(), ran::incrementAndGet);
    }
    var dropped = someone();
    assertThatCode(() -> background.run(dropped, ran::incrementAndGet)).doesNotThrowAnyException();

    gate.countDown();
    HttpTestSupport.await(() -> ran.get() == 2_004);
    HttpTestSupport.pause(100);
    assertThat(ran.get()).isEqualTo(2_004);
    // Người bị bỏ việc vẫn xếp được việc sau.
    background.run(dropped, ran::incrementAndGet);
    HttpTestSupport.await(() -> ran.get() == 2_005);
  }

  @Test
  void onePersonHasOneJobAndAFailingJobLogsOnlyTheKind() {
    var logger = (Logger) LoggerFactory.getLogger(BackgroundRankingExecutor.class);
    var level = logger.getLevel();
    var logged = new ListAppender<ILoggingEvent>();
    logged.start();
    logger.addAppender(logged);
    logger.setLevel(Level.DEBUG);
    try {
      var me = someone();
      var gate = new CountDownLatch(1);
      var ran = new AtomicInteger();
      Runnable failing =
          () -> {
            ran.incrementAndGet();
            hold(gate);
            throw new IllegalStateException("bí mật " + me.value());
          };
      background.run(me, failing);
      background.run(me, failing);
      gate.countDown();
      HttpTestSupport.await(() -> !logged.list.isEmpty());

      assertThat(ran.get()).isEqualTo(1);
      assertThat(logged.list)
          .singleElement()
          .satisfies(
              it -> {
                assertThat(it.getFormattedMessage())
                    .contains("IllegalStateException")
                    .doesNotContain("bí mật");
                assertThat(it.getThrowableProxy()).isNull();
              });
      HttpTestSupport.pause(100);
      background.run(me, ran::incrementAndGet);
      HttpTestSupport.await(() -> ran.get() == 2);
    } finally {
      logger.setLevel(level);
      logger.detachAppender(logged);
    }
  }

  @Test
  void shutdownDoesNotWaitForARunningJob() throws Exception {
    var started = new CountDownLatch(1);
    background.run(
        someone(),
        () -> {
          started.countDown();
          hold(new CountDownLatch(1));
        });
    started.await();
    var stop = BackgroundRankingExecutor.class.getDeclaredMethod("stop");
    stop.setAccessible(true);
    long from = System.nanoTime();

    stop.invoke(background);

    assertThat(HttpTestSupport.since(from)).isLessThan(Duration.ofSeconds(1));
  }
}
