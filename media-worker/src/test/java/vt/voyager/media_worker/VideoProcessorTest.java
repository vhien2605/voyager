package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.rabbitmq.client.Channel;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.event.ContextClosedEvent;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.media_worker.adapter.configuration.RetryProperties;
import vt.voyager.media_worker.adapter.configuration.VideoProperties;
import vt.voyager.media_worker.adapter.inbound.facade.MediaFacade;
import vt.voyager.media_worker.adapter.inbound.messaging.MediaRequestListener;
import vt.voyager.media_worker.adapter.outbound.client.FfmpegVideoAdapter;
import vt.voyager.media_worker.domain.exception.ProcessingStoppedException;
import vt.voyager.media_worker.domain.exception.VideoTimeoutException;
import vt.voyager.media_worker.domain.value.VideoInfo;

/** Luật thời lượng, kiểm lúc khởi động, dọn thư mục làm việc, dừng giữa chừng; không container. */
class VideoProcessorTest {

  @TempDir Path folder;

  @ParameterizedTest
  @CsvSource({"180.999, false", "181.0, true", ", false"})
  void roundsTheDurationDownBeforeTheLimit(Double seconds, boolean tooLong) {
    assertThat(info(seconds).tooLong()).isEqualTo(tooLong);
  }

  @ParameterizedTest
  @CsvSource({
    "4.0, 2.07, false, true",
    "4.0, 3.0, false, false",
    "100.0, 98.5, false, false",
    "100.0, 97.9, false, true",
    "180.9, 181.6, true, false",
    "180.9, 181.5, false, false",
    ", 181.0, true, false",
    ", 180.9, false, false"
  })
  void judgesTheResultAgainstWhatTheSourceAnnounced(
      Double source, double result, boolean tooLong, boolean cutOff) {
    assertThat(info(source).resultTooLong(info(result))).isEqualTo(tooLong);
    assertThat(info(source).cutOff(info(result))).isEqualTo(cutOff);
  }

  private static VideoInfo info(Double seconds) {
    return new VideoInfo(0, seconds, false, 640, 360);
  }

  @Test
  void refusesToStartWithoutFfmpeg() {
    startsWith("/khong/co/ffmpeg")
        .run(
            context ->
                assertThat(context)
                    .hasFailed()
                    .getFailure()
                    .hasStackTraceContaining("cần cài FFmpeg"));
  }

  @Test
  void refusesToStartWithoutZscaleAndSaysSo() throws IOException {
    Path script =
        script("if [ \"$2\" = -filters ]; then echo ' .. scale '; else exec ffmpeg \"$@\"; fi");

    startsWith(script.toString())
        .run(
            context ->
                assertThat(context)
                    .hasFailed()
                    .getFailure()
                    .hasStackTraceContaining("FFmpeg thiếu bộ lọc zscale"));
  }

  private ApplicationContextRunner startsWith(String ffmpeg) {
    return new ApplicationContextRunner()
        .withBean(
            VideoProperties.class,
            () ->
                new VideoProperties(
                    folder.resolve("work"), Duration.ofSeconds(5), ffmpeg, "ffprobe"))
        .withBean(JsonMapper.class, () -> JsonMapper.builder().build())
        .withBean(FfmpegVideoAdapter.class);
  }

  /**
   * Worker bị giết để lại thư mục; lần khởi động sau dọn. Thư mục làm việc có thể bị trỏ vào chỗ
   * đang dùng cho việc khác: chỉ xoá đúng thứ service tự tạo.
   */
  @Test
  void removesOnlyItsOwnLeftoversAtTheStart() throws IOException {
    Path work = Files.createDirectories(folder.resolve("work"));
    Path left = Files.createDirectory(work.resolve("voyager-video-cu"));
    Files.writeString(left.resolve("source"), "x");
    Path file = Files.writeString(work.resolve("cua-nguoi-khac.txt"), "giữ");
    Path sameName = Files.writeString(work.resolve("voyager-video-ghi-chu.txt"), "giữ");
    Path other = Files.createDirectory(work.resolve("thu-muc-khac"));
    Path inside = Files.writeString(other.resolve("voyager-video-trong"), "giữ");

    startsWith("ffmpeg")
        .run(
            context -> {
              assertThat(context).hasNotFailed();
              assertThat(left).doesNotExist();
              assertThat(file).exists();
              assertThat(sameName).exists();
              assertThat(inside).exists();
              Path made = context.getBean(FfmpegVideoAdapter.class).openWorkspace();
              assertThat(made.getFileName().toString()).startsWith("voyager-video-");
            });
  }

  /** Dừng bình thường: FFmpeg và con của nó đều chết, và báo là dừng chứ không phải lỗi file. */
  @Test
  void stopsTheRunningProcessWhenTheServiceStops() throws Exception {
    Path script =
        script("case \"$*\" in *-encoders*|*-filters*) exec ffmpeg \"$@\";; esac; sleep 601.731");
    startsWith(script.toString())
        .run(
            context -> {
              var videos = context.getBean(FfmpegVideoAdapter.class);
              Path work = videos.openWorkspace();
              var converting =
                  CompletableFuture.runAsync(
                      () ->
                          videos.poster(
                              work.resolve("a"), 0, work.resolve("b"), Duration.ofSeconds(60)));
              while (sleepers("sleep 601.731") == 0) {
                Thread.sleep(50);
              }

              context.publishEvent(new ContextClosedEvent(context.getSourceApplicationContext()));

              assertThatThrownBy(() -> converting.get(5, TimeUnit.SECONDS))
                  .hasCauseInstanceOf(ProcessingStoppedException.class);
              Thread.sleep(200);
              assertThat(sleepers("sleep 601.731")).isZero();
            });
  }

  /**
   * Tiến trình lờ tín hiệu dừng và có tiến trình con: hết giờ là cả hai chết. {@code timeout} của
   * máy (uutils) chỉ giết con trực tiếp, nên không được trông vào nó.
   */
  @Test
  void endsAProcessAndItsChildAtTheTimeLimit() throws Exception {
    Path script =
        script(
            "case \"$*\" in *-encoders*|*-filters*) exec ffmpeg \"$@\";; esac;"
                + " trap '' TERM; sleep 30.731");
    startsWith(script.toString())
        .run(
            context -> {
              var videos = context.getBean(FfmpegVideoAdapter.class);
              Path work = videos.openWorkspace();
              long start = System.nanoTime();

              assertThatThrownBy(
                      () ->
                          videos.poster(
                              work.resolve("a"), 0, work.resolve("b"), Duration.ofSeconds(2)))
                  .isInstanceOf(VideoTimeoutException.class);

              assertThat(Duration.ofNanos(System.nanoTime() - start))
                  .isLessThan(Duration.ofSeconds(5));
              Thread.sleep(200);
              assertThat(sleepers("sleep 30.731")).isZero();
            });
  }

  private static long sleepers(String command) {
    return ProcessHandle.allProcesses()
        .filter(p -> p.isAlive() && p.info().commandLine().orElse("").endsWith(command))
        .count();
  }

  /** Message của việc bị dừng không được ack, nack hay gửi sang hàng chờ. */
  @Test
  void leavesTheMessageOfStoppedWorkInTheQueue() throws IOException {
    var facade = mock(MediaFacade.class);
    var channel = mock(Channel.class);
    var rabbit = mock(RabbitTemplate.class);
    doThrow(new ProcessingStoppedException("dừng"))
        .when(facade)
        .processVideo(any(), any(), any(), any(), any());
    var listener =
        new MediaRequestListener(
            facade,
            JsonMapper.builder().build(),
            rabbit,
            new RetryProperties(Duration.ofSeconds(1), Duration.ofSeconds(5)),
            Clock.systemUTC());
    String body =
        "{\"eventId\":\"%s\",\"type\":\"media.attachment.video.requested\",\"payload\":"
            .formatted(UUID.randomUUID())
            + "{\"attachmentId\":\"%s\",\"ownerId\":\"%s\",\"objectKey\":\"a/b\"}}"
                .formatted(UUID.randomUUID(), UUID.randomUUID());

    listener.onVideoRequest(
        new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties()), channel);

    verify(channel, never()).basicAck(anyLong(), anyBoolean());
    verify(channel, never()).basicNack(anyLong(), anyBoolean(), anyBoolean());
    org.mockito.Mockito.verifyNoInteractions(rabbit);
  }

  private Path script(String body) throws IOException {
    Path script = folder.resolve("ffmpeg-" + UUID.randomUUID() + ".sh");
    Files.writeString(script, "#!/bin/sh\n" + body + "\n");
    Files.setPosixFilePermissions(script, PosixFilePermissions.fromString("rwx------"));
    return script;
  }
}
