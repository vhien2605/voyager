package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.awt.color.ColorSpace;
import java.awt.color.ICC_Profile;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.util.zip.CRC32;
import java.util.zip.DeflaterOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import vt.voyager.media_worker.adapter.outbound.client.ImageIoProcessorAdapter;
import vt.voyager.media_worker.domain.exception.InvalidImageException;

/** S-06: chunk nén trong PNG không được làm worker cấp phát vô hạn. */
class ImageBombTest {
  private static final int MIB = 1024 * 1024;

  private final ImageIoProcessorAdapter images = new ImageIoProcessorAdapter();

  @ParameterizedTest
  @CsvSource({"zTXt, 1", "iTXt, 1", "iCCP, 1", "zTXt, 40"})
  void rejectsMetadataThatInflatesHugeWithoutInflatingIt(String type, int chunks)
      throws IOException {
    byte[] bomb = png(type, new byte[200 * MIB / chunks], chunks);
    assertThat(bomb.length).isLessThan(5 * MIB);
    var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();

    long before = threads.getCurrentThreadAllocatedBytes();
    Throwable thrown = catchThrowable(() -> images.process(bomb));
    long allocated = (threads.getCurrentThreadAllocatedBytes() - before) / MIB;

    System.out.printf(
        "S-06 %s x%d: file %d KiB, cấp phát %d MiB, kết quả %s%n",
        type, chunks, bomb.length / 1024, allocated, thrown);
    assertThat(allocated).as("MiB đã cấp phát").isLessThan(64);
    assertThat(thrown).isInstanceOf(InvalidImageException.class);
  }

  @Test
  void stillAcceptsAPictureWithAColourProfileAndAnOrientation() throws IOException {
    byte[] profile = ICC_Profile.getInstance(ColorSpace.CS_sRGB).getData();
    byte[] photo;
    try (var in = getClass().getResourceAsStream("/images/rotated.png")) {
      photo = insert(in.readAllBytes(), chunk("iCCP", compressed("iCCP", profile)));
    }

    var result = images.process(photo);

    var image = ImageIO.read(new ByteArrayInputStream(result.large()));
    // Vẫn xoay theo EXIF: trên đỏ, dưới xanh.
    assertThat(new java.awt.Color(image.getRGB(256, 64)).getRed()).isGreaterThan(180);
    assertThat(new java.awt.Color(image.getRGB(256, 448)).getBlue()).isGreaterThan(180);
  }

  private static byte[] png(String type, byte[] content, int chunks) throws IOException {
    var base = new ByteArrayOutputStream();
    ImageIO.write(
        new java.awt.image.BufferedImage(8, 8, java.awt.image.BufferedImage.TYPE_INT_RGB),
        "png",
        base);
    byte[] one = chunk(type, compressed(type, content));
    var all = new ByteArrayOutputStream();
    for (int i = 0; i < chunks; i++) {
      all.write(one);
    }
    return insert(base.toByteArray(), all.toByteArray());
  }

  /** Phần dữ liệu của chunk: từ khoá, cờ nén, rồi luồng zlib. */
  private static byte[] compressed(String type, byte[] content) throws IOException {
    var data = new ByteArrayOutputStream();
    data.write("k".getBytes(StandardCharsets.ISO_8859_1));
    data.write(0);
    if (type.equals("iTXt")) {
      data.write(new byte[] {1, 0, 0, 0}); // cờ nén, phương pháp, ngôn ngữ rỗng, từ khoá dịch rỗng
    } else {
      data.write(0);
    }
    try (var zlib = new DeflaterOutputStream(data)) {
      zlib.write(content);
    }
    return data.toByteArray();
  }

  private static byte[] chunk(String type, byte[] data) throws IOException {
    var out = new ByteArrayOutputStream();
    var stream = new DataOutputStream(out);
    stream.writeInt(data.length);
    byte[] name = type.getBytes(StandardCharsets.US_ASCII);
    stream.write(name);
    stream.write(data);
    var crc = new CRC32();
    crc.update(name);
    crc.update(data);
    stream.writeInt((int) crc.getValue());
    return out.toByteArray();
  }

  /** Chèn ngay sau IHDR (8 byte chữ ký + 25 byte chunk). */
  private static byte[] insert(byte[] png, byte[] chunks) {
    var out = new ByteArrayOutputStream();
    out.write(png, 0, 33);
    out.writeBytes(chunks);
    out.write(png, 33, png.length - 33);
    return out.toByteArray();
  }
}
