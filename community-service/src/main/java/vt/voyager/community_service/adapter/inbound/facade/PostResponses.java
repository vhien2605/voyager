package vt.voyager.community_service.adapter.inbound.facade;

import vt.voyager.community_service.domain.value.Person;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PersonResponse;
import java.util.LinkedHashMap;
import java.util.List;
import org.springframework.stereotype.Component;
import vt.voyager.community_service.adapter.inbound.restful.dto.response.PostResponse;
import vt.voyager.community_service.application.dto.PostView;
import vt.voyager.community_service.domain.value.ReactionCounts;
import vt.voyager.community_service.domain.value.ReactionKind;
import lombok.RequiredArgsConstructor;

/** Đổi {@link PostView} thành JSON; mọi facade trả bài đều đi qua đây. */
@Component
@RequiredArgsConstructor
public class PostResponses {
  private final MediaLinks links;

  public PostResponse of(PostView view) {
    var post = view.post();
    var shared = view.sharedPost();
    return new PostResponse(
        post.id().value(),
        person(view.author()),
        post.text(),
        post.visibility().name(),
        post.createdAt(),
        post.editedAt(),
        post.version(),
        post.commentsOpen(),
        post.commentCount(),
        post.shareCount(),
        reactions(view),
        view.attachments().stream().map(links::postFile).toList(),
        view.mentions().stream()
            .map(
                it ->
                    new PostResponse.Mention(
                        it.number(),
                        it.person() == null ? null : person(it.person())))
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

  /** Chỗ duy nhất dựng {@link PersonResponse}. */
  static PersonResponse person(Person it) {
    return new PersonResponse(
        it.userId().value(),
        it.username(),
        it.displayName(),
        new PersonResponse.AvatarResponse(it.url512(), it.url128()));
  }
}
