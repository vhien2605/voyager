package vt.voyager.community_service.application.usecase;

import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.application.dto.MentionInput;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.event.PostMentioned;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.value.Hashtags;
import vt.voyager.community_service.domain.value.MarkedText;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.Mentions;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/**
 * Phần nhắc tên và thẻ của việc đăng, sửa bài; {@code PostRepository} ghi chúng cùng chữ (lúc đã
 * khoá người đăng hoặc dòng bài).
 */
@RequiredArgsConstructor
public class PostTagsUseCase {
  private final MentionUseCase mentions;
  private final EventPublisherPort events;

  /** Ngoài giao dịch; {@code saved} rỗng khi đăng mới. */
  public MarkedText prepare(
      Viewer author, List<Mention> saved, String text, List<MentionInput> requested) {
    // Người có bình luận đang hiện được thêm vào đây khi có bình luận.
    var marked = mentions.prepare(author, text, saved, requested, Set.of(author.user()));
    // Quá 30 thẻ: 400 trước khi mở giao dịch.
    Hashtags.of(marked.text());
    return marked;
  }

  /** Trong giao dịch ghi bài. */
  public void announce(Viewer author, Post post, Set<UserId> added) {
    var notified = Mentions.toNotify(post, author, added);
    if (!notified.isEmpty()) {
      events.publish(
          new PostMentioned(
              post.id().value(),
              null,
              author.user().value(),
              notified.stream().map(UserId::value).toList()));
    }
  }
}
