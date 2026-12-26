package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.ATTACHMENTS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.INBOX;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.date;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.instant;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.integer;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.number;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.putIfPresent;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.BulkOperations.BulkMode;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;
import vt.voyager.messaging_service.domain.aggregate.Attachment;
import vt.voyager.messaging_service.domain.repository.AttachmentRepository;
import vt.voyager.messaging_service.domain.value.AttachmentError;
import vt.voyager.messaging_service.domain.value.AttachmentId;
import vt.voyager.messaging_service.domain.value.AttachmentKind;
import vt.voyager.messaging_service.domain.value.AttachmentStatus;
import vt.voyager.messaging_service.domain.value.ConversationId;
import vt.voyager.messaging_service.domain.value.MessageId;
import vt.voyager.messaging_service.domain.value.ProcessedFile;
import vt.voyager.messaging_service.domain.value.UserId;

/**
 * Khoá một file là tăng {@code rev} của nó trong giao dịch đang chạy: bên khác ghi cùng file bị
 * MongoDB từ chối và chạy lại.
 */
@Repository
@RequiredArgsConstructor
public class AttachmentRepositoryImpl implements AttachmentRepository {
  private final MongoTemplate mongo;
  private final Clock clock;

  @Override
  public void add(List<Attachment> files) {
    mongo.insert(
        files.stream()
            .map(
                it ->
                    new Document("_id", it.id().value())
                        .append("conversationId", it.conversation().value())
                        .append("ownerId", it.owner().value())
                        .append("kind", it.kind().name())
                        .append("objectKey", it.objectKey())
                        .append("status", it.status().name())
                        .append("requestedAt", date(it.requestedAt()))
                        .append("rev", 0L))
            .toList(),
        ATTACHMENTS);
  }

  @Override
  public List<Attachment> find(UserId owner, List<AttachmentId> ids) {
    return read(ofOwner(owner, ids));
  }

  @Override
  public List<Attachment> lock(UserId owner, List<AttachmentId> ids) {
    // Hai tin cùng dùng một file (lost update): ghi trước rồi mới đọc.
    mongo.updateMulti(ofOwner(owner, ids), new Update().inc("rev", 1), ATTACHMENTS);
    return read(ofOwner(owner, ids));
  }

  private static Query ofOwner(UserId owner, List<AttachmentId> ids) {
    return query(
        where("_id").in(ids.stream().map(AttachmentId::value).toList())
            .and("ownerId").is(owner.value()));
  }

  @Override
  public Optional<Attachment> lock(AttachmentId id) {
    // Kết quả, thu hồi và job cùng lúc (hai kết cục): một lệnh vừa ghi rev vừa đọc.
    return Optional.ofNullable(
            mongo.findAndModify(
                query(where("_id").is(id.value())),
                new Update().inc("rev", 1),
                FindAndModifyOptions.options().returnNew(true),
                Document.class,
                ATTACHMENTS))
        .map(AttachmentRepositoryImpl::attachment);
  }

  @Override
  public List<Attachment> lockStuck(Instant startedBefore, int limit) {
    // requestedAt để dùng được chỉ mục (status, requestedAt).
    var stuck =
        where("status").is(AttachmentStatus.PROCESSING.name())
            .and("requestedAt").lt(startedBefore)
            .and("processingStartedAt").lt(startedBefore);
    var ids = ids(query(stuck).limit(limit));
    // Job và kết quả cùng lúc: MongoDB không bỏ qua được document đang bị giữ; ghi rev thì một bên
    // bị từ chối và chạy lại trên trạng thái mới.
    var locked = query(where("_id").in(ids));
    mongo.updateMulti(locked, new Update().inc("rev", 1), ATTACHMENTS);
    return read(locked);
  }

  private List<UUID> ids(Query query) {
    query.fields().include("_id");
    return mongo.find(query, Document.class, ATTACHMENTS).stream()
        .map(it -> it.get("_id", UUID.class))
        .toList();
  }

  private List<Attachment> read(Query query) {
    return mongo.find(query, Document.class, ATTACHMENTS).stream()
        .map(AttachmentRepositoryImpl::attachment)
        .toList();
  }

  private static Attachment attachment(Document it) {
    var conversation = new ConversationId(it.get("conversationId", UUID.class));
    var asset = it.get("assetId", UUID.class);
    var error = it.getString("error");
    return Attachment.reconstitute(
        new AttachmentId(it.get("_id", UUID.class)),
        conversation,
        new UserId(it.get("ownerId", UUID.class)),
        AttachmentKind.valueOf(it.getString("kind")),
        it.getString("objectKey"),
        AttachmentStatus.valueOf(it.getString("status")),
        instant(it, "requestedAt"),
        it.containsKey("seq") ? new MessageId(conversation, number(it, "seq")) : null,
        integer(it, "position"),
        instant(it, "processingStartedAt"),
        asset == null
            ? null
            : new ProcessedFile(
                asset,
                integer(it, "width"),
                integer(it, "height"),
                integer(it, "durationMs")),
        error == null ? null : AttachmentError.valueOf(error));
  }

  @Override
  public void save(List<Attachment> files) {
    // Hai kết cục cho một file (lost update): người gọi đã khoá các document này trước khi đổi.
    var bulk = mongo.bulkOps(BulkMode.ORDERED, ATTACHMENTS);
    for (var file : files) {
      var fields = new Document();
      var result = file.result();
      putIfPresent(fields, "seq", file.message() == null ? null : file.message().seq());
      putIfPresent(fields, "position", file.position());
      putIfPresent(fields, "processingStartedAt", date(file.processingStartedAt()));
      if (result != null) {
        fields.append("assetId", result.assetId());
        putIfPresent(fields, "width", result.width());
        putIfPresent(fields, "height", result.height());
        putIfPresent(fields, "durationMs", result.durationMs());
      }
      putIfPresent(fields, "error", file.error() == null ? null : file.error().name());
      var update = new Update().set("status", file.status().name());
      fields.forEach(update::set);
      bulk.updateOne(query(where("_id").is(file.id().value())), update);
    }
    bulk.execute();
  }

  @Override
  public List<UUID> removeOf(MessageId message) {
    return remove(query(MongoCollections.message(message)));
  }

  @Override
  public List<UUID> removeAll(ConversationId conversation) {
    // Hai nửa dùng hai chỉ mục: file đã gửi theo cuộc trò chuyện, file chưa gửi theo trạng thái.
    var id = conversation.value();
    return remove(
        query(
            MongoCollections.any(
                List.of(
                    where("conversationId").is(id).and("seq").exists(true),
                    Criteria.where("conversationId").is(id)
                        .and("status").is(AttachmentStatus.UPLOADING.name())))));
  }

  private List<UUID> remove(Query query) {
    return mongo.findAllAndRemove(query, Document.class, ATTACHMENTS).stream()
        .map(it -> it.get("assetId", UUID.class))
        .filter(Objects::nonNull)
        .toList();
  }

  @Override
  public boolean firstTime(UUID eventId) {
    // Cùng một event tới hai lần: _id của inbox là lớp chặn.
    return mongo
            .upsert(
                query(where("_id").is(eventId)),
                new Update().setOnInsert("receivedAt", date(clock.instant())),
                INBOX)
            .getUpsertedId()
        != null;
  }

  @Override
  public int removeAbandoned(Instant askedBefore, int limit) {
    var abandoned =
        where("status").is(AttachmentStatus.UPLOADING.name()).and("requestedAt").lt(askedBefore);
    var ids = ids(query(abandoned).limit(limit));
    // Gửi file đúng lúc job xoá: cùng document nên một bên bị từ chối và chạy lại.
    var still = where("_id").in(ids).and("status").is(AttachmentStatus.UPLOADING.name());
    return (int) mongo.remove(query(still), ATTACHMENTS).getDeletedCount();
  }
}
