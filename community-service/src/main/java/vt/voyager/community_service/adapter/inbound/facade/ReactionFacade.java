package vt.voyager.community_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.ReactionPeopleResponse;
import vt.voyager.community_service.application.dto.ReactionDraft;
import vt.voyager.community_service.application.port.inbound.ReactionPort;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.ReactorCursor;
import vt.voyager.community_service.domain.value.UserId;

@Component
@RequiredArgsConstructor
public class ReactionFacade {
  /** Đầu năm 10000: không giờ thật nào tới đây. */
  private static final long MAX_MICROS = 253_402_300_800_000_000L;

  private final ReactionPort reactions;
  private final TransactionTemplate transactions;

  public PostResponse.Reactions set(UUID me, boolean moderator, UUID postId, String kind) {
    return apply(reactions.check(me, moderator, postId, kind));
  }

  public PostResponse.Reactions remove(UUID me, boolean moderator, UUID postId) {
    return apply(reactions.checkRemoval(me, moderator, postId));
  }

  private PostResponse.Reactions apply(ReactionDraft draft) {
    var state = transactions.execute(status -> reactions.apply(draft));
    return PostResponses.reactions(state.counts(), state.mine());
  }

  /** Không mở giao dịch: chỉ đọc, và có hỏi user-service. */
  public ReactionPeopleResponse people(
      UUID me, boolean moderator, UUID postId, String kind, String cursor, Integer size) {
    var page =
        reactions.people(
            me, moderator, postId, kind, cursor == null ? null : decode(cursor), size);
    var numbers = PostResponses.reactions(page.counts(), null);
    return new ReactionPeopleResponse(
        numbers.total(),
        numbers.counts(),
        page.items().stream()
            .map(
                it ->
                    new ReactionPeopleResponse.Item(
                        MessageFacade.person(it.person()), it.kind().name()))
            .toList(),
        page.next() == null ? null : encode(page.next()));
  }

  // Con trỏ trang: base64 của "micro giây:userId". Chỉ nhận đúng chuỗi mà encode sinh ra.
  private static String encode(ReactorCursor cursor) {
    long micros = ChronoUnit.MICROS.between(Instant.EPOCH, cursor.at());
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString(
            (micros + ":" + cursor.user().value()).getBytes(StandardCharsets.US_ASCII));
  }

  private static ReactorCursor decode(String text) {
    try {
      var parts =
          new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII).split(":", 2);
      if (parts.length == 2) {
        long micros = Long.parseLong(parts[0]);
        if (micros >= 0 && micros < MAX_MICROS) {
          var cursor =
              new ReactorCursor(
                  Instant.EPOCH.plus(micros, ChronoUnit.MICROS),
                  new UserId(UUID.fromString(parts[1])));
          if (encode(cursor).equals(text)) {
            return cursor;
          }
        }
      }
    } catch (IllegalArgumentException e) {
      // Base64, số hoặc UUID sai dạng: rơi xuống lỗi chung.
    }
    throw new InvalidFieldException("cursor");
  }
}
