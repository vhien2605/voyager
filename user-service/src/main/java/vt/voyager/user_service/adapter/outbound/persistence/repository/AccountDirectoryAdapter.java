package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.TransactionException;
import org.springframework.transaction.support.TransactionTemplate;
import vt.voyager.user_service.domain.criteria.AccountCriteria;
import vt.voyager.user_service.domain.exception.DirectoryUnavailableException;
import vt.voyager.user_service.application.port.outbound.AccountDirectoryPort;
import vt.voyager.user_service.application.dto.AccountPage;
import vt.voyager.user_service.application.dto.AccountSummary;
import vt.voyager.user_service.domain.value.RoleLevel;
import vt.voyager.user_service.domain.value.UserId;

/** Đọc và sửa hai cột danh bạ bằng SQL, không đụng tới optimistic lock của hồ sơ. */
@Repository
@RequiredArgsConstructor
public class AccountDirectoryAdapter implements AccountDirectoryPort {
  private static final String COLUMNS = "select user_id, email, display_name, role_level, locked";
  private static final RowMapper<AccountSummary> SUMMARY =
      (row, number) ->
          new AccountSummary(
              new UserId(row.getObject("user_id", UUID.class)),
              row.getString("email"),
              row.getString("display_name"),
              RoleLevel.valueOf(row.getString("role_level")),
              row.getBoolean("locked"));

  private final NamedParameterJdbcTemplate jdbc;
  private final TransactionTemplate transaction;

  @Override
  public AccountPage search(AccountCriteria criteria) {
    // strpos thay cho LIKE: % và _ người dùng gõ chỉ là ký tự thường.
    String where =
        " from users where role_level in (:levels)"
            + " and (strpos(lower(email), lower(:text)) > 0"
            + " or strpos(lower(display_name), lower(:text)) > 0 or :text = '')";
    Map<String, Object> values = new HashMap<>();
    values.put("levels", criteria.levels().stream().map(Enum::name).toList());
    values.put("text", criteria.text());
    values.put("size", criteria.size());
    values.put("offset", (long) criteria.page() * criteria.size());
    List<AccountSummary> items =
        jdbc.query(
            COLUMNS + where + " order by email limit :size offset :offset", values, SUMMARY);
    Long total = jdbc.queryForObject("select count(*)" + where, values, Long.class);
    return new AccountPage(items, total);
  }

  @Override
  public Optional<AccountSummary> findById(UserId userId) {
    return jdbc
        .query(
            COLUMNS + " from users where user_id = :id", Map.of("id", userId.value()), SUMMARY)
        .stream()
        .findFirst();
  }

  @Override
  public List<UserId> lockedIds() {
    return jdbc.query(
        "select user_id from users where locked",
        (row, number) -> new UserId(row.getObject("user_id", UUID.class)));
  }

  @Override
  public void recordRoleLevel(UserId userId, RoleLevel level) {
    update(
        "update users set role_level = :level where user_id = :id and role_level <> :level",
        Map.of("id", userId.value(), "level", level.name()));
  }

  @Override
  public void recordLocked(
      UserId userId, boolean locked, Consumer<Boolean> alsoInTheSameTransaction) {
    try {
      transaction.executeWithoutResult(
          status -> {
            // Khoá dòng trước khi đọc: hai lệnh cùng lúc thì chỉ một lệnh thấy trạng thái đổi.
            var before =
                jdbc.queryForList(
                    "select locked from users where user_id = :id for no key update",
                    Map.of("id", userId.value()),
                    Boolean.class);
            if (!before.isEmpty()) {
              jdbc.update(
                  "update users set locked = :locked where user_id = :id",
                  Map.of("id", userId.value(), "locked", locked));
              alsoInTheSameTransaction.accept(before.getFirst() != locked);
            }
          });
    } catch (DataAccessException | TransactionException e) {
      throw new DirectoryUnavailableException(e);
    }
  }

  private void update(String sql, Map<String, Object> values) {
    try {
      jdbc.update(sql, values);
    } catch (DataAccessException e) {
      throw new DirectoryUnavailableException(e);
    }
  }
}
