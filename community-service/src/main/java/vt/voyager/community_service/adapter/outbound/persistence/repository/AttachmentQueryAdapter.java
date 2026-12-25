package vt.voyager.community_service.adapter.outbound.persistence.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import vt.voyager.community_service.application.dto.AttachmentView;
import vt.voyager.community_service.application.dto.GalleryItem;
import vt.voyager.community_service.application.port.outbound.AttachmentQueryPort;
import vt.voyager.community_service.domain.value.AttachmentError;
import vt.voyager.community_service.domain.value.AttachmentKind;
import vt.voyager.community_service.domain.value.AttachmentStatus;
import vt.voyager.community_service.domain.value.ConversationId;
import vt.voyager.community_service.domain.value.GalleryWindow;

@Repository
@RequiredArgsConstructor
public class AttachmentQueryAdapter implements AttachmentQueryPort {
  private final JdbcClient jdbc;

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

  @Override
  public List<GalleryItem> gallery(ConversationId conversation, GalleryWindow window, int limit) {
    var after = window.after();
    var query =
        jdbc.sql(
                "select seq, position, id as file_id, kind as file_kind, status as file_status,"
                    + " asset_id, width, height, duration_ms, error_code"
                    + " from message_attachments where conversation_id = :conversation"
                    + " and seq is not null and status = 'READY'"
                    + (after == null ? "" : " and (seq, position) < (:seq, :position)")
                    + " order by seq desc, position desc limit :limit")
            .param("conversation", conversation.value())
            .param("limit", limit);
    if (after != null) {
      query = query.param("seq", after.seq()).param("position", after.position());
    }
    return query
        .query(
            (rs, row) ->
                new GalleryItem(rs.getLong("seq"), rs.getInt("position"), attachment(rs)))
        .list();
  }
}
