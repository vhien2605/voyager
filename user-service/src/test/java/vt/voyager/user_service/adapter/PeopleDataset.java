package vt.voyager.user_service.adapter;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.json.JsonMapper;

/**
 * Bộ người và từ khoá dùng chung với recommend-service (cùng một file ở hai nơi): ở đây chứng minh
 * câu SQL cho đúng kết quả này, bên kia chứng minh chỉ mục cho đúng như vậy.
 */
record PeopleDataset(List<Person> people, List<Case> cases) {
  record Person(UUID id, String name, String key, String username) {}

  /** {@code text} là chữ gõ sau khi bỏ khoảng trắng và @, {@code key} là chữ đã bỏ dấu. */
  record Case(String text, String key, List<UUID> ids) {}

  static PeopleDataset load() {
    try (var file = PeopleDataset.class.getResourceAsStream("/people-search.json")) {
      return JsonMapper.builder().build().readValue(file.readAllBytes(), PeopleDataset.class);
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  void insert(JdbcTemplate jdbc) {
    for (var person : people) {
      jdbc.update(
          "insert into users (user_id, email, display_name, language, currency)"
              + " values (?, ?, ?, 'vi', 'VND')",
          person.id(), person.id() + "@example.test", person.name());
      jdbc.update(
          "insert into usernames (username_key, user_id, display) values (?, ?, ?)",
          person.username(), person.id(), person.username());
    }
  }
}
