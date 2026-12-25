package vt.voyager.community_service.adapter.inbound.facade;

import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;
import vt.voyager.community_service.application.dto.AttachmentView;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;

/** Đổi {@link PostView} thành JSON; mọi facade trả bài đều đi qua đây. */
@Component
public class PostResponses {

  public PostResponse of(PostView view) {
    var post = view.post();
    var shared = view.sharedPost();
    return new PostResponse(
        post.id().value(),
        MessageFacade.person(view.author()),
        post.text(),
        post.visibility().name(),
        post.createdAt(),
        post.editedAt(),
        post.version(),
        post.commentsOpen(),
        post.commentCount(),
        post.shareCount(),
        reactions(view),
        view.attachments().stream().map(PostResponses::file).toList(),
        view.mentions().stream()
            .map(
                it ->
                    new PostResponse.Mention(
                        it.number(),
                        it.person() == null ? null : MessageFacade.person(it.person())))
            .toList(),
        shared == null
            ? null
            : new PostResponse.SharedPost(
                shared.available(), shared.post() == null ? null : of(shared.post())),
        view.readOnly());
  }

  public List<PostResponse> of(List<PostView> views) {
    return views.stream().map(this::of).toList();
  }

  private static PostResponse.Reactions reactions(PostView view) {
    return reactions(view.post().reactions(), view.myReaction());
  }

  static PostResponse.Reactions reactions(ReactionCounts totals, ReactionKind mine) {
    var counts = new LinkedHashMap<String, Integer>();
    for (var kind : ReactionKind.values()) {
      counts.put(kind.name(), totals.of(kind));
    }
    return new PostResponse.Reactions(totals.total(), counts, mine == null ? null : mine.name());
  }

  /** Link ký và cỡ ảnh do story ảnh, video điền. */
  private static PostResponse.File file(AttachmentView it) {
    return new PostResponse.File(
        it.id(),
        it.kind().name(),
        it.status().name(),
        it.width(),
        it.height(),
        it.durationMs(),
        it.error() == null ? null : it.error().name(),
        null,
        null,
        null);
  }
}
