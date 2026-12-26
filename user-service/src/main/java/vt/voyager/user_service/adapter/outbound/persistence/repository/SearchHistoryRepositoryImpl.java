package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.sql.Timestamp;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.domain.aggregate.SearchEntry;
import vt.voyager.user_service.domain.aggregate.SearchHistory;
import vt.voyager.user_service.domain.repository.SearchHistoryRepository;
import vt.voyager.user_service.domain.value.UserId;

@Repository
@RequiredArgsConstructor
public class SearchHistoryRepositoryImpl implements SearchHistoryRepository {
  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public boolean lock(UserId userId) {
    return !jdbc.queryForList(
            "select 1 from users where user_id = :user for no key update",
            Map.of("user", userId.value()),
            Integer.class)
        .isEmpty();
  }

  @Override
  public SearchHistory find(UserId userId) {
    return new SearchHistory(
        userId,
        jdbc.query(
            "select id, text, folded, searched_at from search_history"
                + " where user_id = :user order by searched_at desc, id",
            Map.of("user", userId.value()),
            (row, number) ->
                new SearchEntry(
                    row.getObject("id", UUID.class),
                    row.getString("text"),
                    row.getString("folded"),
                    row.getTimestamp("searched_at").toInstant())));
  }

  @Override
  public void save(SearchHistory history) {
    UUID user = history.userId().value();
    // Xoá trước để từ sắp ghi không đụng unique với dòng vừa bị đẩy ra.
    jdbc.update(
        "delete from search_history where user_id = :user and id not in (:ids)",
        Map.of("user", user, "ids", history.entries().stream().map(SearchEntry::id).toList()));
    jdbc.batchUpdate(
        "insert into search_history (id, user_id, text, searched_at)"
            + " values (:id, :user, :text, :at)"
            + " on conflict (id) do update"
            + " set text = excluded.text, searched_at = excluded.searched_at",
        history.entries().stream()
            .map(
                it ->
                    Map.of(
                        "id", it.id(),
                        "user", user,
                        "text", it.text(),
                        "at", Timestamp.from(it.searchedAt())))
            .toArray(Map[]::new));
  }

  @Override
  public void delete(UserId userId, UUID entryId) {
    jdbc.update(
        "delete from search_history where user_id = :user and id = :id",
        Map.of("user", userId.value(), "id", entryId));
  }

  @Override
  public void deleteAll(UserId userId) {
    jdbc.update(
        "delete from search_history where user_id = :user", Map.of("user", userId.value()));
  }
}
