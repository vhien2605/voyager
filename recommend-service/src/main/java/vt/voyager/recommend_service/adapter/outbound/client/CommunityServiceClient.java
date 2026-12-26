package vt.voyager.recommend_service.adapter.outbound.client;

import static java.util.Objects.requireNonNull;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import vt.voyager.recommend_service.application.dto.HashtagActivity;
import vt.voyager.recommend_service.application.dto.SourcePost;
import vt.voyager.recommend_service.application.dto.SourcePosts;
import vt.voyager.recommend_service.application.port.outbound.PostSourcePort;
import vt.voyager.recommend_service.domain.aggregate.HashtagCopy;
import vt.voyager.recommend_service.domain.value.PostText;

/** API nội bộ của community-service. Câu trả lời thiếu trường là lỗi: coi là rỗng sẽ xoá nhầm. */
@Component
@RequiredArgsConstructor
public class CommunityServiceClient implements PostSourcePort {
  private static final String BASE = "http://community-service/internal/";

  private record Text(String text, List<String> hashtags) {}

  private record Item(
      UUID id,
      Long version,
      UUID authorId,
      Instant createdAt,
      String visibility,
      Boolean published,
      Boolean broken,
      Boolean shared,
      Integer people,
      Text live,
      Text draft) {}

  private record Items(List<Item> items, UUID next) {}

  private record ActivityRequest(String after, int size) {}

  private record Tag(String tag, Integer people, Double score) {}

  private record Tags(List<Tag> items, String next) {}

  private final RestClient communityService;
  /** Cùng service, chờ lâu hơn. */
  private final RestClient communityActivity;

  @Override
  public List<SourcePost> lookup(List<UUID> ids) {
    var answer =
        communityService
            .post()
            .uri(BASE + "posts/copies")
            .body(Map.of("ids", ids))
            .retrieve()
            .body(Items.class);
    return posts(answer);
  }

  @Override
  public SourcePosts page(UUID after, int limit) {
    String uri = BASE + "posts/copies?limit={limit}";
    var request =
        after == null
            ? communityService.get().uri(uri, limit)
            : communityService.get().uri(uri + "&after={after}", limit, after);
    var answer = request.retrieve().body(Items.class);
    return new SourcePosts(posts(answer), answer.next());
  }

  @Override
  public HashtagActivity activity(String after, int size) {
    var answer =
        communityActivity
            .post()
            .uri(BASE + "hashtags/activity")
            .body(new ActivityRequest(after, size))
            .retrieve()
            .body(Tags.class);
    var tags =
        requireNonNull(requireNonNull(answer).items()).stream()
            .map(
                it ->
                    new HashtagCopy(
                        requireNonNull(it.tag()), it.people(), it.score()))
            .toList();
    return new HashtagActivity(tags, answer.next());
  }

  private static List<SourcePost> posts(Items answer) {
    return requireNonNull(requireNonNull(answer).items()).stream()
        .map(
            it ->
                new SourcePost(
                    requireNonNull(it.id()),
                    it.version(),
                    requireNonNull(it.authorId()),
                    requireNonNull(it.createdAt()),
                    requireNonNull(it.visibility()),
                    it.published(),
                    it.broken(),
                    it.shared(),
                    it.people(),
                    text(requireNonNull(it.live())),
                    it.draft() == null ? null : text(it.draft())))
        .toList();
  }

  private static PostText text(Text text) {
    return new PostText(requireNonNull(text.text()), requireNonNull(text.hashtags()));
  }
}
