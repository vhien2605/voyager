package vt.voyager.user_service.adapter.outbound.persistence.repository;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.user_service.application.port.outbound.PublicProfileQueryPort;
import vt.voyager.user_service.application.dto.UserCopy;
import vt.voyager.user_service.domain.exception.SearchUnavailableException;
import vt.voyager.user_service.domain.value.Connection;
import vt.voyager.user_service.domain.value.ProfileVisibility;
import vt.voyager.user_service.application.dto.PublicProfile;
import vt.voyager.user_service.domain.value.Relationship;
import vt.voyager.user_service.domain.value.UserId;
import vt.voyager.user_service.application.dto.UserSummary;

@Repository
@RequiredArgsConstructor
public class PublicProfileQueryAdapter implements PublicProfileQueryPort {
  private static final String COLUMNS =
      "select u.user_id, n.display, u.display_name, a.url512, a.url128, u.bio, u.location,"
          + " u.visibility, case when u.user_id = :viewer then 'SELF'"
          + " else coalesce(f.relationship, 'NONE') end relationship,"
          + " exists (select 1 from user_follows w"
          + " where w.follower_id = :viewer and w.followee_id = u.user_id) following";

  private static final String SOURCES =
      " from users u"
          + " join usernames n on n.user_id = u.user_id and n.held_until is null"
          + " left join user_avatars a on a.user_id = u.user_id"
          // Chỉ quan hệ của người xem, nên bảng này luôn nhỏ dù kết quả tìm kiếm rất nhiều.
          + " left join (select case when user_low = :viewer then user_high else user_low end"
          + " user_id, created_at, case when status = 'ACCEPTED' then 'FRIENDS'"
          + " when requested_by = :viewer then 'OUTGOING' else 'INCOMING' end relationship"
          + " from friendships where user_low = :viewer or user_high = :viewer) f"
          + " on f.user_id = u.user_id";

  /** Luôn đi kèm SHOWN, mà SHOWN đã bỏ hết người đang chặn người xem. */
  private static final String PEOPLE = COLUMNS + ", false blocks_viewer" + SOURCES;

  /**
   * Người bị khoá, hay đang chặn nhau theo chiều nào, đều như không tồn tại. Dùng "not in" để danh
   * sách chặn chỉ đọc một lần cho cả câu, không đọc lại theo từng người khớp từ khoá.
   */
  private static final String SHOWN =
      " where not u.locked and u.user_id not in ("
          + "select blocked_id from user_blocks where blocker_id = :viewer"
          + " union all select blocker_id from user_blocks where blocked_id = :viewer)";

  private static final String VISIBLE = PEOPLE + SHOWN;

  /** Người mình chặn có thể đang chặn lại mình; domain quyết định còn cho thấy gì. */
  private static final String BLOCKED =
      COLUMNS
          + ", exists (select 1 from user_blocks r"
          + " where r.blocker_id = u.user_id and r.blocked_id = :viewer) blocks_viewer"
          + SOURCES
          + " join user_blocks b on b.blocker_id = :viewer and b.blocked_id = u.user_id"
          + " where not u.locked";

  /** Hai nhánh union để mỗi nhánh dùng được chỉ mục của mình. */
  private static final String MATCHES =
      " and u.user_id <> :viewer and u.user_id in ("
          + "select user_id from users"
          + " where name_key like '%' || like_literal(fold_text(:text)) || '%'"
          + " union select user_id from usernames"
          + " where held_until is null and username_key like like_literal(fold_text(:text)) || '%')"
          + " order by (n.username_key = fold_text(:text)) desc, u.name_key, u.user_id"
          + " limit :limit offset :offset";

  private static final String COPIES =
      "select u.user_id, u.name_key, n.username_key, u.locked from users u"
          + " join usernames n on n.user_id = u.user_id and n.held_until is null";

  private static final RowMapper<UserCopy> COPY =
      (row, number) ->
          new UserCopy(
              row.getObject("user_id", UUID.class),
              row.getString("name_key"),
              row.getString("username_key"),
              row.getBoolean("locked"));

  /**
   * Câu tìm theo tên chỉ còn chạy khi recommend-service không trả lời. Nó nặng, nên chạy ít câu
   * cùng lúc để một đợt tìm không kéo cả database chậm theo.
   */
  private static final int SEARCHES = 4;

  private static final long SEARCH_WAIT_MS = 500;

  private final Semaphore searches = new Semaphore(SEARCHES, true);

  private static final RowMapper<PublicProfile> PROFILE =
      (row, number) ->
          new PublicProfile(
              new UserId(row.getObject("user_id", UUID.class)),
              row.getString("display"),
              row.getString("display_name"),
              row.getString("url512"),
              row.getString("url128"),
              row.getString("bio"),
              row.getString("location"),
              ProfileVisibility.valueOf(row.getString("visibility")),
              Relationship.valueOf(row.getString("relationship")),
              row.getBoolean("following"),
              row.getBoolean("blocks_viewer"));

  private final NamedParameterJdbcTemplate jdbc;

  @Override
  public Optional<PublicProfile> findById(UserId viewer, UserId target) {
    return one(" and u.user_id = :target", viewer, target.value());
  }

  @Override
  public Optional<PublicProfile> findByUsername(UserId viewer, String key) {
    return one(" and n.username_key = :target", viewer, key);
  }

  @Override
  public List<PublicProfile> search(UserId viewer, String text, long offset, int limit) {
    try {
      if (!searches.tryAcquire(SEARCH_WAIT_MS, TimeUnit.MILLISECONDS)) {
        throw new SearchUnavailableException();
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      throw new SearchUnavailableException();
    }
    try {
      return jdbc.query(
          VISIBLE + MATCHES,
          Map.of("viewer", viewer.value(), "text", text, "offset", offset, "limit", limit),
          PROFILE);
    } finally {
      searches.release();
    }
  }

  @Override
  public List<PublicProfile> findAll(UserId viewer, Collection<UserId> users) {
    if (users.isEmpty()) {
      return List.of();
    }
    return jdbc.query(
        VISIBLE + " and u.user_id <> :viewer and u.user_id in (:ids)",
        Map.of("viewer", viewer.value(), "ids", users.stream().map(UserId::value).toList()),
        PROFILE);
  }

  @Override
  public List<UserCopy> copies(Collection<UserId> users) {
    return jdbc.query(
        COPIES + " where u.user_id in (:ids)",
        Map.of("ids", users.stream().map(UserId::value).toList()),
        COPY);
  }

  @Override
  public List<UserCopy> copiesAfter(UserId after, int limit) {
    return jdbc.query(
        COPIES
            + (after == null ? "" : " where u.user_id > :after")
            + " order by u.user_id limit :limit",
        after == null ? Map.of("limit", limit) : Map.of("after", after.value(), "limit", limit),
        COPY);
  }

  @Override
  public String fold(String text) {
    return jdbc.queryForObject("select fold_text(:text)", Map.of("text", text), String.class);
  }

  @Override
  public List<PublicProfile> requests(
      UserId viewer, Relationship direction, long offset, int limit) {
    return jdbc.query(
        VISIBLE
            + " and f.relationship = :direction order by f.created_at desc, u.user_id"
            + " limit :limit offset :offset",
        Map.of(
            "viewer", viewer.value(),
            "direction", direction.name(),
            "offset", offset,
            "limit", limit),
        PROFILE);
  }

  @Override
  public long countRequests(UserId viewer, Relationship direction) {
    return jdbc.queryForObject(
        "select count(*) from (" + VISIBLE + " and f.relationship = :direction) x",
        Map.of("viewer", viewer.value(), "direction", direction.name()),
        Long.class);
  }

  @Override
  public List<PublicProfile> connections(
      UserId viewer, UserId owner, Connection kind, long offset, int limit) {
    return jdbc.query(
        connected(kind) + " order by c.since desc, u.user_id limit :limit offset :offset",
        Map.of(
            "viewer", viewer.value(), "owner", owner.value(), "offset", offset, "limit", limit),
        PROFILE);
  }

  @Override
  public long countConnections(UserId viewer, UserId owner, Connection kind) {
    return jdbc.queryForObject(
        "select count(*) from (" + connected(kind) + ") x",
        Map.of("viewer", viewer.value(), "owner", owner.value()),
        Long.class);
  }

  @Override
  public List<UserSummary> summaries(Collection<UserId> users) {
    if (users.isEmpty()) {
      return List.of();
    }
    return jdbc.query(
        "select u.user_id, n.display, u.display_name, a.url512, a.url128 from users u"
            + " join usernames n on n.user_id = u.user_id and n.held_until is null"
            + " left join user_avatars a on a.user_id = u.user_id"
            + " where not u.locked and u.user_id in (:ids)",
        Map.of("ids", users.stream().map(UserId::value).toList()),
        (row, number) ->
            new UserSummary(
                new UserId(row.getObject("user_id", UUID.class)),
                row.getString("display"),
                row.getString("display_name"),
                row.getString("url512"),
                row.getString("url128")));
  }

  @Override
  public boolean exists(UserId user) {
    return jdbc.queryForObject(
        "select exists (select 1 from users where user_id = :user and not locked)",
        Map.of("user", user.value()),
        Boolean.class);
  }

  @Override
  public List<PublicProfile> blockedBy(UserId blocker, long offset, int limit) {
    return jdbc.query(
        BLOCKED + " order by b.created_at desc, u.user_id limit :limit offset :offset",
        Map.of("viewer", blocker.value(), "offset", offset, "limit", limit),
        PROFILE);
  }

  @Override
  public long countBlockedBy(UserId blocker) {
    return jdbc.queryForObject(
        "select count(*) from (" + BLOCKED + ") x", Map.of("viewer", blocker.value()), Long.class);
  }

  private static String connected(Connection kind) {
    String members =
        switch (kind) {
          case FRIENDS ->
              "select case when user_low = :owner then user_high else user_low end user_id,"
                  + " accepted_at since from friendships where status = 'ACCEPTED'"
                  + " and (user_low = :owner or user_high = :owner)";
          case FOLLOWERS ->
              "select follower_id user_id, created_at since from user_follows"
                  + " where followee_id = :owner";
          case FOLLOWING ->
              "select followee_id user_id, created_at since from user_follows"
                  + " where follower_id = :owner";
        };
    return PEOPLE + " join (" + members + ") c on c.user_id = u.user_id" + SHOWN;
  }

  private Optional<PublicProfile> one(String condition, UserId viewer, Object target) {
    return jdbc
        .query(
            VISIBLE + condition, Map.of("viewer", viewer.value(), "target", target), PROFILE)
        .stream()
        .findFirst();
  }
}
