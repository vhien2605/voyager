package vt.voyager.community_service.application.usecase;

import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.event.CommentsDeleted;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.value.CommentId;

/**
 * Xoá thật một bình luận cùng các câu trả lời, dùng chung cho người viết, chủ bài và kiểm duyệt
 * viên. Chạy trong giao dịch của người gọi, sau khi đã khoá dòng bài rồi đọc bình luận.
 */
@RequiredArgsConstructor
public class CommentRemovalUseCase {
  private final CommentRepository comments;
  private final PostRepository posts;
  private final EventPublisherPort events;

  public void remove(Post lockedPost, Comment comment) {
    var ids = comments.remove(comment).stream().map(CommentId::value).toList();
    if (comment.rootId() != null) {
      // Gốc còn đó: đọc dưới cùng khoá dòng bài.
      var root = comments.find(comment.rootId()).orElseThrow();
      root.countReplies(-ids.size());
      comments.saveCounts(root);
    }
    lockedPost.countComments(-ids.size());
    posts.saveCounts(lockedPost);
    for (int from = 0; from < ids.size(); from += CommentsDeleted.MAX_IDS) {
      events.publish(
          new CommentsDeleted(
              comment.postId().value(),
              ids.subList(from, Math.min(from + CommentsDeleted.MAX_IDS, ids.size()))));
    }
  }
}
