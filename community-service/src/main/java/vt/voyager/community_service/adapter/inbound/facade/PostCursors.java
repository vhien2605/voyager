package vt.voyager.community_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.FeedCursor;
import vt.voyager.community_service.domain.value.FeedSection;
import vt.voyager.community_service.domain.value.PostPosition;

/**
 * Con trỏ của các danh sách bài. Trang cá nhân và trang hashtag: base64 của "micro giây:id". Bảng
 * tin thêm chữ đầu của phần ("C:…", "P:…"); "P" trơn là đầu phần PUBLIC. Chỉ nhận đúng chuỗi mà
 * service sinh ra.
 */
@Component
public class PostCursors {
  /** Đầu năm 10000: không giờ đăng thật nào tới đây. */
  private static final long MAX_MICROS = 253_402_300_800_000_000L;

  String of(PostPosition position) {
    return encode(text(position));
  }

  String of(FeedCursor cursor) {
    String section = letter(cursor.section());
    return encode(cursor.after() == null ? section : section + ":" + text(cursor.after()));
  }

  PostPosition position(String cursor) {
    return parse(decode(cursor));
  }

  FeedCursor feed(String cursor) {
    var plain = decode(cursor);
    for (var section : FeedSection.values()) {
      if (section == FeedSection.PUBLIC && plain.equals(letter(section))) {
        return new FeedCursor(section, null);
      }
      if (plain.startsWith(letter(section) + ":")) {
        return new FeedCursor(section, parse(plain.substring(2)));
      }
    }
    throw new InvalidFieldException("cursor");
  }

  private static String letter(FeedSection section) {
    return section.name().substring(0, 1);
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
