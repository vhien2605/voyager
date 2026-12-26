package vt.voyager.community_service.adapter.inbound.facade;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.VisibilityRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;
import vt.voyager.community_service.application.port.inbound.PublishingPort;
import vt.voyager.community_service.domain.value.PostVisibility;

@Slf4j
@Component
@RequiredArgsConstructor
public class PublishingFacade {
  private final PublishingPort publishing;
  private final TransactionTemplate transactions;
  private final PostResponses responses;

  public void answer(UUID postId, long version, boolean indexed) {
    transactions.executeWithoutResult(status -> publishing.answer(postId, version, indexed));
  }

  /** Vòng quét: mỗi lượt quá hạn một giao dịch, lượt lỗi không chặn lượt khác. */
  public void sweep() {
    try {
      for (var turn : publishing.overdue()) {
        try {
          answer(turn.postId(), turn.version(), false);
        } catch (RuntimeException e) {
          log.warn("Chưa huỷ được một bài quá hạn: {}", e.getClass().getSimpleName());
        }
      }
    } catch (RuntimeException e) {
      // Database chưa trả lời: vòng sau làm lại, không ghi lỗi mỗi 2 giây.
      log.warn("Chưa quét được bài quá hạn: {}", e.getClass().getSimpleName());
    }
  }

  public PostResponse retry(UUID me, boolean moderator, UUID postId) {
    var author = publishing.authorizeOwn(me, moderator, postId);
    var post = transactions.execute(status -> publishing.retry(author, postId));
    return responses.of(publishing.view(author, post));
  }

  public void discard(UUID me, boolean moderator, UUID postId) {
    publishing.authorizeOwn(me, moderator, postId);
    transactions.executeWithoutResult(status -> publishing.discard(postId));
  }

  public PostResponse narrow(
      UUID me, boolean moderator, UUID postId, VisibilityRequest request) {
    var author = publishing.authorizeNarrowing(me, moderator, postId);
    var visibility = PostVisibility.of(request.visibility());
    var post = transactions.execute(status -> publishing.narrow(author, postId, visibility));
    return responses.of(publishing.view(author, post));
  }

  public void cleanUp() {
    for (var postId : publishing.expired()) {
      transactions.executeWithoutResult(status -> publishing.drop(postId));
    }
  }
}
