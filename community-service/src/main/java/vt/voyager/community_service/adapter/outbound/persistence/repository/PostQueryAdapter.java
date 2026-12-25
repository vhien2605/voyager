package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.util.Map;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.PostPosition;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Viewer;

@Repository
@RequiredArgsConstructor
public class PostQueryAdapter implements PostQueryPort {
  private final JdbcClient jdbc;

  @Override
  public List<Post> findVisible(Viewer viewer, Collection<UUID> ids) {
    var statement =
        jdbc.sql(
                PostRepositoryImpl.SELECT
                    + " where p.id = any(:ids::uuid[]) and "
                    + PostVisibilitySql.VISIBLE
                    + " order by p.created_at desc, p.id desc")
            .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new));
    return PostVisibilitySql.bind(statement, viewer).query(PostRepositoryImpl::post).list();
  }

  @Override
  public List<Post> tagged(Viewer viewer, String tag, PostPosition after, int limit) {
    return HashtagSql.posts(
        jdbc,
        viewer,
        tag,
        after == null ? null : after.createdAt(),
        after == null ? null : after.postId(),
        limit,
        PostRepositoryImpl::post);
  }

  @Override
  public Map<UUID, List<Mention>> mentions(Collection<UUID> sourceIds) {
    return MentionSql.of(jdbc, sourceIds);
  }
}
