package vt.voyager.media_worker.adapter.outbound.client;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.jpeg.JpegDirectory;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.color.ColorSpace;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;
import java.util.function.BiFunction;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.swing.ImageIcon;
import org.springframework.stereotype.Component;
import vt.voyager.media_worker.domain.exception.InvalidImageException;
import vt.voyager.media_worker.domain.exception.TooManyPixelsException;
import vt.voyager.media_worker.domain.port.ImageProcessorPort;
import vt.voyager.media_worker.domain.value.AvatarImages;
import vt.voyager.media_worker.domain.value.MediaKind;
import vt.voyager.media_worker.domain.value.PictureImages;

/** File tải lên bị coi là độc hại cho tới khi giải mã trọn vẹn được. */
@Component
public class ImageIoProcessorAdapter implements ImageProcessorPort {
  private static final Set<String> FORMATS = Set.of("jpeg", "png", "webp");
  /**
   * Ảnh giải mã lớn nhất được giữ (bằng ảnh đại diện lớn nhất). Ảnh 8160x6120 đọc đủ hai lần cạnh
   * cần ra thì phải giữ trọn 50 triệu điểm, nên quá mức này thì đọc thưa thêm một nấc.
   */
  private static final long MAX_DECODED = 25_000_000;

  // Ảnh giải mã tối đa 4 byte, cộng phần tạm của bộ đọc và các bản trung gian; đo với heap 256 MiB.
  private static final int BYTES_PER_PIXEL = 8;

  /** Spring không có hạn mức bộ nhớ: hai yêu cầu cùng lúc chỉ chạy song song khi cùng vừa heap. */
  private final int budgetMib = (int) (Runtime.getRuntime().maxMemory() >> 21);

  private final Semaphore memory = new Semaphore(budgetMib);

  @Override
  public AvatarImages process(byte[] original) {
    PngInflationGuard.check(original);
    return render(
        original,
        MediaKind.AVATAR,
        (image, size) -> {
          BufferedImage square = cropSquare(image);
          int orientation = orientation(original);
          return new AvatarImages(
              jpeg(upright(square, orientation, 512)), jpeg(upright(square, orientation, 128)));
        });
  }

  @Override
  public PictureImages processPicture(byte[] original) {
    PngInflationGuard.check(original);
    refuseCmyk(original);
    refuseCutOffWebp(original);
    return render(
        original,
        MediaKind.IMAGE,
        (image, size) -> {
          // Cỡ đích tính từ ảnh gốc, không từ ảnh đã đọc thưa, để giữ đúng tỉ lệ.
          Dimension target = fit(size.width, size.height, PictureImages.LARGE_EDGE);
          BufferedImage large =
              upright(
                  scale(greyWithAlpha(image), target.width, target.height), orientation(original));
          return new PictureImages(
              jpeg(large),
              jpeg(within(large, PictureImages.MEDIUM_EDGE)),
              jpeg(within(large, PictureImages.SMALL_EDGE)),
              large.getWidth(),
              large.getHeight());
        });
  }

  /** Kiểm định dạng và số điểm ảnh, giữ hạn mức bộ nhớ từ lúc giải mã tới khi ghi xong JPEG. */
  private <T> T render(
      byte[] original, MediaKind kind, BiFunction<BufferedImage, Dimension, T> body) {
    try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
      var readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) {
        throw new InvalidImageException("Không phải ảnh");
      }
      ImageReader reader = readers.next();
      try {
        String format = reader.getFormatName().toLowerCase(Locale.ROOT);
        if (!FORMATS.contains(format)) {
          throw new InvalidImageException("Định dạng không được phép");
        }
        reader.setInput(in);
        // Kiểm kích thước trước khi giải mã để không cấp phát theo lời khai của file.
        var size = new Dimension(reader.getWidth(0), reader.getHeight(0));
        long pixels = (long) size.width * size.height;
        if (pixels > kind.maxPixels()) {
          throw new TooManyPixelsException();
        }
        int step = kind == MediaKind.IMAGE ? subsampling(size.width, size.height) : 1;
        // Bộ đọc WebP có thể giải mã trọn ảnh rồi mới lấy thưa.
        long held = format.equals("webp") ? pixels : pixels / ((long) step * step);
        int mib = (int) Math.clamp(held * BYTES_PER_PIXEL >> 20, 1, budgetMib);
        memory.acquireUninterruptibly(mib);
        try {
          return body.apply(decode(reader, step), size);
        } catch (OutOfMemoryError e) {
          // Không phải lỗi của file: để hàng đợi thử lại có giới hạn, không làm chết consumer.
          throw new RuntimeException("Không đủ bộ nhớ để xử lý ảnh", e);
        } finally {
          memory.release(mib);
        }
      } finally {
        reader.dispose();
      }
    } catch (IOException e) {
      throw new InvalidImageException("Ảnh hỏng");
    } catch (InvalidImageException e) {
      throw e;
    } catch (IllegalStateException | IndexOutOfBoundsException | IllegalArgumentException e) {
      throw new InvalidImageException("Ảnh hỏng");
    }
  }

  /** Bộ đọc của JDK đổi CMYK sang RGB sai màu khi không có hồ sơ màu, nên từ chối. */
  private static void refuseCmyk(byte[] original) {
    try {
      var jpeg =
          ImageMetadataReader.readMetadata(new ByteArrayInputStream(original))
              .getFirstDirectoryOfType(JpegDirectory.class);
      if (jpeg != null
          && jpeg.containsTag(JpegDirectory.TAG_NUMBER_OF_COMPONENTS)
          && jpeg.getInt(JpegDirectory.TAG_NUMBER_OF_COMPONENTS) == 4) {
        throw new InvalidImageException("JPEG CMYK không được hỗ trợ");
      }
    } catch (ImageProcessingException | IOException | MetadataException e) {
      throw new InvalidImageException("Ảnh hỏng");
    }
  }

  /** Bộ đọc WebP có thể giải mã file cụt mà không báo gì; RIFF khai sẵn độ dài nên so được. */
  private static void refuseCutOffWebp(byte[] original) {
    var file = ByteBuffer.wrap(original).order(ByteOrder.LITTLE_ENDIAN);
    if (file.remaining() >= 12
        && file.getInt(0) == 0x46464952 // "RIFF"
        && Integer.toUnsignedLong(file.getInt(4)) + 8 > original.length) {
      throw new InvalidImageException("Ảnh bị cắt cụt");
    }
  }

  private static BufferedImage decode(ImageReader reader, int step) {
    try {
      var param = reader.getDefaultReadParam();
      param.setSourceSubsampling(step, step, 0, 0);
      List<String> warnings = new ArrayList<>();
      reader.addIIOReadWarningListener((source, warning) -> warnings.add(warning));
      BufferedImage image = reader.read(0, param);
      // JPEG cụt không ném lỗi, chỉ cảnh báo rồi trả ảnh xám.
      if (warnings.stream().anyMatch(it -> it.contains("remature") || it.contains("runcated"))) {
        throw new InvalidImageException("Ảnh bị cắt cụt");
      }
      return image;
    } catch (InvalidImageException e) {
      throw e;
    } catch (IOException | RuntimeException e) {
      throw new InvalidImageException("Ảnh hỏng");
    }
  }

  /**
   * Bước đọc thưa lớn nhất mà cạnh dài còn ít nhất gấp đôi cỡ cần ra; thưa thêm nếu vẫn quá {@link
   * #MAX_DECODED}.
   */
  private static int subsampling(int width, int height) {
    int step = Math.max(1, (Math.max(width, height) - 1) / (2 * PictureImages.LARGE_EDGE - 1));
    while ((long) Math.ceilDiv(width, step) * Math.ceilDiv(height, step) > MAX_DECODED) {
      step++;
    }
    return step;
  }

  private static Dimension fit(int width, int height, int edge) {
    double ratio = Math.min(1, (double) edge / Math.max(width, height));
    return new Dimension(
        (int) Math.max(1, Math.round(width * ratio)),
        (int) Math.max(1, Math.round(height * ratio)));
  }

  private static BufferedImage within(BufferedImage image, int edge) {
    Dimension target = fit(image.getWidth(), image.getHeight(), edge);
    return scale(image, target.width, target.height);
  }

  /** Thu bằng cách chia đôi dần rồi mới tới đúng cỡ; nền trắng cho phần trong suốt. */
  private static BufferedImage scale(BufferedImage image, int width, int height) {
    BufferedImage current = image;
    while (current.getWidth() >= 2 * width && current.getHeight() >= 2 * height) {
      current = draw(current, current.getWidth() / 2, current.getHeight() / 2);
    }
    return draw(current, width, height);
  }

  private static BufferedImage draw(BufferedImage image, int width, int height) {
    var result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = result.createGraphics();
    graphics.setRenderingHint(
        RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
    graphics.setColor(Color.WHITE);
    graphics.fillRect(0, 0, width, height);
    graphics.drawImage(image, 0, 0, width, height, null);
    graphics.dispose();
    return result;
  }

  /**
   * PNG xám có alpha đi đường đổi màu chung của Java, coi xám là tuyến tính nên ảnh nhạt hẳn; chép
   * nguyên giá trị sang ba kênh. Ảnh xám không alpha thì Java vẽ đúng.
   */
  private static BufferedImage greyWithAlpha(BufferedImage image) {
    var colors = image.getColorModel();
    if (colors.getColorSpace().getType() != ColorSpace.TYPE_GRAY || !colors.hasAlpha()) {
      return image;
    }
    var raster = image.getRaster();
    int shift = raster.getSampleModel().getSampleSize(0) - 8;
    var result =
        new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
    for (int y = 0; y < image.getHeight(); y++) {
      for (int x = 0; x < image.getWidth(); x++) {
        int grey = raster.getSample(x, y, 0) >> shift;
        int opacity = raster.getSample(x, y, 1) >> shift;
        result.setRGB(x, y, opacity << 24 | grey << 16 | grey << 8 | grey);
      }
    }
    return result;
  }

  private static BufferedImage upright(BufferedImage image, int orientation) {
    boolean turned = orientation >= 5 && orientation <= 8;
    var result =
        new BufferedImage(
            turned ? image.getHeight() : image.getWidth(),
            turned ? image.getWidth() : image.getHeight(),
            BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = result.createGraphics();
    graphics.drawImage(image, transform(orientation, image.getWidth(), image.getHeight()), null);
    graphics.dispose();
    return result;
  }

  private static int orientation(byte[] original) {
    try {
      var exif =
          ImageMetadataReader.readMetadata(new ByteArrayInputStream(original))
              .getFirstDirectoryOfType(ExifIFD0Directory.class);
      return exif != null && exif.containsTag(ExifIFD0Directory.TAG_ORIENTATION)
          ? exif.getInt(ExifIFD0Directory.TAG_ORIENTATION)
          : 1;
    } catch (ImageProcessingException | IOException | MetadataException | RuntimeException e) {
      return 1;
    }
  }

  /** Cắt vuông ở giữa; phép xoay, lật không làm đổi vùng cắt nên xoay sau được. */
  private static BufferedImage cropSquare(BufferedImage image) {
    int side = Math.min(image.getWidth(), image.getHeight());
    return image.getSubimage(
        (image.getWidth() - side) / 2, (image.getHeight() - side) / 2, side, side);
  }

  private static BufferedImage upright(BufferedImage square, int orientation, int size) {
    Image scaled = square.getScaledInstance(size, size, Image.SCALE_SMOOTH);
    var result = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = result.createGraphics();
    graphics.setColor(Color.WHITE);
    graphics.fillRect(0, 0, size, size);
    // getScaledInstance vẽ bất đồng bộ; ImageIcon đợi vẽ xong.
    graphics.drawImage(new ImageIcon(scaled).getImage(), transform(orientation, size, size), null);
    graphics.dispose();
    return result;
  }

  /** {@code w}, {@code h} là cỡ trước khi xoay. */
  private static AffineTransform transform(int orientation, int w, int h) {
    return switch (orientation) {
      case 2 -> new AffineTransform(-1, 0, 0, 1, w, 0);
      case 3 -> new AffineTransform(-1, 0, 0, -1, w, h);
      case 4 -> new AffineTransform(1, 0, 0, -1, 0, h);
      case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
      case 6 -> new AffineTransform(0, 1, -1, 0, h, 0);
      case 7 -> new AffineTransform(0, -1, -1, 0, h, w);
      case 8 -> new AffineTransform(0, -1, 1, 0, 0, w);
      default -> new AffineTransform();
    };
  }

  private static byte[] jpeg(BufferedImage image) {
    var out = new ByteArrayOutputStream();
    try {
      ImageIO.write(image, "jpg", out);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
    return out.toByteArray();
  }
}
