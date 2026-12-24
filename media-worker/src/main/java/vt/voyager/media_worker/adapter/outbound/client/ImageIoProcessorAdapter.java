package vt.voyager.media_worker.adapter.outbound.client;

import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifIFD0Directory;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.swing.ImageIcon;
import org.springframework.stereotype.Component;
import vt.voyager.media_worker.domain.exception.InvalidImageException;
import vt.voyager.media_worker.domain.port.ImageProcessorPort;
import vt.voyager.media_worker.domain.value.AvatarImages;

/** File tải lên bị coi là độc hại cho tới khi giải mã trọn vẹn được. */
@Component
public class ImageIoProcessorAdapter implements ImageProcessorPort {
  private static final Set<String> FORMATS = Set.of("jpeg", "png", "webp");
  private static final long MAX_PIXELS = 25_000_000;

  @Override
  public AvatarImages process(byte[] original) {
    PngInflationGuard.check(original);
    BufferedImage square = cropSquare(decode(original));
    int orientation = orientation(original);
    return new AvatarImages(
        jpeg(upright(square, orientation, 512)), jpeg(upright(square, orientation, 128)));
  }

  private static BufferedImage decode(byte[] original) {
    try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
      var readers = ImageIO.getImageReaders(in);
      if (!readers.hasNext()) {
        throw new InvalidImageException("Không phải ảnh");
      }
      ImageReader reader = readers.next();
      try {
        if (!FORMATS.contains(reader.getFormatName().toLowerCase(Locale.ROOT))) {
          throw new InvalidImageException("Định dạng không được phép");
        }
        reader.setInput(in);
        // Kiểm kích thước trước khi giải mã để không cấp phát theo lời khai của file.
        if ((long) reader.getWidth(0) * reader.getHeight(0) > MAX_PIXELS) {
          throw new InvalidImageException("Ảnh quá lớn");
        }
        List<String> warnings = new ArrayList<>();
        reader.addIIOReadWarningListener((source, warning) -> warnings.add(warning));
        BufferedImage image = reader.read(0);
        // JPEG cụt không ném lỗi, chỉ cảnh báo rồi trả ảnh xám.
        if (warnings.stream().anyMatch(it -> it.contains("remature") || it.contains("runcated"))) {
          throw new InvalidImageException("Ảnh bị cắt cụt");
        }
        return image;
      } finally {
        reader.dispose();
      }
    } catch (InvalidImageException e) {
      throw e;
    } catch (IOException | RuntimeException e) {
      throw new InvalidImageException("Ảnh hỏng");
    }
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
    graphics.drawImage(new ImageIcon(scaled).getImage(), transform(orientation, size), null);
    graphics.dispose();
    return result;
  }

  private static AffineTransform transform(int orientation, int n) {
    return switch (orientation) {
      case 2 -> new AffineTransform(-1, 0, 0, 1, n, 0);
      case 3 -> new AffineTransform(-1, 0, 0, -1, n, n);
      case 4 -> new AffineTransform(1, 0, 0, -1, 0, n);
      case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
      case 6 -> new AffineTransform(0, 1, -1, 0, n, 0);
      case 7 -> new AffineTransform(0, -1, -1, 0, n, n);
      case 8 -> new AffineTransform(0, -1, 1, 0, 0, n);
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
