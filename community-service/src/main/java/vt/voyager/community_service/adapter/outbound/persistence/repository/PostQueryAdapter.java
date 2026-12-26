package vt.voyager.community_service.adapter.outbound.persistence.repository;

import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.AttachmentKind;
import java.sql.SQLException;
import java.sql.ResultSet;
import java.util.Map;
import vt.voyager.community_service.domain.value.Mention;
import vt.voyager.community_service.domain.value.PostPosition;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.dto.AttachmentView;
import vt.voyager.community_service.application.port.outbound.PostQueryPort;
import vt.voyager.community_service.domain.aggregate.Post;
import vt.voyager.community_service.domain.value.Viewer;

@Repository
@RequiredArgsConstructor
public class PostQueryAdapter implements PostQueryPort {
  private record Owned(UUID postId, AttachmentView file) {}

  private final JdbcClient jdbc;

  @Override
  public Map<UUID, List<AttachmentView>> files(Collection<UUID> postIds) {
    return jdbc
        .sql(
            "select post_id, id as file_id, kind as file_kind, status as file_status, asset_id,"
                + " width, height, duration_ms, error_code from post_attachments"
                + " where post_id = any(:ids::uuid[]) and comment_id is null and not draft"
                + " order by post_id, position")
        .param("ids", postIds.stream().map(UUID::toString).toArray(String[]::new))
        .query(
            (rs, row) ->
                new Owned(
                    rs.getObject("post_id", UUID.class), attachment(rs)))
        .list()
        .stream()
        .collect(
            Collectors.groupingBy(
                Owned::postId,
                LinkedHashMap::new,
                Collectors.mapping(Owned::file, Collectors.toList())));
  }

  @Override
  public Map<UUID, AttachmentView> filesById(Collection<UUID> ids) {
    return jdbc
        .sql(
            "select id as file_id, kind as file_kind, status as file_status, asset_id, width,"
                + " height, duration_ms, error_code from post_attachments"
                + " where id = any(:ids::uuid[])")
        .param("ids", ids.stream().map(UUID::toString).toArray(String[]::new))
        .query((rs, row) -> attachment(rs))
        .list()
        .stream()
        .collect(Collectors.toMap(AttachmentView::id, Function.identity()));
  }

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

  /** Đọc các cột của một file, dùng chung cho mọi câu đọc. */
  static AttachmentView attachment(ResultSet rs) throws SQLException {
    var error = rs.getString("error_code");
    return new AttachmentView(
        rs.getObject("file_id", UUID.class),
        AttachmentKind.valueOf(rs.getString("file_kind")),
        AttachmentStatus.valueOf(rs.getString("file_status")),
        rs.getObject("asset_id", UUID.class),
        rs.getObject("width", Integer.class),
        rs.getObject("height", Integer.class),
        rs.getObject("duration_ms", Integer.class),
        error == null ? null : AttachmentError.valueOf(error));
  }
}
