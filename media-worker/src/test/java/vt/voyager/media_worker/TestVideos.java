package vt.voyager.media_worker;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Video thử do FFmpeg tạo ngay trong test, đặt dưới {@code target/} (ổ nhà, không phải /tmp). */
final class TestVideos {
  static final Path FOLDER = Path.of("target", "test-videos").toAbsolutePath();

  private TestVideos() {}

  /** Chạy ffmpeg với các tham số, thêm file ra ở cuối, trả về đường dẫn file ra. */
  static Path ffmpeg(String extension, String... arguments) {
    Path out = file(extension);
    var command = new ArrayList<>(List.of("ffmpeg", "-nostdin", "-v", "error", "-y"));
    command.addAll(List.of(arguments));
    command.add(out.toString());
    run(command);
    return out;
  }

  static Path file(String extension) {
    try {
      Files.createDirectories(FOLDER);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return FOLDER.resolve(UUID.randomUUID() + "." + extension);
  }

  /** Cảnh thử có tiếng. */
  static Path clip(String size, int rate, String seconds, String extension, String... encoding) {
    var arguments =
        new ArrayList<>(
            List.of(
                "-f", "lavfi", "-i", "testsrc2=size=" + size + ":rate=" + rate,
                "-f", "lavfi", "-i", "sine=frequency=440",
                "-t", seconds));
    if (encoding.length == 0) {
      arguments.addAll(
          List.of("-c:v", "libx264", "-preset", "ultrafast", "-pix_fmt", "yuv420p", "-c:a", "aac"));
    } else {
      arguments.addAll(List.of(encoding));
    }
    return ffmpeg(extension, arguments.toArray(String[]::new));
  }

  static String run(List<String> command) {
    try {
      var process = new ProcessBuilder(command).redirectErrorStream(true).start();
      String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
      if (process.waitFor() != 0) {
        throw new IllegalStateException(command + ": " + output);
      }
      return output;
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    } catch (InterruptedException e) {
      throw new IllegalStateException(e);
    }
  }

  static String probe(Path file, String entries) {
    return run(
        List.of(
            "ffprobe", "-v", "error", "-show_entries", entries, "-of", "default=noprint_wrappers=1",
            file.toString()));
  }

  static byte[] bytes(Path file) {
    try {
      return Files.readAllBytes(file);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}
