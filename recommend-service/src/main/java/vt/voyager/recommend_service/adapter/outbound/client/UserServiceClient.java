package vt.voyager.recommend_service.adapter.outbound.client;

import static java.util.Objects.requireNonNull;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import vt.voyager.recommend_service.application.dto.SourcePeople;
import vt.voyager.recommend_service.application.port.outbound.PersonSourcePort;
import vt.voyager.recommend_service.domain.aggregate.PersonCopy;

/** API nội bộ về bản sao người. Câu trả lời thiếu trường là lỗi: coi là rỗng sẽ xoá nhầm. */
@Component
@RequiredArgsConstructor
public class UserServiceClient implements PersonSourcePort {
  private static final String BASE = "http://user-service/internal/users/copies";

  private record Item(UUID id, String name, String username, Boolean locked) {}

  private record Items(List<Item> items, UUID next) {}

  private final RestClient userService;

  @Override
  public List<PersonCopy> lookup(List<UUID> ids) {
    return people(
        userService.post().uri(BASE).body(Map.of("ids", ids)).retrieve().body(Items.class));
  }

  @Override
  public SourcePeople page(UUID after, int limit) {
    String uri = BASE + "?limit={limit}";
    var request =
        after == null
            ? userService.get().uri(uri, limit)
            : userService.get().uri(uri + "&after={after}", limit, after);
    var answer = request.retrieve().body(Items.class);
    return new SourcePeople(people(answer), answer.next());
  }

  private static List<PersonCopy> people(Items answer) {
    return requireNonNull(requireNonNull(answer).items()).stream()
        .map(
            it ->
                PersonCopy.of(
                    requireNonNull(it.id()),
                    requireNonNull(it.name()),
                    requireNonNull(it.username()),
                    requireNonNull(it.locked())))
        .toList();
  }
}
