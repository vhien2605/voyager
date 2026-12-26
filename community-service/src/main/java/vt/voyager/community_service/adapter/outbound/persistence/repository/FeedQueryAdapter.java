package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.application.port.outbound.FeedQueryPort;
import vt.voyager.community_service.domain.value.PostPosition;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

/** Ba câu của bảng tin; quyền xem lấy nguyên từ {@link PostVisibilitySql}. */
@Repository
@RequiredArgsConstructor
public class FeedQueryAdapter implements FeedQueryPort {
  /** Số bài mới nhất bước 1 của phần CIRCLE nhìn tới (ADR-001). */
  private static final int NEWEST = 2000;

  private static final String ORDER = " order by p.created_at desc, p.id desc";
  private static final String BEFORE = "(p.created_at, p.id) < (:at, :id)";

  private final JdbcClient jdbc;

  @Override
  public List<Post> amongNewest(
      Viewer viewer, Set<UserId> authors, PostPosition after, int limit) {
    // Phần trong đọc chỉ trên chỉ mục posts_newest; chỉ những bài được chọn mới lấy cả dòng.
    String sql =
        "select p.* from (select p.id from (select p.id, p.created_at, p.author_id,"
            + " p.visibility, p.broken, p.published from posts p"
            + (after == null ? "" : " where " + BEFORE)
            + ORDER
            + " limit "
            + NEWEST
            + ") p where p.author_id in (select unnest(:authors::uuid[])) and "
            + PostVisibilitySql.VISIBLE
            + ORDER
            + " limit :limit) f join posts p on p.id = f.id"
            + ORDER;
    return list(sql, viewer, "authors", authors, after, limit);
  }

  @Override
  public List<Post> byAuthors(Viewer viewer, Set<UserId> authors, PostPosition after, int limit) {
    // Một câu cho mọi người đăng: mỗi người lấy vài bài đầu theo chỉ mục posts_by_author.
    String sql =
        "select p.* from (select x.id from unnest(:authors::uuid[]) a(id) cross join lateral"
            + " (select p.id, p.created_at from posts p where p.author_id = a.id"
            + (after == null ? "" : " and " + BEFORE)
            + " and "
            + PostVisibilitySql.VISIBLE
            + ORDER
            + " limit :limit) x order by x.created_at desc, x.id desc limit :limit) f"
            + " join posts p on p.id = f.id"
            + ORDER;
    return list(sql, viewer, "authors", authors, after, limit);
  }

  @Override
  public List<Post> fromOthers(
      Viewer viewer, Set<UserId> excluded, PostPosition after, int limit) {
    String sql =
        PostRepositoryImpl.SELECT
            + " where p.author_id not in (select unnest(:excluded::uuid[])) and "
            + PostVisibilitySql.VISIBLE
            + (after == null ? "" : " and " + BEFORE)
            + ORDER
            + " limit :limit";
    return list(sql, viewer, "excluded", excluded, after, limit);
  }

  private List<Post> list(
      String sql,
      Viewer viewer,
      String name,
      Set<UserId> people,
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
    return PostVisibilitySql.bind(statement, viewer).query(PostRepositoryImpl::post).list();
  }
}
