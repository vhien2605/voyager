package vt.voyager.community_service.application.usecase;

import java.util.HashSet;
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

  /**
   * Ngoài giao dịch; {@code saved} rỗng khi đăng mới, {@code commenters} là người được hỏi đã có
   * bình luận đang hiện ở bài.
   */
  public MarkedText prepare(
      Viewer author,
      List<Mention> saved,
      String text,
      List<MentionInput> requested,
      Set<UserId> commenters) {
    var inThePost = new HashSet<>(commenters);
    inThePost.add(author.user());
    var marked = mentions.prepare(author, text, saved, requested, inThePost);
    // Quá 30 thẻ: 400 trước khi mở giao dịch.
    Hashtags.of(marked.text());
    return marked;
  }

  /** Ai sẽ được báo, chốt lúc bấm Đăng hoặc Lưu; {@code live} là bài như khi đã hiện. */
  public Set<UserId> toNotify(Viewer author, Post live, Set<UserId> added) {
    return Mentions.toNotify(live, author, added);
  }

  /** Trong giao dịch cho bài hoặc bản sửa hiện ra. */
  public void announce(Post post, List<UserId> notified) {
    if (!notified.isEmpty()) {
      events.publish(
          new PostMentioned(
              post.id().value(),
              null,
              post.authorId().value(),
              notified.stream().map(UserId::value).toList()));
    }
  }
}
