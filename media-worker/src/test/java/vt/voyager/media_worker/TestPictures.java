package vt.voyager.media_worker;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Random;
import java.util.zip.CRC32;
import javax.imageio.ImageIO;

/** Ảnh thử tạo trong test: bốn góc đỏ, lục, lam, vàng để thấy chiều xoay. */
final class TestPictures {
  static final Color[] STORED = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW};

  /** Góc trên trái, trên phải, dưới trái, dưới phải sau khi xoay theo EXIF 1..8. */
  static final String[] UPRIGHT = {"RGBY", "GRYB", "YBGR", "BYRG", "RBGY", "BRYG", "YGBR", "GYRB"};

  private TestPictures() {}

  static BufferedImage quadrants(int width, int height) {
    var image = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
    var graphics = image.createGraphics();
    for (int i = 0; i < 4; i++) {
      graphics.setColor(STORED[i]);
      graphics.fillRect(
          i % 2 * (width / 2), i / 2 * (height / 2), width - width / 2, height - height / 2);
    }
    graphics.dispose();
    return image;
  }

  /** Màu bốn góc viết tắt, ví dụ "RGBY". */
  static String corners(BufferedImage image) {
    var result = new StringBuilder();
    for (int i = 0; i < 4; i++) {
      var c =
          new Color(
              image.getRGB(
                  image.getWidth() * (1 + 2 * (i % 2)) / 4,
                  image.getHeight() * (1 + 2 * (i / 2)) / 4));
      boolean r = c.getRed() > 180;
      boolean g = c.getGreen() > 180;
      boolean b = c.getBlue() > 180;
      result.append(r && g && !b ? 'Y' : r && !g && !b ? 'R' : g && !r ? 'G' : b && !r ? 'B' : '?');
    }
    return result.toString();
  }

  static BufferedImage noise(int width, int height) {
    var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    var random = new Random(1);
    for (int x = 0; x < width; x++) {
      for (int y = 0; y < height; y++) {
        image.setRGB(x, y, random.nextInt());
      }
    }
    return image;
  }

  static byte[] encode(BufferedImage image, String format) {
    var out = new ByteArrayOutputStream();
    try {
      if (!ImageIO.write(image, format, out)) {
        throw new IllegalStateException("Không ghi được " + format);
      }
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  static BufferedImage read(byte[] file) {
    try {
      return ImageIO.read(new ByteArrayInputStream(file));
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  static byte[] resource(String name) {
    try (var in = TestPictures.class.getResourceAsStream("/images/" + name)) {
      return in.readAllBytes();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  /** Ảnh bốn góc kèm EXIF có hướng xoay và toạ độ GPS. */
  static byte[] photo(String format, int width, int height, int orientation) {
    return switch (format) {
      case "jpg" -> jpegWithExif(encode(quadrants(width, height), "jpg"), orientation);
      case "png" -> pngWith(encode(quadrants(width, height), "png"), "eXIf", tiff(orientation));
      // Không có bộ ghi WebP: dùng file nhỏ có sẵn 600x400.
      default -> webpWithExif(resource("quadrants.webp"), 600, 400, orientation);
    };
  }

  /** WebP không mất dữ liệu một màu, vài chục byte dù khai bao nhiêu điểm ảnh (mỗi điểm 0 bit). */
  static byte[] solidWebp(int width, int height) {
    var bits = new java.util.BitSet();
    int[] at = {0};
    java.util.function.BiConsumer<Integer, Integer> put =
        (value, count) -> {
          for (int i = 0; i < count; i++) {
            bits.set(at[0]++, (value >> i & 1) == 1);
          }
        };
    put.accept(0x2F, 8);
    put.accept(width - 1, 14);
    put.accept(height - 1, 14);
    put.accept(0, 4); // không alpha, phiên bản 0
    put.accept(0, 3); // không biến đổi, không bộ đệm màu, không nhóm mã phụ
    for (int symbol : new int[] {100, 200, 50, 255, 0}) { // lục, đỏ, lam, alpha, khoảng cách
      put.accept(1, 1); // mã đơn giản
      put.accept(0, 1); // một ký hiệu
      put.accept(1, 1); // ký hiệu 8 bit
      put.accept(symbol, 8);
    }
    // Đệm byte 0: bộ đọc từ chối file khai bung hơn 2048 lần cỡ của nó.
    byte[] data = java.util.Arrays.copyOf(bits.toByteArray(), width * height / 512 + 16);
    byte[] body = concat(ascii("WEBP"), riffChunk("VP8L", data));
    return concat(ascii("RIFF"), little(4).putInt(body.length).array(), body);
  }

  static byte[] jpegWithExif(byte[] jpeg, int orientation) {
    return segment(jpeg, 0xE1, concat(ascii("Exif\0\0"), tiff(orientation)));
  }

  static byte[] jpegWithProfile(byte[] jpeg, byte[] profile) {
    return segment(jpeg, 0xE2, concat(ascii("ICC_PROFILE\0"), new byte[] {1, 1}, profile));
  }

  /** Chèn một đoạn APP sau APP0 (JFIF phải đứng đầu). */
  private static byte[] segment(byte[] jpeg, int marker, byte[] data) {
    int at = 2;
    if ((jpeg[3] & 0xFF) == 0xE0) {
      at += 2 + ((jpeg[4] & 0xFF) << 8 | jpeg[5] & 0xFF);
    }
    int length = data.length + 2;
    byte[] header = {(byte) 0xFF, (byte) marker, (byte) (length >> 8), (byte) length};
    var out = new ByteArrayOutputStream();
    out.write(jpeg, 0, at);
    out.writeBytes(header);
    out.writeBytes(data);
    out.write(jpeg, at, jpeg.length - at);
    return out.toByteArray();
  }

  /** Chèn chunk ngay sau IHDR. */
  static byte[] pngWith(byte[] png, String type, byte[] data) {
    var out = new ByteArrayOutputStream();
    out.write(png, 0, 33);
    out.writeBytes(chunk(type, data));
    out.write(png, 33, png.length - 33);
    return out.toByteArray();
  }

  private static byte[] chunk(String type, byte[] data) {
    var out = new ByteArrayOutputStream();
    var stream = new DataOutputStream(out);
    var crc = new CRC32();
    crc.update(ascii(type));
    crc.update(data);
    try {
      stream.writeInt(data.length);
      stream.write(ascii(type));
      stream.write(data);
      stream.writeInt((int) crc.getValue());
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  /** RIFF đơn giản (một chunk ảnh) thành dạng mở rộng VP8X có thêm chunk EXIF. */
  private static byte[] webpWithExif(byte[] webp, int width, int height, int orientation) {
    var header = little(10).putInt(0x08);
    header.put((byte) (width - 1)).put((byte) (width - 1 >> 8)).put((byte) (width - 1 >> 16));
    header.put((byte) (height - 1)).put((byte) (height - 1 >> 8)).put((byte) (height - 1 >> 16));
    byte[] image = new byte[webp.length - 12];
    System.arraycopy(webp, 12, image, 0, image.length);
    byte[] body =
        concat(
            ascii("WEBP"),
            riffChunk("VP8X", header.array()),
            image,
            riffChunk("EXIF", tiff(orientation)));
    return concat(ascii("RIFF"), little(4).putInt(body.length).array(), body);
  }

  private static byte[] riffChunk(String type, byte[] data) {
    return concat(
        ascii(type), little(4).putInt(data.length).array(), data, new byte[data.length % 2]);
  }

  private static ByteBuffer little(int size) {
    return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
  }

  /** TIFF có IFD0 (hướng xoay, con trỏ GPS) và IFD GPS (vĩ độ 16°). */
  private static byte[] tiff(int orientation) {
    var b = ByteBuffer.allocate(8 + 30 + 30 + 24);
    b.put(ascii("MM")).putShort((short) 42).putInt(8);
    b.putShort((short) 2);
    b.putShort((short) 0x0112).putShort((short) 3).putInt(1).putShort((short) orientation);
    b.putShort((short) 0);
    b.putShort((short) 0x8825).putShort((short) 4).putInt(1).putInt(38);
    b.putInt(0);
    b.putShort((short) 2);
    b.putShort((short) 1).putShort((short) 2).putInt(2).put(ascii("N\0\0\0"));
    b.putShort((short) 2).putShort((short) 5).putInt(3).putInt(68);
    b.putInt(0);
    b.putInt(16).putInt(1).putInt(3).putInt(1).putInt(0).putInt(1);
    return b.array();
  }

  /** Hồ sơ ICC v2 của Adobe RGB (1998): ma trận D50 và gamma 2,19921875. */
  static byte[] adobeRgbProfile() {
    byte[][] tags = {
      concat(
          ascii("desc\0\0\0\0"),
          ByteBuffer.allocate(4).putInt(5).array(),
          ascii("Test\0"),
          new byte[78]),
      concat(ascii("text\0\0\0\0"), ascii("none\0")),
      xyz(0.96420, 1.0, 0.82491),
      xyz(0.60974, 0.31111, 0.01947),
      xyz(0.20528, 0.62567, 0.06087),
      xyz(0.14919, 0.06322, 0.74457),
      gamma(),
      gamma(),
      gamma()
    };
    String[] names = {"desc", "cprt", "wtpt", "rXYZ", "gXYZ", "bXYZ", "rTRC", "gTRC", "bTRC"};
    int offset = 128 + 4 + 12 * tags.length;
    var table = ByteBuffer.allocate(4 + 12 * tags.length).putInt(tags.length);
    var data = new ByteArrayOutputStream();
    for (int i = 0; i < tags.length; i++) {
      table.put(ascii(names[i])).putInt(offset + data.size()).putInt(tags[i].length);
      data.writeBytes(tags[i]);
      data.writeBytes(new byte[(4 - tags[i].length % 4) % 4]);
    }
    var header = ByteBuffer.allocate(128);
    header.putInt(offset + data.size()).putInt(0).putInt(0x02100000);
    header.put(ascii("mntrRGB XYZ "));
    header.position(36);
    header.put(ascii("acsp"));
    header.position(68);
    header.put(xyz(0.96420, 1.0, 0.82491), 8, 12);
    return concat(header.array(), table.array(), data.toByteArray());
  }

  private static byte[] xyz(double x, double y, double z) {
    return ByteBuffer.allocate(20)
        .put(ascii("XYZ \0\0\0\0"))
        .putInt((int) Math.round(x * 65536))
        .putInt((int) Math.round(y * 65536))
        .putInt((int) Math.round(z * 65536))
        .array();
  }

  private static byte[] gamma() {
    return ByteBuffer.allocate(14)
        .put(ascii("curv\0\0\0\0"))
        .putInt(1)
        .putShort((short) 0x0233)
        .array();
  }

  static byte[] ascii(String text) {
    return text.getBytes(StandardCharsets.ISO_8859_1);
  }

  static byte[] concat(byte[]... parts) {
    var out = new ByteArrayOutputStream();
    for (byte[] part : parts) {
      out.writeBytes(part);
    }
    return out.toByteArray();
  }
}
