package vt.voyager.place_service.application.dto;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Dòng cuối của trang trước theo khoá xếp. {@code key} là điểm hữu ích hoặc mức, tuỳ cách xếp;
 * {@code NEWEST} không dùng.
 */
public record ReviewCursor(ReviewSort sort, int key, Instant sortedAt, UUID id) {

  public String encode() {
    var text = sort + "|" + key + "|" + sortedAt + "|" + id;
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(text.getBytes(StandardCharsets.UTF_8));
  }

  /** Rỗng khi chuỗi không phải con trỏ do {@link #encode} tạo. */
  public static Optional<ReviewCursor> decode(String text) {
    try {
      var parts =
          new String(Base64.getUrlDecoder().decode(text), StandardCharsets.UTF_8).split("\\|");
      if (parts.length != 4) {
        return Optional.empty();
      }
      return Optional.of(
          new ReviewCursor(
              ReviewSort.valueOf(parts[0]),
              Integer.parseInt(parts[1]),
              Instant.parse(parts[2]),
              UUID.fromString(parts[3])));
    } catch (IllegalArgumentException | java.time.format.DateTimeParseException e) {
      return Optional.empty();
    }
  }
}
