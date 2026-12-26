package vt.voyager.community_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.FeedCursor;
import vt.voyager.community_service.domain.value.PostPosition;

/**
 * Con trỏ của các danh sách bài. Trang cá nhân và trang hashtag: base64 của "micro giây:id". Bảng
 * tin: "F|lần mở|nhóm|vị trí người quen|số mã đề xuất đã đọc|vị trí phần nối|lượt", "-" là chưa có.
 * Chỉ nhận đúng chuỗi mà service sinh ra.
 */
@Component
public class PostCursors {
  /** Đầu năm 10000: không giờ đăng thật nào tới đây. */
  private static final long MAX_MICROS = 253_402_300_800_000_000L;

  private static final String NONE = "-";
  /** Danh sách đề xuất chụp nhiều nhất từng này mã. */
  private static final int MAX_LISTED = 500;

  String of(PostPosition position) {
    return encode(text(position));
  }

  String of(FeedCursor cursor) {
    return encode(text(cursor));
  }

  PostPosition position(String cursor) {
    return parse(decode(cursor));
  }

  FeedCursor feed(String cursor) {
    var plain = decode(cursor);
    var parts = plain.split("\\|", -1);
    if (parts.length == 7) {
      try {
        var read =
            new FeedCursor(
                parts[1].equals(NONE) ? null : UUID.fromString(parts[1]),
                Integer.parseInt(parts[2]),
                parts[3].equals(NONE) ? null : parse(parts[3]),
                Integer.parseInt(parts[4]),
                parts[5].equals(NONE) ? null : parse(parts[5]),
                parts[6].equals("A"));
        if (read.group() >= 0
            && read.group() <= 2
            && read.listed() >= 0
            && read.listed() <= MAX_LISTED
            && text(read).equals(plain)) {
          return read;
        }
      } catch (IllegalArgumentException e) {
        // Số hoặc UUID sai dạng: rơi xuống lỗi chung.
      }
    }
    throw new InvalidFieldException("cursor");
  }

  private static String text(FeedCursor cursor) {
    return String.join(
        "|",
        "F",
        cursor.opening() == null ? NONE : cursor.opening().toString(),
        Integer.toString(cursor.group()),
        cursor.acquaintance() == null ? NONE : text(cursor.acquaintance()),
        Integer.toString(cursor.listed()),
        cursor.rest() == null ? NONE : text(cursor.rest()),
        cursor.acquaintanceTurn() ? "A" : "R");
  }

  private static String text(PostPosition position) {
    return ChronoUnit.MICROS.between(Instant.EPOCH, position.createdAt()) + ":" + position.postId();
  }

  private static PostPosition parse(String plain) {
    var parts = plain.split(":", 2);
    try {
      long micros = Long.parseLong(parts[0]);
      if (parts.length == 2 && micros >= 0 && micros < MAX_MICROS) {
        var position =
            new PostPosition(
                Instant.EPOCH.plus(micros, ChronoUnit.MICROS), UUID.fromString(parts[1]));
        if (text(position).equals(plain)) {
          return position;
        }
      }
    } catch (IllegalArgumentException e) {
      // Số hoặc UUID sai dạng: rơi xuống lỗi chung.
    }
    throw new InvalidFieldException("cursor");
  }

  private static String encode(String plain) {
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(plain.getBytes(StandardCharsets.US_ASCII));
  }

  private static String decode(String cursor) {
    try {
      var plain = new String(Base64.getUrlDecoder().decode(cursor), StandardCharsets.US_ASCII);
      if (encode(plain).equals(cursor)) {
        return plain;
      }
    } catch (IllegalArgumentException e) {
      // Không phải base64.
    }
    throw new InvalidFieldException("cursor");
  }
}
