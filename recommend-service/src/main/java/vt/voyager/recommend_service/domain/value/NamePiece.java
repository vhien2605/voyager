package vt.voyager.recommend_service.domain.value;

import java.nio.charset.StandardCharsets;
import vt.voyager.recommend_service.domain.exception.InvalidFieldException;

/**
 * Mẩu chữ để tìm người, user-service đã bỏ @ ở đầu và bỏ dấu bằng đúng hàm của câu SQL. Giữ nguyên
 * từng ký tự: bỏ thêm khoảng trắng hay dấu ở đây là cho kết quả khác câu đó.
 */
public record NamePiece(String value) {
  private static final int MIN = 2;
  private static final int MAX = 100;

  public NamePiece {
    int length = value == null ? 0 : value.codePointCount(0, value.length());
    if (length < MIN
        || length > MAX
        || value.indexOf('\0') >= 0
        // Nửa cặp surrogate không mã hoá được sang UTF-8.
        || !StandardCharsets.UTF_8.newEncoder().canEncode(value)) {
      // Không đưa mẩu tên vào lỗi.
      throw new InvalidFieldException("text");
    }
  }

  public static NamePiece of(String text) {
    return new NamePiece(text);
  }
}
