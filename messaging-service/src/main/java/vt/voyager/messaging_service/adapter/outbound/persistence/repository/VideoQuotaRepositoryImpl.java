package vt.voyager.messaging_service.adapter.outbound.persistence.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.VIDEO_QUOTAS;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.date;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.instant;
import static vt.voyager.messaging_service.adapter.outbound.persistence.repository.MongoCollections.putIfPresent;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.bson.Document;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;
import vt.voyager.messaging_service.domain.aggregate.VideoQuota;
import vt.voyager.messaging_service.domain.aggregate.VideoUse;
import vt.voyager.messaging_service.domain.repository.VideoQuotaRepository;
import vt.voyager.messaging_service.domain.value.AttachmentId;
import vt.voyager.messaging_service.domain.value.UserId;

/** Mỗi người một document chứa các lượt video của họ. */
@Repository
@RequiredArgsConstructor
public class VideoQuotaRepositoryImpl implements VideoQuotaRepository {
  private final MongoTemplate mongo;

  @Override
  public VideoQuota lock(UserId owner) {
    // Xin song song đều thấy còn lượt (write skew): tăng rev của document người đó, tạo nếu chưa
    // có; bên đến sau bị từ chối và chạy lại.
    var document =
        mongo.findAndModify(
            query(where("_id").is(owner.value())),
            new Update().inc("rev", 1),
            FindAndModifyOptions.options().upsert(true).returnNew(true),
            Document.class,
            VIDEO_QUOTAS);
    var uses =
        document.getList("uses", Document.class, List.of()).stream()
            .map(
                it ->
                    VideoUse.reconstitute(
                        new AttachmentId(it.get("id", UUID.class)),
                        instant(it, "askedAt"),
                        instant(it, "sentAt")))
            .toList();
    return VideoQuota.reconstitute(owner, uses);
  }

  @Override
  public void save(VideoQuota quota) {
    // Vượt 20 lượt (write skew): quota được đọc và ghi sau lock() trong cùng giao dịch.
    var mine = where("_id").is(quota.id().value());
    if (!quota.added().isEmpty()) {
      var added =
          quota.added().stream()
              .map(
                  it -> {
                    var use =
                        new Document("id", it.id().value()).append("askedAt", date(it.askedAt()));
                    putIfPresent(use, "sentAt", date(it.sentAt()));
                    return use;
                  })
              .toArray();
      var update = new Update();
      update.push("uses").each(added);
      mongo.updateFirst(query(mine), update, VIDEO_QUOTAS);
    }
    for (var use : quota.changed()) {
      mongo.updateFirst(
          query(where("_id").is(quota.id().value()).and("uses.id").is(use.id().value())),
          new Update().set("uses.$.sentAt", date(use.sentAt())),
          VIDEO_QUOTAS);
    }
  }

  @Override
  public int removeOld(Instant before, int limit) {
    // Lượt tính từ lúc gửi, chưa gửi thì từ lúc xin; lúc xin không bao giờ sau lúc gửi.
    var old =
        where("uses.askedAt").lt(before)
            .orOperator(
                where("uses").elemMatch(where("sentAt").lt(before)),
                where("uses")
                    .elemMatch(Criteria.where("sentAt").exists(false).and("askedAt").lt(before)));
    int removed = 0;
    for (var document : mongo.find(query(old).limit(limit), Document.class, VIDEO_QUOTAS)) {
      var ids =
          document.getList("uses", Document.class).stream()
              .filter(
                  it -> {
                    var sent = instant(it, "sentAt");
                    return (sent == null ? instant(it, "askedAt") : sent).isBefore(before);
                  })
              .limit(limit - removed)
              .map(it -> it.get("id", UUID.class))
              .toList();
      if (ids.isEmpty()) {
        break;
      }
      mongo.updateFirst(
          query(where("_id").is(document.get("_id", UUID.class))),
          new Update().inc("rev", 1).pull("uses", new Document("id", new Document("$in", ids))),
          VIDEO_QUOTAS);
      removed += ids.size();
    }
    return removed;
  }
}
