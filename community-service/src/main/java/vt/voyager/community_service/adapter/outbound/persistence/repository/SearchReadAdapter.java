package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.port.outbound.SearchReadPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.UserId;
import vt.voyager.community_service.domain.value.Viewer;

@Repository
@RequiredArgsConstructor
public class SearchReadAdapter implements SearchReadPort {
  private final JdbcClient jdbc;

  @Override
  public List<Post> findPublished(Viewer viewer, Collection<UUID> ids) {
    // Bài đang chờ hay đã huỷ không vào kết quả tìm, kể cả với người đăng.
    var statement =
        jdbc.sql(
                PostRepositoryImpl.SELECT
                    + " where p.id = any(:ids::uuid[]) and p.published and "
                    + PostVisibilitySql.VISIBLE)
            .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new));
    return PostVisibilitySql.bind(statement, viewer).query(PostRepositoryImpl::post).list();
  }

  @Override
  public Set<String> livePublic(Collection<String> tags, Set<UserId> locked) {
    var statement =
        jdbc.sql(
                "select t.tag from unnest(:tags::text[]) t(tag) where exists (select 1"
                    + " from post_hashtags h join posts p on p.id = h.post_id"
                    + " where h.tag = t.tag and "
                    + LivePublicSql.LIVE_PUBLIC
                    + ")")
            .param("tags", tags.toArray(String[]::new));
    return new HashSet<>(LivePublicSql.bind(statement, locked).query(String.class).list());
  }
}
