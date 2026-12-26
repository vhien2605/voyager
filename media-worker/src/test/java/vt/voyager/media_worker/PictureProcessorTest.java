package vt.voyager.media_worker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static vt.voyager.media_worker.TestPictures.*;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import vt.voyager.media_worker.adapter.outbound.client.ImageIoProcessorAdapter;
import vt.voyager.media_worker.domain.exception.InvalidImageException;
import vt.voyager.media_worker.domain.exception.TooManyPixelsException;
import vt.voyager.media_worker.domain.value.PictureImages;

/** TC-021 phần xử lý ảnh, không cần container. */
class PictureProcessorTest {
  private final ImageIoProcessorAdapter images = new ImageIoProcessorAdapter();

  static Object[][] formatsAndOrientations() {
    return Arrays.stream(new String[] {"jpg", "png", "webp"})
        .flatMap(
            f ->
                java.util.stream.IntStream.rangeClosed(1, 8).mapToObj(o -> new Object[] {f, o}))
        .toArray(Object[][]::new);
  }

  @ParameterizedTest
  @MethodSource("formatsAndOrientations")
  void turnsEveryOrientationUprightAndDropsAllMetadata(String format, int orientation) {
    var result = images.processPicture(photo(format, 600, 400, orientation));

    boolean turned = orientation >= 5;
    assertThat(new int[] {result.width(), result.height()})
        .containsExactly(turned ? 400 : 600, turned ? 600 : 400);
    for (byte[] jpeg : new byte[][] {result.large(), result.medium(), result.small()}) {
      assertThat(corners(read(jpeg))).isEqualTo(UPRIGHT[orientation - 1]);
      assertNoMetadata(jpeg);
    }
    var small = read(result.small());
    assertThat(Math.max(small.getWidth(), small.getHeight())).isEqualTo(480);
  }

  static void assertNoMetadata(byte[] jpeg) {
    try {
      var metadata =
          com.drew.imaging.ImageMetadataReader.readMetadata(
              new java.io.ByteArrayInputStream(jpeg));
      assertThat(metadata.getDirectories())
          .extracting(d -> d.getName())
          .noneMatch(name -> name.startsWith("Exif") || name.startsWith("GPS"))
          .noneMatch(name -> name.startsWith("XMP") || name.startsWith("ICC"));
    } catch (Exception e) {
      throw new AssertionError(e);
    }
  }

  /** Ảnh nhỏ giữ nguyên cỡ; 2048, 1080 và 480 là trần. */
  @ParameterizedTest
  @CsvSource({
    "300, 200, 300, 200, 300, 200, 300, 200",
    "600, 600, 600, 600, 600, 600, 480, 480",
    "1000, 800, 1000, 800, 1000, 800, 480, 384",
    "1600, 1200, 1600, 1200, 1080, 810, 480, 360",
    "5000, 2500, 2048, 1024, 1080, 540, 480, 240",
    "200, 4000, 102, 2048, 54, 1080, 24, 480",
    "4096, 100, 2048, 50, 1080, 26, 480, 12",
    "3000, 1, 2048, 1, 1080, 1, 480, 1"
  })
  void neverEnlargesAndLimitsTheLongEdge(
      int width,
      int height,
      int largeW,
      int largeH,
      int mediumW,
      int mediumH,
      int smallW,
      int smallH) {
    var result = images.processPicture(encode(quadrants(width, height), "png"));

    var large = read(result.large());
    var medium = read(result.medium());
    var small = read(result.small());
    assertThat(new int[] {large.getWidth(), large.getHeight()}).containsExactly(largeW, largeH);
    assertThat(new int[] {result.width(), result.height()}).containsExactly(largeW, largeH);
    assertThat(new int[] {medium.getWidth(), medium.getHeight()}).containsExactly(mediumW, mediumH);
    assertThat(new int[] {small.getWidth(), small.getHeight()}).containsExactly(smallW, smallH);
  }

  /** 50 megapixel chụp dọc, có vị trí (FR-016). */
  @Test
  void turnsAFiftyMegapixelPortraitPhotoIntoSmallUprightPictures() {
    var result = images.processPicture(photo("jpg", 8160, 6120, 6));

    assertThat(new int[] {result.width(), result.height()}).containsExactly(1536, 2048);
    assertThat(corners(read(result.large()))).isEqualTo(UPRIGHT[5]);
    assertThat(corners(read(result.medium()))).isEqualTo(UPRIGHT[5]);
    assertThat(corners(read(result.small()))).isEqualTo(UPRIGHT[5]);
    var medium = read(result.medium());
    assertThat(new int[] {medium.getWidth(), medium.getHeight()}).containsExactly(810, 1080);
    assertNoMetadata(result.medium());
    assertNoMetadata(result.large());
    assertNoMetadata(result.small());
  }

  @Test
  void allowsExactlyFiftyTwoMillionPixels() {
    var image = new BufferedImage(8000, 6500, BufferedImage.TYPE_BYTE_BINARY);

    assertThat(images.processPicture(encode(image, "png")).width()).isEqualTo(2048);
  }

  @ParameterizedTest
  @CsvSource({"8000, 6501", "8200, 6464"})
  void refusesMorePixelsBeforeDecoding(int width, int height) {
    byte[] file = encode(new BufferedImage(width, height, BufferedImage.TYPE_BYTE_BINARY), "png");

    assertThatThrownBy(() -> images.processPicture(file))
        .isInstanceOf(TooManyPixelsException.class);
  }

  /** Giới hạn theo loại yêu cầu: ảnh đại diện vẫn dừng ở 25 triệu. */
  @Test
  void keepsTheAvatarLimitWhereItWas() {
    byte[] file = encode(new BufferedImage(5001, 5000, BufferedImage.TYPE_BYTE_BINARY), "png");

    assertThatThrownBy(() -> images.process(file)).isInstanceOf(InvalidImageException.class);
    assertThat(images.processPicture(file).width()).isEqualTo(2048);
  }

  /** Giá trị sRGB đúng tính riêng từ ma trận Adobe RGB (D65), không qua JDK. */
  @ParameterizedTest
  @CsvSource({"600, 400", "9000, 3000"})
  void convertsAnAdobeRgbJpegToSrgbAndDropsTheProfile(int width, int height) {
    int[][] adobe = {{140, 160, 90}, {180, 100, 60}, {100, 150, 100}, {128, 128, 128}};
    int[][] srgb = {{132, 161, 85}, {203, 100, 55}, {66, 151, 97}, {129, 129, 129}};
    var source = new BufferedImage(width, height, BufferedImage.TYPE_3BYTE_BGR);
    var graphics = source.createGraphics();
    for (int i = 0; i < 4; i++) {
      graphics.setColor(new Color(adobe[i][0], adobe[i][1], adobe[i][2]));
      graphics.fillRect(i % 2 * width / 2, i / 2 * height / 2, width / 2, height / 2);
    }
    graphics.dispose();

    var result =
        images.processPicture(jpegWithProfile(encode(source, "jpg"), adobeRgbProfile()));

    for (byte[] jpeg : new byte[][] {result.large(), result.medium(), result.small()}) {
      var image = read(jpeg);
      for (int i = 0; i < 4; i++) {
        var c =
            new Color(
                image.getRGB(
                    image.getWidth() * (1 + 2 * (i % 2)) / 4,
                    image.getHeight() * (1 + 2 * (i / 2)) / 4));
        int[] got = {c.getRed(), c.getGreen(), c.getBlue()};
        for (int channel = 0; channel < 3; channel++) {
          assertThat(got[channel])
              .as("ô %d kênh %d: %s", i, channel, Arrays.toString(got))
              .isBetween(srgb[i][channel] - 3, srgb[i][channel] + 3);
        }
      }
      assertNoMetadata(jpeg);
    }
  }

  @ParameterizedTest
  @CsvSource({"png", "webp"})
  void turnsTransparencyIntoWhite(String format) {
    byte[] file =
        format.equals("png")
            ? encode(new BufferedImage(600, 400, BufferedImage.TYPE_INT_ARGB), "png")
            : resource("transparent.webp");

    var result = images.processPicture(file);

    var colour = new Color(read(result.large()).getRGB(10, 10));
    assertThat(colour.getRed()).isGreaterThan(250);
    assertThat(colour.getGreen()).isGreaterThan(250);
    assertThat(colour.getBlue()).isGreaterThan(250);
  }

  /** Không gian xám của Java là tuyến tính: tông ảnh xám phải giữ nguyên. */
  @ParameterizedTest
  @CsvSource({"jpg, 10", "png, 10", "png, 11"})
  void keepsTheTonesOfAGreyscalePicture(String format, int type) {
    var source = new BufferedImage(600, 400, type);
    int full = type == BufferedImage.TYPE_USHORT_GRAY ? 257 : 1;
    var samples = new int[600 * 400];
    Arrays.fill(samples, 100 * full);
    source.getRaster().setSamples(0, 0, 600, 400, 0, samples);

    var result = images.processPicture(encode(source, format));

    int[] pixel = read(result.large()).getRaster().getPixel(300, 200, (int[]) null);
    for (int sample : pixel) {
      assertThat(sample).isBetween(97, 103);
    }
  }

  @Test
  void keepsTheTonesOfAGreyscalePictureWithTransparency() {
    var result = images.processPicture(resource("grey_alpha.png"));

    for (int sample : read(result.large()).getRaster().getPixel(32, 32, (int[]) null)) {
      assertThat(sample).isBetween(97, 103);
    }
  }

  /** Bộ đọc JPEG của JDK không đổi được CMYK: từ chối, không ném lỗi hạ tầng. */
  @Test
  void refusesACmykJpeg() {
    assertThatThrownBy(() -> images.processPicture(resource("cmyk.jpg")))
        .isInstanceOf(InvalidImageException.class)
        .isNotInstanceOf(TooManyPixelsException.class);
  }

  @ParameterizedTest
  @CsvSource({"pdf", "truncatedJpg", "truncatedPng", "truncatedWebp", "gif", "text", "bomb"})
  void refusesBrokenAndDisguisedFiles(String kind) {
    byte[] file =
        switch (kind) {
          case "pdf" -> ascii("%PDF-1.7\n1 0 obj << >> endobj");
          case "truncatedJpg" -> third(encode(noise(600, 600), "jpg"));
          case "truncatedPng" -> third(encode(noise(600, 600), "png"));
          case "truncatedWebp" ->
              Arrays.copyOf(resource("quadrants.webp"), resource("quadrants.webp").length / 2);
          case "gif" -> encode(quadrants(10, 10), "gif");
          case "text" -> ascii("khong phai anh");
          default -> pngWith(encode(quadrants(8, 8), "png"), "zTXt", inflatesHuge());
        };

    assertThatThrownBy(() -> images.processPicture(file))
        .isInstanceOf(InvalidImageException.class)
        .isNotInstanceOf(TooManyPixelsException.class);
  }

  private static byte[] third(byte[] whole) {
    return Arrays.copyOf(whole, whole.length / 3);
  }

  private static byte[] inflatesHuge() {
    var out = new java.io.ByteArrayOutputStream();
    out.writeBytes(ascii("k\0\0"));
    try (var zlib = new java.util.zip.DeflaterOutputStream(out)) {
      zlib.write(new byte[40 * 1024 * 1024]);
    } catch (java.io.IOException e) {
      throw new java.io.UncheckedIOException(e);
    }
    return out.toByteArray();
  }

  /** TC-021: thời gian mỗi ảnh, chỉ in ra. */
  @ParameterizedTest
  @CsvSource({"12, 4000, 3000", "24, 6000, 4000", "50, 8160, 6120"})
  void printsTheTimePerPicture(int megapixels, int width, int height) {
    var source = quadrants(width, height);
    // Nhiễu để file và việc giải mã không rẻ như mảng một màu.
    var random = new java.util.Random(1);
    for (int y = 0; y < height; y += 2) {
      for (int x = 0; x < width; x += 2) {
        if (random.nextInt(8) == 0) {
          source.setRGB(x, y, random.nextInt());
        }
      }
    }
    for (String format : new String[] {"jpg", "png"}) {
      byte[] file = encode(source, format);
      long[] millis = new long[9];
      for (int i = 0; i < millis.length; i++) {
        long start = System.nanoTime();
        PictureImages result = images.processPicture(file);
        millis[i] = (System.nanoTime() - start) / 1_000_000;
        assertThat(result.width()).isEqualTo(2048);
      }
      Arrays.sort(millis);
      System.out.printf(
          "THOI-GIAN %d MP %s (%d KiB): p50 %d ms, max %d ms, %d lần%n",
          megapixels, format, file.length / 1024, millis[millis.length / 2],
          millis[millis.length - 1], millis.length);
    }
  }
}
