package vt.voyager.community_service.adapter.inbound.facade;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.CreatePostRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.request.EditPostRequest;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;
import vt.voyager.community_service.application.dto.MentionInput;
import vt.voyager.community_service.application.dto.NewPost;
import vt.voyager.community_service.application.dto.PostChange;
import vt.voyager.community_service.application.port.inbound.PostWritePort;

@Component
@RequiredArgsConstructor
public class PostWriteFacade {
  private final PostWritePort posts;
  private final TransactionTemplate transactions;
  private final PostResponses responses;

  public record Created(PostResponse post, boolean created) {}

  public Created create(UUID me, boolean moderator, CreatePostRequest request) {
    var write =
        posts.prepareCreate(
            me,
            moderator,
            new NewPost(
                request.clientPostId(),
                request.text(),
                request.visibility(),
                request.sharedPostId(),
                request.attachmentIds(),
                mentions(request.mentions())));
    var written = write;
    if (!write.stored()) {
      written = transactions.execute(status -> posts.create(write));
    }
    return new Created(responses.of(posts.view(written)), !written.stored());
  }

  public PostResponse edit(UUID me, boolean moderator, UUID postId, EditPostRequest request) {
    var edit =
        posts.prepareEdit(
            me,
            moderator,
            postId,
            new PostChange(
                request.version(),
                request.text(),
                request.visibility(),
                request.attachmentIds(),
                mentions(request.mentions())));
    var edited = transactions.execute(status -> posts.edit(edit, request.version()));
    return responses.of(posts.view(edited));
  }

  public void delete(UUID me, boolean moderator, UUID postId) {
    posts.authorizeDelete(me, moderator, postId);
    transactions.executeWithoutResult(status -> posts.delete(postId));
  }

  private static List<MentionInput> mentions(List<CreatePostRequest.Mention> mentions) {
    return mentions == null
        ? null
        // Phần tử null đi tiếp để bị từ chối 400 cùng các mục hỏng khác.
        : mentions.stream()
            .map(it -> it == null ? null : new MentionInput(it.number(), it.userId()))
            .toList();
  }

  public void removeOldSends() {
    transactions.executeWithoutResult(status -> posts.removeOldSends());
  }
}
