package vt.voyager.media_worker.adapter.outbound.client;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.util.FileSystemUtils;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import vt.voyager.media_worker.adapter.configuration.VideoProperties;
import vt.voyager.media_worker.domain.exception.InvalidVideoException;
import vt.voyager.media_worker.domain.exception.ProcessingStoppedException;
import vt.voyager.media_worker.domain.exception.VideoTimeoutException;
import vt.voyager.media_worker.domain.port.VideoProcessorPort;
import vt.voyager.media_worker.domain.value.VideoInfo;

/**
 * Gọi tiến trình FFmpeg (Spring không có phần xử lý video). Output của nó có thể chứa tên file nên
 * không ghi log, chỉ giữ mã thoát.
 */
@Slf4j
@Component
public class FfmpegVideoAdapter implements VideoProcessorPort {
  /** Chỉ file trên máy và đúng các định dạng này: chặn playlist trỏ tới file khác. */
  private static final List<String> INPUT_LIMITS =
      List.of(
          "-protocol_whitelist", "file",
          "-format_whitelist", "mov,mp4,m4a,3gp,3g2,mj2,matroska,webm");

  private static final Set<String> HDR_TRANSFERS = Set.of("arib-std-b67", "smpte2084");

  // Cạnh ngắn tối đa 720, không phóng to; làm chẵn vì yuv420p không nhận cạnh lẻ.
  private static final String SCALE =
      "scale='if(gt(iw,ih),-2,trunc(min(720,iw)/2)*2)':'if(gt(iw,ih),trunc(min(720,ih)/2)*2,-2)'";

  private static final String TONE_MAP =
      "zscale=t=linear:npl=203,format=gbrpf32le,zscale=p=709,"
          + "tonemap=mobius:param=0.6:desat=0,zscale=t=709:m=709:r=limited";

  /**
   * Mã thoát không phải lỗi của file, đo với FFmpeg 8: 126, 127 không chạy được (cả khi prlimit
   * không đủ nạp thư viện); 228 đĩa đầy, 244 và 245 hết bộ nhớ hoặc luồng, 251 lỗi đọc ghi, 254
   * mất file, 243 không có quyền, 255 bị tín hiệu dừng; 129 tới 159 bị giết. File hỏng cho 183.
   */
  private static final Set<Integer> MACHINE_TROUBLE =
      Set.of(126, 127, 228, 243, 244, 245, 251, 254, 255);

  /** Đầu tên mọi thư mục service tự tạo trong thư mục làm việc. */
  private static final String WORKSPACE_PREFIX = "voyager-video-";

  private static final int OUTPUT_LIMIT = 64 * 1024;
  private static final Duration TOOL_CHECK = Duration.ofSeconds(30);

  private final VideoProperties video;
  private final JsonMapper json;
  private final Set<Process> running = ConcurrentHashMap.newKeySet();
  private volatile boolean stopping;

  public FfmpegVideoAdapter(VideoProperties video, JsonMapper json) {
    this.video = video;
    this.json = json;
  }

  /** Chạy trước khi listener nhận việc: thiếu công cụ thì dừng, và dọn thứ lần trước để lại. */
  @PostConstruct
  void start() throws IOException {
    requireTools();
    Files.createDirectories(video.workDir());
    // Thư mục làm việc do cấu hình: có thể đang chứa thứ của người khác, chỉ xoá đúng của mình.
    try (var entries = Files.list(video.workDir())) {
      for (Path leftover :
          entries
              .filter(entry -> entry.getFileName().toString().startsWith(WORKSPACE_PREFIX))
              .filter(entry -> Files.isDirectory(entry, LinkOption.NOFOLLOW_LINKS))
              .toList()) {
        FileSystemUtils.deleteRecursively(leftover);
      }
    }
  }

  private void requireTools() {
    String encoders = tool(video.ffmpeg(), "-hide_banner", "-encoders");
    String filters = tool(video.ffmpeg(), "-hide_banner", "-filters");
    tool(video.ffprobe(), "-version");
    var missing = new ArrayList<String>();
    if (!encoders.contains(" libx264 ")) {
      missing.add("bộ mã hoá libx264");
    }
    if (!encoders.contains(" aac ")) {
      missing.add("bộ mã hoá aac");
    }
    if (!filters.contains(" zscale ")) {
      missing.add("bộ lọc zscale");
    }
    if (!missing.isEmpty()) {
      throw new IllegalStateException("FFmpeg thiếu " + String.join(", ", missing));
    }
  }

  private String tool(String path, String... arguments) {
    var command = new ArrayList<String>();
    command.add(path);
    command.addAll(List.of(arguments));
    try {
      var process =
          new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
      String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      if (!process.waitFor(TOOL_CHECK.toSeconds(), TimeUnit.SECONDS) || process.exitValue() != 0) {
        process.destroyForcibly();
        throw new IllegalStateException("Không chạy được " + path);
      }
      return output;
    } catch (IOException e) {
      throw new IllegalStateException("Không tìm thấy " + path + ": cần cài FFmpeg", e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new IllegalStateException("Bị ngắt khi kiểm " + path, e);
    }
  }

  /** Dừng FFmpeg đang chạy trước khi listener được tắt, để message quay về hàng. */
  @EventListener(ContextClosedEvent.class)
  void stop() {
    stopping = true;
    running.forEach(FfmpegVideoAdapter::kill);
  }

  @Override
  public Path openWorkspace() {
    try {
      return Files.createTempDirectory(video.workDir(), WORKSPACE_PREFIX);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Override
  public void closeWorkspace(Path workspace) {
    try {
      FileSystemUtils.deleteRecursively(workspace);
    } catch (IOException e) {
      // Lần khởi động sau dọn nốt.
      log.warn("Chưa xoá được thư mục làm việc: {}", e.getClass().getSimpleName());
    }
  }

  @Override
  public VideoInfo inspect(Path file, Duration timeLimit) {
    var command = new ArrayList<>(List.of(video.ffprobe(), "-v", "error"));
    command.addAll(INPUT_LIMITS);
    command.addAll(
        List.of(
            "-of", "json", "-show_entries",
            "stream=index,codec_type,width,height,color_transfer"
                + ":stream_disposition=attached_pic:format=duration",
            file.toString()));
    byte[] output = run(command, file, timeLimit);
    try {
      JsonNode root = json.readTree(output);
      JsonNode picture = null;
      for (JsonNode stream : root.path("streams")) {
        if ("video".equals(stream.path("codec_type").asString(""))
            && stream.path("disposition").path("attached_pic").asInt(0) == 0) {
          picture = stream;
          break;
        }
      }
      String duration = root.path("format").path("duration").asString("");
      Double seconds = duration.isEmpty() ? null : Double.valueOf(duration);
      if (picture == null) {
        return new VideoInfo(null, seconds, false, 0, 0);
      }
      return new VideoInfo(
          picture.required("index").asInt(),
          seconds,
          HDR_TRANSFERS.contains(picture.path("color_transfer").asString("")),
          picture.path("width").asInt(0),
          picture.path("height").asInt(0));
    } catch (JacksonException | NumberFormatException e) {
      throw new InvalidVideoException("Không đọc được thông tin video");
    }
  }

  @Override
  public void convert(Path source, VideoInfo info, Path target, Duration timeLimit) {
    String filters = SCALE + (info.hdr() ? "," + TONE_MAP : "") + ",format=yuv420p";
    var command =
        new ArrayList<>(
            List.of(
                "prlimit", "--as=4294967296", "nice", "-n", "10",
                video.ffmpeg(), "-nostdin", "-v", "error", "-y", "-threads", "4"));
    command.addAll(INPUT_LIMITS);
    command.addAll(
        List.of(
            "-i", source.toString(),
            "-map", "0:" + info.pictureStream(), "-map", "0:a:0?", "-sn", "-dn",
            "-map_metadata", "-1", "-map_chapters", "-1",
            "-vf", filters, "-fpsmax", "30",
            "-c:v", "libx264", "-preset", "veryfast", "-crf", "23",
            "-c:a", "aac", "-b:a", "128k",
            // File không khai hoặc khai sai thời lượng cũng không chạy mãi.
            "-t", "182",
            "-movflags", "+faststart", target.toString()));
    run(command, target, timeLimit);
  }

  @Override
  public void poster(Path file, int atSecond, Path target, Duration timeLimit) {
    run(
        List.of(
            video.ffmpeg(), "-nostdin", "-v", "error", "-y",
            "-ss", Integer.toString(atSecond), "-i", file.toString(),
            "-frames:v", "1", "-map_metadata", "-1", "-flags:v", "+bitexact", "-q:v", "3",
            target.toString()),
        target,
        timeLimit);
    if (!Files.exists(target)) {
      throw new InvalidVideoException("Không lấy được khung hình");
    }
  }

  /**
   * Hết {@code timeLimit} thì chính service giết cả tiến trình lẫn con của nó. {@code timeout} bên
   * ngoài chỉ để FFmpeg tự chết khi service bị giết; bản uutils của nó không giết tiến trình cháu.
   * Output ghi ra file cạnh {@code written}: đọc qua pipe thì tiến trình còn sót giữ pipe là treo.
   */
  private byte[] run(List<String> command, Path written, Duration timeLimit) {
    var guarded =
        new ArrayList<>(
            List.of(
                "timeout", "-k", "5",
                String.format(Locale.ROOT, "%.3f", timeLimit.toMillis() / 1000.0 + 5)));
    guarded.addAll(command);
    Process process = null;
    try {
      Path output = Files.createTempFile(written.getParent(), "out-", ".txt");
      process =
          new ProcessBuilder(guarded)
              .redirectError(ProcessBuilder.Redirect.DISCARD)
              .redirectOutput(output.toFile())
              .start();
      running.add(process);
      if (stopping) {
        kill(process);
      }
      boolean ended = process.waitFor(timeLimit.toMillis(), TimeUnit.MILLISECONDS);
      if (stopping) {
        throw new ProcessingStoppedException("Service đang dừng");
      }
      if (!ended) {
        throw new VideoTimeoutException("Quá thời gian xử lý");
      }
      int exit = process.exitValue();
      if (exit == 0) {
        try (var in = Files.newInputStream(output)) {
          return in.readNBytes(OUTPUT_LIMIT);
        }
      }
      if (MACHINE_TROUBLE.contains(exit)
          || (exit > 128 && exit < 160)
          || diskAlmostFull(written)) {
        throw new IllegalStateException("FFmpeg dừng vì lỗi của máy, mã " + exit);
      }
      throw new InvalidVideoException("FFmpeg không đọc được file, mã " + exit);
    } catch (IOException e) {
      if (stopping) {
        throw new ProcessingStoppedException("Service đang dừng");
      }
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new ProcessingStoppedException("Bị ngắt khi chờ FFmpeg");
    } finally {
      if (process != null) {
        running.remove(process);
        kill(process);
      }
    }
  }

  private static boolean diskAlmostFull(Path written) {
    try {
      return Files.getFileStore(written.getParent()).getUsableSpace() < 50L * 1024 * 1024;
    } catch (IOException e) {
      return true;
    }
  }

  /** Cả {@code timeout} lẫn FFmpeg là con của nó. */
  private static void kill(Process process) {
    if (process.isAlive()) {
      process.descendants().forEach(ProcessHandle::destroyForcibly);
      process.destroyForcibly();
    }
  }
}
