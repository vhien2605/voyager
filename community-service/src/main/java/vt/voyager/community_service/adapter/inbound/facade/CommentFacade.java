package vt.voyager.community_service.adapter.inbound.facade;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.CreatePostRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.CommentPageResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.CommentResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.CommentThreadResponse;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;
import vt.voyager.community_service.application.dto.CommentPage;
import vt.voyager.community_service.application.dto.CommentView;
import vt.voyager.community_service.application.dto.MentionInput;
import vt.voyager.community_service.application.dto.SentComment;
import vt.voyager.community_service.application.port.inbound.CommentPort;
import vt.voyager.community_service.domain.exception.InvalidFieldException;
import vt.voyager.community_service.domain.value.CommentCursor;
import vt.voyager.community_service.domain.value.ReactionKind;

/** Quyền và giới hạn được hỏi trước, rồi mới mở giao dịch để ghi. */
@Component
@RequiredArgsConstructor
public class CommentFacade {
  /** Năm 2286; lớn hơn thì không phải giờ do {@link #encode} sinh ra. */
  private static final long MAX_MICROS = 10_000_000_000_000_000L;

  private final CommentPort comments;
  private final TransactionTemplate transactions;
  private final MediaLinks links;

  public record Sent(CommentResponse comment, boolean created) {}

  public Sent create(
      UUID me,
      UUID post,
      UUID clientCommentId,
      UUID replyToId,
      String text,
      UUID attachmentId,
      List<CreatePostRequest.Mention> mentions) {
    var check =
        comments.check(
            me, post, clientCommentId, replyToId, text, attachmentId, inputs(mentions));
    var sent =
        check.stored() != null
            ? new SentComment(check.stored(), false)
            : transactions.execute(status -> comments.store(check.draft()));
    return new Sent(response(comments.own(check.viewer(), sent.comment())), sent.created());
  }

  public CommentPageResponse roots(
      UUID me, boolean moderator, UUID post, String cursor, Integer size) {
    return page(comments.roots(me, moderator, post, decode(cursor), size));
  }

  public CommentPageResponse replies(
      UUID me, boolean moderator, UUID root, String cursor, Integer size) {
    return page(comments.replies(me, moderator, root, decode(cursor), size));
  }

  public CommentThreadResponse get(UUID me, boolean moderator, UUID comment) {
    var thread = comments.get(me, moderator, comment);
    return new CommentThreadResponse(
        response(thread.comment()), thread.root() == null ? null : response(thread.root()));
  }

  public CommentResponse edit(
      UUID me,
      UUID comment,
      long version,
      String text,
      UUID attachmentId,
      List<CreatePostRequest.Mention> mentions) {
    var change = comments.checkEdit(me, comment, text, attachmentId, inputs(mentions));
    var saved = transactions.execute(status -> comments.edit(change, version));
    return response(comments.own(change.viewer(), saved));
  }

  public void remove(UUID me, UUID comment) {
    var change = comments.checkRemove(me, comment);
    transactions.executeWithoutResult(status -> comments.remove(change));
  }

  public void setCommenting(UUID me, boolean moderator, UUID post, boolean open) {
    var author = comments.checkCommenting(me, moderator, post);
    transactions.executeWithoutResult(status -> comments.setCommenting(author, post, open));
  }

  private static List<MentionInput> inputs(List<CreatePostRequest.Mention> mentions) {
    return mentions == null
        ? null
        // Phần tử null đi tiếp để bị từ chối 400 cùng các mục hỏng khác.
        : mentions.stream()
            .map(it -> it == null ? null : new MentionInput(it.number(), it.userId()))
            .toList();
  }

  private CommentPageResponse page(CommentPage page) {
    return new CommentPageResponse(
        page.items().stream().map(this::response).toList(),
        page.next() == null ? null : encode(page.next()));
  }

  private CommentResponse response(CommentView view) {
    var comment = view.comment();
    var counts = new LinkedHashMap<String, Integer>();
    for (var kind : ReactionKind.values()) {
      counts.put(kind.name(), comment.reactions().of(kind));
    }
    var mine = view.myReaction();
    return new CommentResponse(
        comment.id().value(),
        comment.postId().value(),
        comment.rootId() == null ? null : comment.rootId().value(),
        PostResponses.person(view.author()),
        comment.text(),
        comment.createdAt(),
        comment.editedAt(),
        comment.version(),
        comment.replyCount(),
        new PostResponse.Reactions(
            comment.reactions().total(), counts, mine == null ? null : mine.name()),
        view.attachment() == null ? null : links.postFile(view.attachment()),
        view.mentions().stream()
            .map(
                it ->
                    new PostResponse.Mention(
                        it.number(),
                        it.person() == null ? null : PostResponses.person(it.person())))
            .toList());
  }

  // Con trỏ trang: base64 của "micro giây:id". Chỉ nhận đúng chuỗi mà encode sinh ra.
  private static String encode(CommentCursor cursor) {
    long micros = ChronoUnit.MICROS.between(Instant.EPOCH, cursor.createdAt());
    return Base64.getUrlEncoder()
        .withoutPadding()
        .encodeToString((micros + ":" + cursor.commentId()).getBytes(StandardCharsets.US_ASCII));
  }

  private static CommentCursor decode(String text) {
    if (text == null) {
      return null;
    }
    try {
      var parts =
          new String(Base64.getUrlDecoder().decode(text), StandardCharsets.US_ASCII).split(":", 2);
      long micros = Long.parseLong(parts[0]);
      if (parts.length == 2 && micros >= 0 && micros < MAX_MICROS) {
        var cursor =
            new CommentCursor(
                Instant.EPOCH.plus(micros, ChronoUnit.MICROS), UUID.fromString(parts[1]));
        if (encode(cursor).equals(text)) {
          return cursor;
        }
      }
    } catch (IllegalArgumentException e) {
      // Base64, số hoặc UUID sai dạng: rơi xuống lỗi chung.
    }
    throw new InvalidFieldException("cursor");
  }
}
