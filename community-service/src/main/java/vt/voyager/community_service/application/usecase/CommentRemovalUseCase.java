package vt.voyager.community_service.application.usecase;

import java.util.List;
import lombok.RequiredArgsConstructor;
import vt.voyager.community_service.domain.aggregate.Comment;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.event.CommentsDeleted;
import vt.voyager.community_service.domain.port.EventPublisherPort;
import vt.voyager.community_service.domain.repository.CommentRepository;
import vt.voyager.community_service.domain.repository.PostRepository;
import vt.voyager.community_service.domain.repository.ReactionRepository;
import vt.voyager.community_service.domain.value.CommentId;

/**
 * Xoá thật một bình luận (gốc thì cả nhánh) và mọi thứ của nó, dùng chung cho người viết, chủ bài và
 * kiểm duyệt viên. Chạy trong giao dịch của người gọi, sau khi người gọi đã khoá dòng bài rồi đọc
 * lại bình luận.
 */
@RequiredArgsConstructor
public class CommentRemovalUseCase {
  private final CommentRepository comments;
  private final PostRepository posts;
  private final ReactionRepository reactions;
  private final PostFilesUseCase files;
  private final EventPublisherPort events;

  public void remove(Post lockedPost, Comment comment) {
    var removed = comments.remove(comment);
    reactions.removeAllOfComments(lockedPost.id(), removed);
    files.removeOfComments(lockedPost.id(), removed);
    if (comment.rootId() != null) {
      // Gốc còn đó: đã kiểm dưới cùng khoá dòng bài.
      var root = comments.find(comment.rootId()).orElseThrow();
      root.countReplies(-removed.size());
      comments.saveCounts(root);
    }
    lockedPost.countComments(-removed.size());
    posts.saveCounts(lockedPost);
    var ids = removed.stream().map(CommentId::value).toList();
    for (int from = 0; from < ids.size(); from += CommentsDeleted.MAX_IDS) {
      events.publish(
          new CommentsDeleted(
              lockedPost.id().value(),
              ids.subList(from, Math.min(from + CommentsDeleted.MAX_IDS, ids.size()))));
    }
  }
}
