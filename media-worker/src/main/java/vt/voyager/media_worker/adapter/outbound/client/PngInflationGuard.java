package vt.voyager.media_worker.adapter.outbound.client;

import java.nio.ByteBuffer;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;
import vt.voyager.media_worker.domain.exception.InvalidImageException;

/**
 * Chunk nén của PNG được ImageIO và metadata-extractor bung trọn vào bộ nhớ, và cả hai không có
 * tuỳ chọn giới hạn; nên đo trước bằng bộ đệm cố định.
 */
final class PngInflationGuard {
  private static final long SIGNATURE = 0x89504E470D0A1A0AL;
  // Hồ sơ màu ICC lớn nhất thường vài MiB.
  private static final long MAX_INFLATED = 8 * 1024 * 1024;

  private PngInflationGuard() {}

  static void check(byte[] file) {
    ByteBuffer data = ByteBuffer.wrap(file);
    if (data.remaining() < 8 || data.getLong() != SIGNATURE) {
      return;
    }
    long total = 0;
    while (data.remaining() >= 8) {
      int length = data.getInt();
      int type = data.getInt();
      if (length < 0 || length > data.remaining()) {
        return; // chunk cụt: để bộ giải mã từ chối
      }
      int start = data.position();
      int zlib = zlibStart(file, type, start, start + length);
      if (zlib >= 0) {
        total += inflatedSize(file, zlib, start + length - zlib, MAX_INFLATED - total);
        if (total > MAX_INFLATED) {
          throw new InvalidImageException("Metadata nén quá lớn");
        }
      }
      data.position(start + length + Math.min(4, data.limit() - start - length));
    }
  }

  /** Vị trí luồng zlib trong chunk, -1 nếu chunk không nén. */
  private static int zlibStart(byte[] file, int type, int start, int end) {
    int at =
        switch (type) {
          case 0x7A545874, 0x69434350 -> afterZero(file, start, end) + 1; // zTXt, iCCP
          case 0x69545874 -> { // iTXt
            int flag = afterZero(file, start, end);
            yield flag < end && file[flag] == 1
                ? afterZero(file, afterZero(file, flag + 2, end), end)
                : end;
          }
          default -> end;
        };
    return at < end ? at : -1;
  }

  private static int afterZero(byte[] file, int from, int end) {
    int at = from;
    while (at < end && file[at] != 0) {
      at++;
    }
    return Math.min(at + 1, end);
  }

  /** Dừng ngay khi vượt {@code limit}. */
  private static long inflatedSize(byte[] file, int offset, int length, long limit) {
    var inflater = new Inflater();
    try {
      inflater.setInput(file, offset, length);
      byte[] buffer = new byte[8192];
      long size = 0;
      int read;
      while (size <= limit && (read = inflater.inflate(buffer)) > 0) {
        size += read;
      }
      return size;
    } catch (DataFormatException e) {
      return inflater.getBytesWritten(); // hỏng giữa chừng: chỉ tính phần đã bung được
    } finally {
      inflater.end();
    }
  }
}
