package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vt.voyager.media_worker.adapter.outbound.client.ImageIoProcessorAdapter;

/**
 * Hai ảnh 50 megapixel cùng lúc trong một JVM riêng -Xmx256m (mức đặt cho development). JVM đó giữ
 * thêm 80 MiB thay cho phần Spring, pool kết nối và message mà service đang chạy chiếm.
 */
class PictureMemoryTest {

  @TempDir Path folder;

  /** 8160x6120 là cỡ 50 MP phổ biến của điện thoại; alpha tốn 4 byte mỗi điểm. */
  @ParameterizedTest
  @CsvSource({
    "jpg, 8160, 6120",
    "jpg, 8192, 6144",
    "png, 8160, 6120",
    "alpha, 7000, 7000",
    "alpha, 5000, 5000"
  })
  void twoFiftyMegapixelPicturesFitInTheDevelopmentHeap(String format, int width, int height)
      throws Exception {
    byte[] file;
    if (format.equals("alpha")) {
      file =
          TestPictures.encode(
              new java.awt.image.BufferedImage(
                  width, height, java.awt.image.BufferedImage.TYPE_4BYTE_ABGR),
              "png");
    } else {
      file = TestPictures.photo(format, width, height, 6);
    }

    assertThat(run(file, file)).contains("BO-NHO xong");
  }

  /** Bộ đọc WebP giải mã trọn ảnh dù có đọc thưa: ảnh 25 MP phải chạy lần lượt mới vừa. */
  @Test
  void twoLargeWebpPicturesTakeTurns() throws Exception {
    byte[] file = TestPictures.solidWebp(5000, 5000);

    assertThat(run(file, file)).contains("BO-NHO xong");
  }

  /** Hết heap (ở đây ép bằng cách giữ sẵn 160 MiB) phải thành lỗi thử lại được, không phải Error. */
  @Test
  void runningOutOfHeapIsAnOrdinaryError() throws Exception {
    assertThat(run(160, TestPictures.solidWebp(5000, 5000)))
        .contains("java.lang.RuntimeException: Không đủ bộ nhớ");
  }

  private String run(byte[]... files) throws Exception {
    return run(80, files);
  }

  private String run(int heldMib, byte[]... files) throws Exception {
    List<String> command =
        new ArrayList<>(
            List.of(
                Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                "-Xmx256m",
                "-Dheld=" + heldMib,
                "-Djava.awt.headless=true",
                "-cp",
                System.getProperty("java.class.path"),
                PictureMemoryTest.class.getName()));
    List<Path> inputs = new ArrayList<>();
    for (byte[] file : files) {
      Path input = Files.write(folder.resolve("in" + inputs.size()), file);
      inputs.add(input);
      command.add(input.toString());
    }
    Path log = folder.resolve("log");
    var process =
        new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
    boolean done = process.waitFor(120, TimeUnit.SECONDS);
    process.destroyForcibly();
    for (Path input : inputs) {
      Files.delete(input);
    }

    String output = Files.readString(log);
    System.out.println(output);
    assertThat(done).isTrue();
    return output;
  }

  /** Chạy trong JVM con: mỗi file ba lượt, hai luồng cùng lúc. */
  public static void main(String[] args) throws Exception {
    byte[] baseline = new byte[Integer.getInteger("held") * 1024 * 1024];
    var images = new ImageIoProcessorAdapter();
    List<Callable<Integer>> pictures = new ArrayList<>();
    for (String name : args) {
      byte[] file = Files.readAllBytes(Path.of(name));
      pictures.add(() -> images.processPicture(file).width());
    }
    int status = 0;
    try (var pool = Executors.newFixedThreadPool(2)) {
      for (int round = 0; round < 3; round++) {
        for (var result : pool.invokeAll(pictures)) {
          result.get();
        }
      }
    } catch (Throwable e) {
      e.printStackTrace();
      status = 1;
    }
    System.out.println(
        "BO-NHO " + (status == 0 ? "xong" : "lỗi") + ", giữ sẵn " + baseline.length + " byte");
    System.exit(status);
  }
}
