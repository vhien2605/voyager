package vt.voyager.trip_service.adapter.outbound.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.web.client.RestClient;
import vt.voyager.trip_service.domain.port.UserDirectory;
import vt.voyager.trip_service.domain.value.Person;

/**
 * {@code GET /internal/users/summaries?ids=} của user-service (ADR-034). Lỗi thì trả map rỗng:
 * thành viên hiện không tên, Trip vẫn đọc được (FR-016).
 */
public class HttpUserDirectory implements UserDirectory {
  private static final Logger LOG = LoggerFactory.getLogger(HttpUserDirectory.class);

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Avatar(String url512, String url128) {}

  @JsonIgnoreProperties(ignoreUnknown = true)
  record Summary(UUID userId, String username, String displayName, Avatar avatar) {}

  private final RestClient http;
  private final String baseUrl;

  public HttpUserDirectory(RestClient http, String baseUrl) {
    this.http = http;
    this.baseUrl = baseUrl;
  }

  @Override
  public Map<UUID, Person> summaries(Set<UUID> ids) {
    if (ids.isEmpty()) {
      return Map.of();
    }
    String joined = ids.stream().map(UUID::toString).sorted().collect(Collectors.joining(","));
    try {
      List<Summary> list =
          http.get()
              .uri(baseUrl + "/internal/users/summaries?ids={ids}", joined)
              .retrieve()
              .body(new ParameterizedTypeReference<List<Summary>>() {});
      var people = new HashMap<UUID, Person>();
      if (list != null) {
        for (Summary s : list) {
          if (s != null && s.userId() != null) {
            people.put(
                s.userId(),
                new Person(
                    s.userId(),
                    s.username(),
                    s.displayName(),
                    s.avatar() == null ? null : s.avatar().url128()));
          }
        }
      }
      return people;
    } catch (RuntimeException e) {
      LOG.warn("Không đọc được tên từ user-service: {}", e.toString());
      return Map.of();
    }
  }
}
