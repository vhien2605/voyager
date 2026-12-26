package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.core.simple.JdbcClient.StatementSpec;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.dto.FeedSlice;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.application.port.outbound.FeedQueryPort;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Các câu của bảng tin; quyền xem lấy nguyên từ {@link PostVisibilitySql}. */
@Repository
@RequiredArgsConstructor
public class FeedQueryAdapter implements FeedQueryPort {
  /** Số bài mới nhất bước 1 của dòng người quen nhìn tới (ADR-001). */
  private static final int NEWEST = 2000;

  private static final String ORDER = " order by p.created_at desc, p.id desc";
  private static final String BEFORE = "(p.created_at, p.id) < (:at, :id)";

  private final JdbcClient jdbc;

  @Override
  public List<Post> amongNewest(
      Viewer viewer, Set<UserId> authors, FeedSlice slice, PostPosition after, int limit) {
    // Phần trong đọc chỉ trên chỉ mục posts_newest; chỉ những bài được chọn mới lấy cả dòng.
    String sql =
        "select p.* from (select p.id from (select p.id, p.created_at, p.author_id,"
            + " p.visibility, p.broken, p.published from posts p where true"
            + bounds(slice, after)
            + ORDER
            + " limit "
            + NEWEST
            + ") p where p.author_id in (select unnest(:authors::uuid[])) and "
            + PostVisibilitySql.VISIBLE
            + except(slice)
            + ORDER
            + " limit :limit) f join posts p on p.id = f.id"
            + ORDER;
    return list(sql, viewer, "authors", authors, slice, after, limit);
  }

  @Override
  public List<Post> byAuthors(
      Viewer viewer, Set<UserId> authors, FeedSlice slice, PostPosition after, int limit) {
    // Một câu cho mọi người đăng: mỗi người lấy vài bài đầu theo chỉ mục posts_by_author.
    String sql =
        "select p.* from (select x.id from unnest(:authors::uuid[]) a(id) cross join lateral"
            + " (select p.id, p.created_at from posts p where p.author_id = a.id"
            + bounds(slice, after)
            + " and "
            + PostVisibilitySql.VISIBLE
            + except(slice)
            + ORDER
            + " limit :limit) x order by x.created_at desc, x.id desc limit :limit) f"
            + " join posts p on p.id = f.id"
            + ORDER;
    return list(sql, viewer, "authors", authors, slice, after, limit);
  }

  @Override
  public List<Post> byIds(
      Viewer viewer,
      Set<UserId> authors,
      Set<UUID> ids,
      FeedSlice slice,
      PostPosition after,
      int limit) {
    String sql =
        PostRepositoryImpl.SELECT
            + " where p.id = any(:ids::uuid[])"
            + " and p.author_id in (select unnest(:authors::uuid[])) and "
            + PostVisibilitySql.VISIBLE
            + bounds(slice, after)
            + except(slice)
            + ORDER
            + " limit :limit";
    var statement =
        statement(sql, "authors", authors, slice, after, limit)
            .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new));
    return PostVisibilitySql.bind(statement, viewer).query(PostRepositoryImpl::post).list();
  }

  @Override
  public List<Post> fromOthers(
      Viewer viewer, Set<UserId> excluded, FeedSlice slice, PostPosition after, int limit) {
    String sql =
        PostRepositoryImpl.SELECT
            + " where p.author_id not in (select unnest(:excluded::uuid[])) and "
            + PostVisibilitySql.VISIBLE
            + bounds(slice, after)
            + except(slice)
            + ORDER
            + " limit :limit";
    return list(sql, viewer, "excluded", excluded, slice, after, limit);
  }

  private static String bounds(FeedSlice slice, PostPosition after) {
    return (after == null ? "" : " and " + BEFORE)
        + (slice.upTo() == null ? "" : " and p.created_at <= :upTo")
        + (slice.newerThan() == null ? "" : " and p.created_at > :newerThan");
  }

  private static String except(FeedSlice slice) {
    return slice.except().isEmpty()
        ? ""
        : " and p.id not in (select unnest(:except::uuid[]))";
  }

  private List<Post> list(
      String sql,
      Viewer viewer,
      String name,
      Set<UserId> people,
      FeedSlice slice,
      PostPosition after,
      int limit) {
    var statement = statement(sql, name, people, slice, after, limit);
    return PostVisibilitySql.bind(statement, viewer).query(PostRepositoryImpl::post).list();
  }

  private StatementSpec statement(
      String sql,
      String name,
      Set<UserId> people,
      FeedSlice slice,
      PostPosition after,
      int limit) {
    var statement =
        jdbc.sql(sql)
            .param(name, people.stream().map(it -> it.value().toString()).toArray(String[]::new))
            .param("limit", limit);
    if (after != null) {
      statement =
          statement
              .param("at", after.createdAt().atOffset(ZoneOffset.UTC))
              .param("id", after.postId());
    }
    if (slice.upTo() != null) {
      statement = statement.param("upTo", slice.upTo().atOffset(ZoneOffset.UTC));
    }
    if (slice.newerThan() != null) {
      statement = statement.param("newerThan", slice.newerThan().atOffset(ZoneOffset.UTC));
    }
    if (!slice.except().isEmpty()) {
      statement =
          statement.param(
              "except", slice.except().stream().map(UUID::toString).toArray(String[]::new));
    }
    return statement;
  }
}
