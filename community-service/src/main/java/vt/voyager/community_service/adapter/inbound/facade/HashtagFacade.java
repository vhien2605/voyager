package vt.voyager.community_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.HashtagPostsRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostPageResponse;
import vt.voyager.community_service.application.port.inbound.HashtagPort;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.PostPosition;

/** Không mở giao dịch: chỉ đọc, và có hỏi user-service. */
@Component
@RequiredArgsConstructor
public class HashtagFacade {
  /** Đầu năm 10000: không giờ đăng thật nào tới đây. */
  private static final long MAX_MICROS = 253_402_300_800_000_000L;

  private final HashtagPort hashtags;
  private final PostResponses responses;

  public PostPageResponse posts(UUID me, HashtagPostsRequest request) {
    var page =
        hashtags.posts(
            me,
            request.tag(),
            request.cursor() == null ? null : position(request.cursor()),
            request.size());
    return new PostPageResponse(
        responses.of(page.items()), page.next() == null ? null : encode(page.next()));
  }

  // Con trỏ: base64 của "micro giây:id", chỉ nhận đúng chuỗi mà service sinh ra.
  private static String encode(PostPosition position) {
    var plain =
        ChronoUnit.MICROS.between(Instant.EPOCH, position.createdAt()) + ":" + position.postId();
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(plain.getBytes(StandardCharsets.US_ASCII));
  }

  private static PostPosition position(String text) {
    try {
      var plain = new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII);
      var parts = plain.split(":", 2);
      long micros = Long.parseLong(parts[0]);
      if (parts.length == 2 && micros >= 0 && micros < MAX_MICROS) {
        var position =
            new PostPosition(
                Instant.EPOCH.plus(micros, ChronoUnit.MICROS), UUID.fromString(parts[1]));
        if (encode(position).equals(text)) {
          return position;
        }
      }
    } catch (IllegalArgumentException e) {
      // Không phải base64, số hoặc UUID: rơi xuống lỗi chung.
    }
    throw new InvalidFieldException("cursor");
  }
}
