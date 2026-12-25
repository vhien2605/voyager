package vt.voyager.community_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.FeedResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostPageResponse;
import vt.voyager.community_service.application.port.inbound.FeedPort;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.FeedCursor;
import vt.voyager.community_service.domain.value.FeedSection;
import vt.voyager.community_service.domain.value.PostPosition;

/** Không mở giao dịch: chỉ đọc, và có hỏi user-service. */
@Component
@RequiredArgsConstructor
public class FeedFacade {
  /** Đầu năm 10000: không giờ đăng thật nào tới đây. */
  private static final long MAX_MICROS = 253_402_300_800_000_000L;

  private final FeedPort feed;
  private final PostResponses responses;

  public FeedResponse feed(UUID me, String cursor, Integer size) {
    var page = feed.feed(me, cursor == null ? null : feedCursor(cursor), size);
    return new FeedResponse(
        page.section().name(),
        responses.of(page.items()),
        page.next() == null ? null : encode(page.next()),
        page.emptyCircle());
  }

  public PostPageResponse ofAuthor(UUID me, UUID authorId, String cursor, Integer size) {
    var page = feed.ofAuthor(me, authorId, cursor == null ? null : position(cursor), size);
    return new PostPageResponse(
        responses.of(page.items()), page.next() == null ? null : encode(text(page.next())));
  }

  // Con trỏ bảng tin: base64 của "C:micro giây:id" hoặc "P:micro giây:id"; "P" là đầu phần PUBLIC.
  // Con trỏ trang cá nhân không có chữ đầu. Chỉ nhận đúng chuỗi mà service sinh ra.
  private static String encode(FeedCursor cursor) {
    String section = cursor.section().name().substring(0, 1);
    return encode(cursor.after() == null ? section : section + ":" + text(cursor.after()));
  }

  private static FeedCursor feedCursor(String text) {
    var plain = decode(text);
    for (var section : FeedSection.values()) {
      var letter = section.name().substring(0, 1);
      if (section == FeedSection.PUBLIC && plain.equals(letter)) {
        return new FeedCursor(section, null);
      }
      if (plain.startsWith(letter + ":")) {
        return new FeedCursor(section, parse(plain.substring(2)));
      }
    }
    throw new InvalidFieldException("cursor");
  }

  private static PostPosition position(String text) {
    return parse(decode(text));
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

  private static String decode(String text) {
    try {
      var plain = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII);
      if (encode(plain).equals(text)) {
        return plain;
      }
    } catch (IllegalArgumentException e) {
      // Không phải base64.
    }
    throw new InvalidFieldException("cursor");
  }
}
