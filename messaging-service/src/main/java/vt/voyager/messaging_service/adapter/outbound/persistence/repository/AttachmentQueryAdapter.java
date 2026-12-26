package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.ATTACHMENTS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.integer;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.number;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;
import vt.voyager.messaging_service.application.dto.AttachmentView;
import vt.voyager.messaging_service.application.dto.GalleryItem;
import vt.voyager.messaging_service.application.port.outbound.AttachmentQueryPort;
import vt.voyager.messaging_service.domain.value.AttachmentError;
import vt.voyager.messaging_service.domain.value.AttachmentKind;
import vt.voyager.messaging_service.domain.value.AttachmentStatus;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.GalleryWindow;

@Repository
@RequiredArgsConstructor
public class AttachmentQueryAdapter implements AttachmentQueryPort {
  private final MongoTemplate mongo;

  /** Một file như màn hình cần, dùng chung cho mọi nơi đọc. */
  static AttachmentView attachment(Document it) {
    var error = it.getString("error");
    return new AttachmentView(
        it.get("_id", UUID.class),
        AttachmentKind.valueOf(it.getString("kind")),
        AttachmentStatus.valueOf(it.getString("status")),
        it.get("assetId", UUID.class),
        integer(it, "width"),
        integer(it, "height"),
        integer(it, "durationMs"),
        error == null ? null : AttachmentError.valueOf(error));
  }

  @Override
  public List<GalleryItem> gallery(ConversationId conversation, GalleryWindow window, int limit) {
    var after = window.after();
    var files =
        where("conversationId").is(conversation.value())
            .and("status").is(AttachmentStatus.READY.name());
    // Điều kiện trên seq để dùng được chỉ mục một phần của file đã gửi.
    if (after == null) {
      files.and("seq").exists(true);
    } else {
      files
          .and("seq").lte(after.seq())
          .orOperator(where("seq").lt(after.seq()), where("position").lt(after.position()));
    }
    var newestFirst = Sort.by(Sort.Direction.DESC, "seq", "position");
    return mongo
        .find(query(files).with(newestFirst).limit(limit), Document.class, ATTACHMENTS)
        .stream()
        .map(
            it ->
                new GalleryItem(number(it, "seq"), (int) number(it, "position"), attachment(it)))
        .toList();
  }
}
