package vt.voyager.community_service.domain.value;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import vt.voyager.community_service.domain.aggregate.Post;

/** Ai được chuông báo về một bình luận mới, và vì việc gì. */
public final class CommentNotices {
  private CommentNotices() {}

  /**
   * Mỗi người một thông báo: nhắc tên trước, rồi trả lời, rồi bình luận. Không báo người viết, người
   * đang chặn nhau với người viết, người bị khoá, người không xem được bài hay nhánh đó.
   *
   * @param authorCircle Circle của người đăng bài
   * @param rootWriter người viết bình luận gốc; trống khi bình luận mới là gốc
   * @param answered người được bấm Trả lời; trống khi bình luận mới là gốc
   * @param circles Circle của từng người có thể được báo
   * @param present những người trong số đó không bị khoá
   */
  public static Map<UserId, NoticeReason> of(
      Post post,
      Viewer actor,
      Circle authorCircle,
      UserId rootWriter,
      UserId answered,
      Set<UserId> mentioned,
      Map<UserId, Circle> circles,
      Set<UserId> present) {
    var reasons = new LinkedHashMap<UserId, NoticeReason>();
    mentioned.forEach(it -> reasons.putIfAbsent(it, NoticeReason.MENTION));
    if (rootWriter != null) {
      reasons.putIfAbsent(rootWriter, NoticeReason.REPLY);
      reasons.putIfAbsent(answered, NoticeReason.REPLY);
    }
    reasons.putIfAbsent(post.authorId(), NoticeReason.COMMENT);
    reasons.keySet().removeIf(it -> !told(it, post, actor, authorCircle, rootWriter, circles, present));
    return reasons;
  }

  /**
   * Trong những người mới được nhắc khi sửa bình luận, ai được báo: cùng điều kiện như bình luận mới.
   */
  public static Set<UserId> mentioned(
      Post post,
      Viewer actor,
      Circle authorCircle,
      UserId rootWriter,
      Set<UserId> added,
      Map<UserId, Circle> circles,
      Set<UserId> present) {
    var people = new LinkedHashSet<>(added);
    people.removeIf(it -> !told(it, post, actor, authorCircle, rootWriter, circles, present));
    return people;
  }

  /**
   * Người viết bình luận có được báo về cảm xúc của {@code actor} không: cùng điều kiện như bình
   * luận mới.
   */
  public static boolean reaches(
      UserId writer,
      Post post,
      Viewer actor,
      Circle authorCircle,
      UserId rootWriter,
      Circle writerCircle) {
    return told(
        writer,
        post,
        actor,
        authorCircle,
        rootWriter,
        Map.of(writer, writerCircle),
        Set.of(writer));
  }

  private static boolean told(
      UserId it,
      Post post,
      Viewer actor,
      Circle authorCircle,
      UserId rootWriter,
      Map<UserId, Circle> circles,
      Set<UserId> present) {
    if (it.equals(actor.user())
        || actor.circle().blocked().contains(it)
        || !present.contains(it)) {
      return false;
    }
    var recipient = new Viewer(it, circles.get(it), false);
    return recipient.access(post, true, false) != Access.NONE
        && CommentVisibility.of(recipient, post, authorCircle, false)
            .shows(actor.user(), rootWriter);
  }
}
